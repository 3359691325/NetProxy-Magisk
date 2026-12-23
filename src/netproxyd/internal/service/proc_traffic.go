package service

import (
	"net"
	"net/netip"
	"strconv"
	"strings"
)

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
