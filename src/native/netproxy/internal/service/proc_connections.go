package service

import (
	"bufio"
	"encoding/hex"
	"net/netip"
	"os"
	"path/filepath"
	"strconv"
	"strings"
)

const maxKernelDirectConnections = 80

func readKernelDirectConnections(singBoxPID int64, active []ConnectionItem) []ConnectionItem {
	if singBoxPID <= 0 {
		return nil
	}
	excluded := collectProcessSocketInodes(singBoxPID)
	for inode := range collectProcessSocketInodes(int64(os.Getpid())) {
		excluded[inode] = struct{}{}
	}
	traffic := collectKernelTrafficIndex()
	return readProcNetDirectConnectionsWithTraffic("/proc/net", excluded, active, traffic)
}

func collectProcessSocketInodes(pid int64) map[string]struct{} {
	inodes := make(map[string]struct{})
	if pid <= 0 {
		return inodes
	}
	fdDir := filepath.Join("/proc", strconv.FormatInt(pid, 10), "fd")
	entries, err := os.ReadDir(fdDir)
	if err != nil {
		return inodes
	}
	for _, entry := range entries {
		target, err := os.Readlink(filepath.Join(fdDir, entry.Name()))
		if err != nil {
			continue
		}
		if strings.HasPrefix(target, "socket:[") && strings.HasSuffix(target, "]") {
			inode := target[len("socket:[") : len(target)-1]
			if inode != "" {
				inodes[inode] = struct{}{}
			}
		}
	}
	return inodes
}

func readProcNetDirectConnections(procNetDir string, excludedInodes map[string]struct{}, active []ConnectionItem) []ConnectionItem {
	return readProcNetDirectConnectionsWithTraffic(procNetDir, excludedInodes, active, nil)
}

func readProcNetDirectConnectionsWithTraffic(
	procNetDir string,
	excludedInodes map[string]struct{},
	active []ConnectionItem,
	traffic *kernelTrafficIndex,
) []ConnectionItem {
	bySrcPortDest := make(map[string]struct{}, len(active))
	byUIDDest := make(map[string]struct{}, len(active))
	for _, item := range active {
		destIP := normalizeIPString(item.Metadata.DestinationIP)
		destPort := strings.TrimSpace(item.Metadata.DestinationPort)
		if destIP == "" || destPort == "" {
			continue
		}
		if srcPort := strings.TrimSpace(item.Metadata.SourcePort); srcPort != "" {
			bySrcPortDest[srcPort+"|"+destIP+":"+destPort] = struct{}{}
		}
		if item.Metadata.UID >= 0 {
			byUIDDest[strconv.Itoa(item.Metadata.UID)+"|"+destIP+":"+destPort] = struct{}{}
		}
	}

	seenIndex := make(map[string]int)
	result := make([]ConnectionItem, 0, 32)
	sources := []struct {
		file  string
		proto string
		isTCP bool
	}{
		{"tcp", "tcp", true},
		{"tcp6", "tcp", true},
		{"udp", "udp", false},
		{"udp6", "udp", false},
	}

	for _, src := range sources {
		file, err := os.Open(filepath.Join(procNetDir, src.file))
		if err != nil {
			continue
		}
		parseProcNetEntries(file, src.proto, src.isTCP, excludedInodes, bySrcPortDest, byUIDDest, traffic, seenIndex, &result, maxKernelDirectConnections)
		_ = file.Close()
	}
	return result
}

func parseProcNetEntries(
	file *os.File,
	proto string,
	isTCP bool,
	excludedInodes map[string]struct{},
	bySrcPortDest map[string]struct{},
	byUIDDest map[string]struct{},
	traffic *kernelTrafficIndex,
	seenIndex map[string]int,
	result *[]ConnectionItem,
	maxItems int,
) {
	if maxItems <= 0 {
		return
	}
	scanner := bufio.NewScanner(file)
	// Skip header line
	if !scanner.Scan() {
		return
	}
	for scanner.Scan() {
		fields := strings.Fields(scanner.Text())
		if len(fields) < 10 {
			continue
		}
		state := fields[3]
		if isTCP {
			// 01 = ESTABLISHED, 02 = SYN_SENT
			if state != "01" && state != "02" {
				continue
			}
		} else {
			// 01 = connected UDP socket with a remote peer
			if state != "01" {
				continue
			}
		}

		inode := fields[9]
		if inode == "0" {
			continue
		}
		if _, skip := excludedInodes[inode]; skip {
			continue
		}

		localIP, localPort, okLocal := parseProcAddrPort(fields[1])
		remIP, remPort, okRem := parseProcAddrPort(fields[2])
		if !okLocal || !okRem || remPort == 0 {
			continue
		}
		if isIgnoredProcIP(remIP) || localIP.IsLoopback() {
			continue
		}

		uid, err := strconv.Atoi(fields[7])
		if err != nil || uid < 0 {
			uid = -1
		}
		// Skip local root DNS chatter
		if uid == 0 && remPort == 53 {
			continue
		}

		localIPStr := localIP.String()
		remIPStr := remIP.String()
		remPortStr := strconv.Itoa(int(remPort))
		localPortStr := strconv.Itoa(int(localPort))

		if _, dup := bySrcPortDest[localPortStr+"|"+remIPStr+":"+remPortStr]; dup {
			continue
		}
		if uid >= 0 {
			if _, dup := byUIDDest[strconv.Itoa(uid)+"|"+remIPStr+":"+remPortStr]; dup {
				continue
			}
		}

		stats := traffic.lookup(proto, inode, localIPStr, localPortStr, remIPStr, remPortStr)
		dedupeKey := strconv.Itoa(uid) + "|" + proto + "|" + remIPStr + ":" + remPortStr
		if idx, dup := seenIndex[dedupeKey]; dup {
			(*result)[idx].Upload += stats.Upload
			(*result)[idx].Download += stats.Download
			continue
		}
		if len(*result) >= maxItems {
			continue
		}
		seenIndex[dedupeKey] = len(*result)

		*result = append(*result, ConnectionItem{
			ID:       "kernel:" + dedupeKey,
			Active:   true,
			Upload:   stats.Upload,
			Download: stats.Download,
			Chains:   []string{"direct"},
			Rule:     "内核直连",
			Metadata: ConnectionMetadata{
				Network:         proto,
				Type:            "direct",
				SourceIP:        localIPStr,
				DestinationIP:   remIPStr,
				SourcePort:      localPortStr,
				DestinationPort: remPortStr,
				UID:             uid,
			},
		})
	}
}

func parseProcAddrPort(token string) (netip.Addr, uint16, bool) {
	ipHex, portHex, ok := strings.Cut(token, ":")
	if !ok {
		return netip.Addr{}, 0, false
	}
	portVal, err := strconv.ParseUint(portHex, 16, 16)
	if err != nil {
		return netip.Addr{}, 0, false
	}
	raw, err := hex.DecodeString(ipHex)
	if err != nil {
		return netip.Addr{}, 0, false
	}
	switch len(raw) {
	case 4:
		// Little-endian 32-bit word on Linux arm64/amd64
		addr := netip.AddrFrom4([4]byte{raw[3], raw[2], raw[1], raw[0]})
		return addr, uint16(portVal), true
	case 16:
		var b [16]byte
		for i := 0; i < 16; i += 4 {
			b[i] = raw[i+3]
			b[i+1] = raw[i+2]
			b[i+2] = raw[i+1]
			b[i+3] = raw[i]
		}
		addr := netip.AddrFrom16(b).Unmap()
		return addr, uint16(portVal), true
	default:
		return netip.Addr{}, 0, false
	}
}

func isIgnoredProcIP(addr netip.Addr) bool {
	if !addr.IsValid() || addr.IsUnspecified() || addr.IsLoopback() || addr.IsMulticast() || addr.IsLinkLocalUnicast() || addr.IsLinkLocalMulticast() {
		return true
	}
	return false
}

func normalizeIPString(raw string) string {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return ""
	}
	if addr, err := netip.ParseAddr(trimmed); err == nil {
		return addr.Unmap().String()
	}
	return trimmed
}
