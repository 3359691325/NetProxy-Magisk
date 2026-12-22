package service

import (
	"net"
	"net/netip"
	"os"
	"strconv"
	"strings"
	"sync"

	"github.com/sagernet/netlink"
	"golang.org/x/sys/unix"
)

const conntrackAcctSysctlPath = "/proc/sys/net/netfilter/nf_conntrack_acct"

var enableConntrackAcctOnce sync.Once

type socketTraffic struct {
	Upload   int64
	Download int64
}

type kernelTrafficIndex struct {
	byInode    map[string]socketTraffic
	byTuple    map[string]socketTraffic
	byPortDest map[string]socketTraffic
}

func newKernelTrafficIndex() *kernelTrafficIndex {
	return &kernelTrafficIndex{
		byInode:    make(map[string]socketTraffic),
		byTuple:    make(map[string]socketTraffic),
		byPortDest: make(map[string]socketTraffic),
	}
}

func (idx *kernelTrafficIndex) addInode(inode string, up, down int64) {
	if idx == nil || inode == "" || inode == "0" || (up <= 0 && down <= 0) {
		return
	}
	cur := idx.byInode[inode]
	if up > cur.Upload {
		cur.Upload = up
	}
	if down > cur.Download {
		cur.Download = down
	}
	idx.byInode[inode] = cur
}

func (idx *kernelTrafficIndex) addTuple(proto, srcIP string, srcPort uint16, dstIP string, dstPort uint16, up, down int64) {
	if idx == nil || proto == "" || dstIP == "" || dstPort == 0 || (up <= 0 && down <= 0) {
		return
	}
	srcPortStr := strconv.Itoa(int(srcPort))
	dstPortStr := strconv.Itoa(int(dstPort))
	if srcIP != "" && srcPort > 0 {
		key := flowTupleKey(proto, srcIP, srcPortStr, dstIP, dstPortStr)
		cur := idx.byTuple[key]
		if up > cur.Upload {
			cur.Upload = up
		}
		if down > cur.Download {
			cur.Download = down
		}
		idx.byTuple[key] = cur
	}
	if srcPort > 0 {
		portKey := flowPortDestKey(proto, srcPortStr, dstIP, dstPortStr)
		cur := idx.byPortDest[portKey]
		if up > cur.Upload {
			cur.Upload = up
		}
		if down > cur.Download {
			cur.Download = down
		}
		idx.byPortDest[portKey] = cur
	}
}

func (idx *kernelTrafficIndex) lookup(proto, inode, localIP, localPort, remIP, remPort string) socketTraffic {
	if idx == nil {
		return socketTraffic{}
	}
	var best socketTraffic
	merge := func(candidate socketTraffic) {
		if candidate.Upload > best.Upload {
			best.Upload = candidate.Upload
		}
		if candidate.Download > best.Download {
			best.Download = candidate.Download
		}
	}
	if proto == "tcp" && inode != "" && inode != "0" {
		if v, ok := idx.byInode[inode]; ok {
			merge(v)
		}
	}
	if localIP != "" && localPort != "" && remIP != "" && remPort != "" {
		if v, ok := idx.byTuple[flowTupleKey(proto, localIP, localPort, remIP, remPort)]; ok {
			merge(v)
		}
	}
	if best.Upload == 0 && best.Download == 0 && localPort != "" && remIP != "" && remPort != "" {
		if v, ok := idx.byPortDest[flowPortDestKey(proto, localPort, remIP, remPort)]; ok {
			merge(v)
		}
	}
	return best
}

func flowTupleKey(proto, localIP, localPort, remIP, remPort string) string {
	return proto + "|" + localIP + ":" + localPort + "->" + remIP + ":" + remPort
}

func flowPortDestKey(proto, localPort, remIP, remPort string) string {
	return proto + "|" + localPort + "->" + remIP + ":" + remPort
}

func normalizeNetIP(ip net.IP) string {
	if len(ip) == 0 {
		return ""
	}
	if addr, ok := netip.AddrFromSlice(ip); ok {
		return addr.Unmap().String()
	}
	return ""
}

func ensureConntrackAccountingEnabled() {
	enableConntrackAcctOnce.Do(func() {
		raw, err := os.ReadFile(conntrackAcctSysctlPath)
		if err != nil {
			return
		}
		if strings.TrimSpace(string(raw)) == "0" {
			_ = os.WriteFile(conntrackAcctSysctlPath, []byte("1\n"), 0o644)
		}
	})
}

func collectKernelTrafficIndex() *kernelTrafficIndex {
	ensureConntrackAccountingEnabled()
	idx := newKernelTrafficIndex()

	// 1. TCP per-socket byte counters via NETLINK_INET_DIAG (tcp_info).
	for _, family := range []uint8{unix.AF_INET, unix.AF_INET6} {
		entries, err := netlink.SocketDiagTCPInfo(family)
		if err != nil {
			continue
		}
		for _, resp := range entries {
			if resp == nil || resp.InetDiagMsg == nil || resp.TCPInfo == nil {
				continue
			}
			up := resp.TCPInfo.Bytes_sent
			if resp.TCPInfo.Bytes_acked > up {
				up = resp.TCPInfo.Bytes_acked
			}
			down := resp.TCPInfo.Bytes_received
			if up == 0 && down == 0 {
				continue
			}
			upInt := int64(up)
			downInt := int64(down)
			if resp.InetDiagMsg.INode > 0 {
				idx.addInode(strconv.FormatUint(uint64(resp.InetDiagMsg.INode), 10), upInt, downInt)
			}
			srcIP := normalizeNetIP(resp.InetDiagMsg.ID.Source)
			dstIP := normalizeNetIP(resp.InetDiagMsg.ID.Destination)
			idx.addTuple(
				"tcp",
				srcIP,
				resp.InetDiagMsg.ID.SourcePort,
				dstIP,
				resp.InetDiagMsg.ID.DestinationPort,
				upInt,
				downInt,
			)
		}
	}

	// 2. TCP + UDP per-flow byte counters via NETLINK_NETFILTER (conntrack).
	for _, family := range []netlink.InetFamily{unix.AF_INET, unix.AF_INET6} {
		flows, err := netlink.ConntrackTableList(netlink.ConntrackTable, family)
		if err != nil {
			continue
		}
		for _, flow := range flows {
			if flow == nil {
				continue
			}
			var proto string
			switch flow.Forward.Protocol {
			case unix.IPPROTO_TCP:
				proto = "tcp"
			case unix.IPPROTO_UDP:
				proto = "udp"
			default:
				continue
			}
			fwdBytes := int64(flow.Forward.Bytes)
			revBytes := int64(flow.Reverse.Bytes)
			if fwdBytes <= 0 && revBytes <= 0 {
				continue
			}
			srcIP := normalizeNetIP(flow.Forward.SrcIP)
			dstIP := normalizeNetIP(flow.Forward.DstIP)
			if srcIP == "" || dstIP == "" {
				continue
			}
			// Outbound client flow: local=Forward.Src -> remote=Forward.Dst
			idx.addTuple(proto, srcIP, flow.Forward.SrcPort, dstIP, flow.Forward.DstPort, fwdBytes, revBytes)
			// Inbound flow symmetry: local=Forward.Dst -> remote=Forward.Src
			if srcIP != dstIP || flow.Forward.SrcPort != flow.Forward.DstPort {
				idx.addTuple(proto, dstIP, flow.Forward.DstPort, srcIP, flow.Forward.SrcPort, revBytes, fwdBytes)
			}
		}
	}

	return idx
}
