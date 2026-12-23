package service

import (
	"net/netip"
	"os"
	"path/filepath"
	"testing"
)

func TestParseProcAddrPort(t *testing.T) {
	// 14.215.177.38 -> 0x0E 0xD7 0xB1 0x26 -> little-endian 26B1D70E, port 443 = 01BB
	addr, port, ok := parseProcAddrPort("26B1D70E:01BB")
	if !ok || addr.String() != "14.215.177.38" || port != 443 {
		t.Fatalf("unexpected ipv4 parse: ok=%v addr=%v port=%d", ok, addr, port)
	}

	// IPv4-mapped IPv6 ::ffff:14.215.177.38
	addr6, port6, ok6 := parseProcAddrPort("0000000000000000FFFF000026B1D70E:01BB")
	if !ok6 || addr6.String() != "14.215.177.38" || port6 != 443 {
		t.Fatalf("unexpected ipv4-mapped ipv6 parse: ok=%v addr=%v port=%d", ok6, addr6, port6)
	}
}

func TestReadProcNetDirectConnectionsFiltersAndDeduplicates(t *testing.T) {
	dir := t.TempDir()
	// 192.168.1.10 -> 0A01A8C0
	// 14.215.177.38 -> 26B1D70E (QQ/WeChat direct)
	// 142.251.150.120 -> 7896FB8E (already proxied in sing-box)
	// 127.0.0.1 -> 0100007F (loopback, ignored)
	// 1.1.1.1 -> 01010101 (sing-box own upstream socket inode 99999, excluded)
	tcpContent := "" +
		"  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode\n" +
		"   0: 0A01A8C0:C350 26B1D70E:01BB 01 00000000:00000000 00:00000000 00000000 10234        0 10001 1 0000 20 4 30 10 -1\n" +
		"   1: 0A01A8C0:C351 26B1D70E:01BB 01 00000000:00000000 00:00000000 00000000 10234        0 10002 1 0000 20 4 30 10 -1\n" +
		"   2: 0A01A8C0:C352 7896FB8E:01BB 01 00000000:00000000 00:00000000 00000000 10250        0 10003 1 0000 20 4 30 10 -1\n" +
		"   3: 0100007F:2382 0100007F:C353 01 00000000:00000000 00:00000000 00000000     0        0 10004 1 0000 20 4 30 10 -1\n" +
		"   4: 0A01A8C0:C354 01010101:01BB 01 00000000:00000000 00:00000000 00000000     0        0 99999 1 0000 20 4 30 10 -1\n" +
		"   5: 0A01A8C0:C355 26B1D70E:01BB 0A 00000000:00000000 00:00000000 00000000 10234        0 10005 1 0000 20 4 30 10 -1\n"

	if err := os.WriteFile(filepath.Join(dir, "tcp"), []byte(tcpContent), 0o600); err != nil {
		t.Fatal(err)
	}

	active := []ConnectionItem{
		{
			ID:     "singbox-1",
			Active: true,
			Chains: []string{"HK-Node", "Proxy"},
			Metadata: ConnectionMetadata{
				SourcePort:      "50002", // 0xC352
				DestinationIP:   "142.251.150.120",
				DestinationPort: "443",
				UID:             10250,
			},
		},
	}

	excluded := map[string]struct{}{"99999": {}}
	got := readProcNetDirectConnections(dir, excluded, active)
	if len(got) != 1 {
		t.Fatalf("expected 1 deduplicated kernel direct connection, got %d: %+v", len(got), got)
	}
	if got[0].Metadata.UID != 10234 || got[0].Metadata.DestinationIP != "14.215.177.38" || got[0].Metadata.DestinationPort != "443" {
		t.Fatalf("unexpected kernel connection: %+v", got[0])
	}
	if !got[0].Active || len(got[0].Chains) != 1 || got[0].Chains[0] != "direct" {
		t.Fatalf("expected active direct connection, got %+v", got[0])
	}
}

func TestReadProcNetDirectConnectionsAggregatesTrafficFromKernelIndex(t *testing.T) {
	dir := t.TempDir()
	// Two TCP sockets from UID 10234 to 14.215.177.38:443 (inodes 10001 and 10002)
	tcpContent := "" +
		"  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode\n" +
		"   0: 0A01A8C0:C350 26B1D70E:01BB 01 00000000:00000000 00:00000000 00000000 10234        0 10001 1 0000 20 4 30 10 -1\n" +
		"   1: 0A01A8C0:C351 26B1D70E:01BB 01 00000000:00000000 00:00000000 00000000 10234        0 10002 1 0000 20 4 30 10 -1\n"
	// One UDP socket from UID 10234 to 14.215.177.38:443 (local 0.0.0.0:50010 -> 0xC35A)
	udpContent := "" +
		"  sl  local_address rem_address   st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode\n" +
		"   0: 00000000:C35A 26B1D70E:01BB 01 00000000:00000000 00:00000000 00000000 10234        0 20001 2 0000 0\n"

	if err := os.WriteFile(filepath.Join(dir, "tcp"), []byte(tcpContent), 0o600); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(dir, "udp"), []byte(udpContent), 0o600); err != nil {
		t.Fatal(err)
	}

	idx := newKernelTrafficIndex()
	// Socket 10001 matched by inode (tcp_info)
	idx.addInode("10001", 1200, 48000)
	// Socket 10002 matched by 5-tuple (conntrack / tcp_info)
	idx.addTuple("tcp", "192.168.1.10", 50001, "14.215.177.38", 443, 800, 12000)
	// UDP socket matched via srcPort->dstIP:dstPort fallback when local IP is 0.0.0.0
	idx.addTuple("udp", "192.168.1.10", 50010, "14.215.177.38", 443, 3500, 95000)

	got := readProcNetDirectConnectionsWithTraffic(dir, nil, nil, idx)
	if len(got) != 2 {
		t.Fatalf("expected 2 direct connections (1 tcp + 1 udp), got %d: %+v", len(got), got)
	}

	byNet := make(map[string]ConnectionItem)
	for _, item := range got {
		byNet[item.Metadata.Network] = item
	}
	tcpItem := byNet["tcp"]
	if tcpItem.Upload != 2000 || tcpItem.Download != 60000 {
		t.Fatalf("expected aggregated TCP traffic up=2000 down=60000, got up=%d down=%d", tcpItem.Upload, tcpItem.Download)
	}
	udpItem := byNet["udp"]
	if udpItem.Upload != 3500 || udpItem.Download != 95000 {
		t.Fatalf("expected UDP traffic up=3500 down=95000, got up=%d down=%d", udpItem.Upload, udpItem.Download)
	}
}

func TestReadProcNetDirectConnectionsFiltersLocalIPv6AndPostScanExcludedInodes(t *testing.T) {
	dir := t.TempDir()
	// Phone's own IPv6: 2408:8459:d020:a16f:249b:561c:69e8:b932
	// In /proc/net/tcp6 (4x little-endian 32-bit words):
	// 24088459 -> 59840824
	// d020a16f -> 6FA120D0
	// 249b561c -> 1C569B24
	// 69e8b932 -> 32B9E869
	selfIPv6 := "598408246FA120D01C569B2432B9E869"
	// Another local interface IPv6: 2408:8459:d020:a16f::1
	otherLocalIPv6 := "598408246FA120D00000000001000000"
	// External IPv6: 2607:f8b0:4023:c0b::bc
	extIPv6 := "B0F807260B0C234000000000BC000000"

	tcp6Content := "" +
		"  sl  local_address                         remote_address                        st tx_queue rx_queue tr tm->when retrnsmt   uid  timeout inode\n" +
		// 0: self-to-self eBPF cgroup accepted socket (uid=0, remPort=42418 -> 0xA5B2)
		"   0: " + selfIPv6 + ":9876 " + selfIPv6 + ":A5B2 01 00000000:00000000 00:00000000 00000000     0        0 30001 1 0000 20 4 30 10 -1\n" +
		// 1: remIP is another local interface IP on device (uid=0)
		"   1: " + selfIPv6 + ":9876 " + otherLocalIPv6 + ":A5B3 01 00000000:00000000 00:00000000 00000000     0        0 30002 1 0000 20 4 30 10 -1\n" +
		// 2: sing-box outbound socket created during scan race window (caught by excludedAfter)
		"   2: " + selfIPv6 + ":C350 " + extIPv6 + ":01BB 01 00000000:00000000 00:00000000 00000000     0        0 30003 1 0000 20 4 30 10 -1\n" +
		// 3: genuine external direct IPv6 socket from an app (uid=10264)
		"   3: " + selfIPv6 + ":C351 " + extIPv6 + ":146C 01 00000000:00000000 00:00000000 00000000 10264        0 30004 1 0000 20 4 30 10 -1\n"

	if err := os.WriteFile(filepath.Join(dir, "tcp6"), []byte(tcp6Content), 0o600); err != nil {
		t.Fatal(err)
	}

	otherLocalAddr, _, ok := parseProcAddrPort(otherLocalIPv6 + ":0050")
	if !ok {
		t.Fatal("failed to parse otherLocalIPv6")
	}
	localAddrs := map[netip.Addr]struct{}{
		otherLocalAddr: {},
	}
	excludedAfter := map[string]struct{}{
		"30003": {},
	}

	got := readProcNetDirectConnectionsWithOptions(dir, nil, excludedAfter, localAddrs, nil, nil)
	if len(got) != 1 {
		t.Fatalf("expected 1 external IPv6 direct connection, got %d: %+v", len(got), got)
	}
	if got[0].Metadata.UID != 10264 || got[0].Metadata.DestinationIP != "2607:f8b0:4023:c0b::bc" || got[0].Metadata.DestinationPort != "5228" {
		t.Fatalf("unexpected direct IPv6 connection: %+v", got[0])
	}
}
