package service

import (
	"context"
	json "encoding/json/v2"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"regexp"
	"strconv"
	"strings"
	"time"

	"github.com/Fanju6/NetProxy-Magisk/src/native/netproxy/internal/logfile"
)

const (
	connectionsMaxBodyBytes = 4 * 1024 * 1024
	recentLogTailLines      = 400
	maxRecentLogConnections = 60
)

type ConnectionsSnapshot struct {
	Running       bool             `json:"running"`
	DownloadTotal int64            `json:"download_total"`
	UploadTotal   int64            `json:"upload_total"`
	Connections   []ConnectionItem `json:"connections"`
}

type ConnectionItem struct {
	ID          string             `json:"id"`
	Active      bool               `json:"active"`
	Upload      int64              `json:"upload"`
	Download    int64              `json:"download"`
	Start       string             `json:"start"`
	Chains      []string           `json:"chains"`
	Rule        string             `json:"rule"`
	RulePayload string             `json:"rule_payload"`
	Metadata    ConnectionMetadata `json:"metadata"`
}

type ConnectionMetadata struct {
	Network         string `json:"network"`
	Type            string `json:"type"`
	SourceIP        string `json:"source_ip"`
	DestinationIP   string `json:"destination_ip"`
	SourcePort      string `json:"source_port"`
	DestinationPort string `json:"destination_port"`
	Host            string `json:"host"`
	SniffHost       string `json:"sniff_host"`
	DNSMode         string `json:"dns_mode"`
	UID             int    `json:"uid"`
	Process         string `json:"process"`
	ProcessPath     string `json:"process_path"`
}

type clashConnectionsPayload struct {
	DownloadTotal int64                 `json:"downloadTotal"`
	UploadTotal   int64                 `json:"uploadTotal"`
	Connections   []clashConnectionItem `json:"connections"`
}

type clashConnectionItem struct {
	ID          string                  `json:"id"`
	Upload      int64                   `json:"upload"`
	Download    int64                   `json:"download"`
	Start       string                  `json:"start"`
	Chains      []string                `json:"chains"`
	Rule        string                  `json:"rule"`
	RulePayload string                  `json:"rulePayload"`
	Metadata    clashConnectionMetadata `json:"metadata"`
}

type clashConnectionMetadata struct {
	Network         string `json:"network"`
	Type            string `json:"type"`
	SourceIP        string `json:"sourceIP"`
	DestinationIP   string `json:"destinationIP"`
	SourcePort      string `json:"sourcePort"`
	DestinationPort string `json:"destinationPort"`
	Host            string `json:"host"`
	SniffHost       string `json:"sniffHost"`
	DNSMode         string `json:"dnsMode"`
	UID             *int   `json:"uid"`
	Process         string `json:"process"`
	ProcessPath     string `json:"processPath"`
}

func ReadConnections(ctx context.Context, options Options, runtimeConfig string, coreLogPath string) (ConnectionsSnapshot, error) {
	empty := ConnectionsSnapshot{Running: false, Connections: []ConnectionItem{}}
	state, err := ReadRecordedState(options.StateFile)
	if err != nil || state.State != "ready" {
		return empty, nil
	}
	snapshot, err := queryClashConnections(ctx, runtimeConfig)
	if err != nil {
		return ConnectionsSnapshot{}, err
	}
	if coreLogPath != "" {
		if recent := readRecentLogConnections(coreLogPath, snapshot.Connections); len(recent) > 0 {
			snapshot.Connections = append(snapshot.Connections, recent...)
		}
	}
	return snapshot, nil
}

func queryClashConnections(ctx context.Context, runtimeConfig string) (ConnectionsSnapshot, error) {
	var cfg struct {
		Experimental struct {
			Clash struct {
				Controller string `json:"external_controller"`
				Secret     string `json:"secret"`
			} `json:"clash_api"`
		} `json:"experimental"`
	}
	content, err := os.ReadFile(runtimeConfig)
	if err != nil || json.Unmarshal(content, &cfg) != nil {
		return ConnectionsSnapshot{}, policyError("api_failed", "无法读取核心连接接口配置")
	}
	clash := cfg.Experimental.Clash
	host, port, err := net.SplitHostPort(strings.TrimSpace(clash.Controller))
	n, portErr := strconv.ParseUint(port, 10, 16)
	ip := net.ParseIP(host)
	if err != nil || portErr != nil || n == 0 || ip == nil || !ip.IsLoopback() {
		return ConnectionsSnapshot{}, policyError("api_failed", "实时连接查看需要启用本机 Clash 接口")
	}
	endpoint := url.URL{Scheme: "http", Host: strings.TrimSpace(clash.Controller), Path: "/connections"}
	reqCtx, cancel := context.WithTimeout(ctx, 3*time.Second)
	defer cancel()
	request, err := http.NewRequestWithContext(reqCtx, http.MethodGet, endpoint.String(), nil)
	if err != nil {
		return ConnectionsSnapshot{}, policyError("api_failed", "无法构建核心连接接口请求")
	}
	if clash.Secret != "" {
		request.Header.Set("Authorization", "Bearer "+clash.Secret)
	}
	transport := &http.Transport{}
	defer transport.CloseIdleConnections()
	client := http.Client{
		Transport:     transport,
		CheckRedirect: func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse },
	}
	response, err := client.Do(request)
	if err != nil {
		return ConnectionsSnapshot{}, policyError("api_failed", "无法访问核心连接接口")
	}
	defer response.Body.Close()
	if response.StatusCode != http.StatusOK {
		return ConnectionsSnapshot{}, policyError("api_failed", "核心连接接口返回异常状态")
	}
	var payload clashConnectionsPayload
	if err := json.UnmarshalRead(io.LimitReader(response.Body, connectionsMaxBodyBytes), &payload); err != nil {
		return ConnectionsSnapshot{}, policyError("api_failed", "解析核心连接数据失败")
	}
	items := make([]ConnectionItem, 0, len(payload.Connections))
	for _, conn := range payload.Connections {
		chains := conn.Chains
		if chains == nil {
			chains = []string{}
		}
		cleanPath, parsedUID := parseClashProcessPath(conn.Metadata.ProcessPath)
		uid := parsedUID
		if conn.Metadata.UID != nil {
			uid = *conn.Metadata.UID
		}
		effectiveHost := strings.TrimSpace(conn.Metadata.Host)
		sniffHost := strings.TrimSpace(conn.Metadata.SniffHost)
		if effectiveHost == "" {
			effectiveHost = sniffHost
		}
		items = append(items, ConnectionItem{
			ID:          conn.ID,
			Active:      true,
			Upload:      conn.Upload,
			Download:    conn.Download,
			Start:       conn.Start,
			Chains:      chains,
			Rule:        conn.Rule,
			RulePayload: conn.RulePayload,
			Metadata: ConnectionMetadata{
				Network:         conn.Metadata.Network,
				Type:            conn.Metadata.Type,
				SourceIP:        conn.Metadata.SourceIP,
				DestinationIP:   conn.Metadata.DestinationIP,
				SourcePort:      conn.Metadata.SourcePort,
				DestinationPort: conn.Metadata.DestinationPort,
				Host:            effectiveHost,
				SniffHost:       sniffHost,
				DNSMode:         conn.Metadata.DNSMode,
				UID:             uid,
				Process:         conn.Metadata.Process,
				ProcessPath:     cleanPath,
			},
		})
	}
	return ConnectionsSnapshot{
		Running:       true,
		DownloadTotal: payload.DownloadTotal,
		UploadTotal:   payload.UploadTotal,
		Connections:   items,
	}, nil
}

var androidUserRegex = regexp.MustCompile(`^u(\d+)_a(\d+)$`)

// parseClashProcessPath parses sing-box Clash API processPath formats:
// - "com.tencent.mm (10234)" -> ("com.tencent.mm", 10234)
// - "com.tencent.mm (u0_a234)" -> ("com.tencent.mm", 10234)
// - "/data/adb/.../netproxyctl (root)" -> ("/data/adb/.../netproxyctl", 0)
// - "10234" -> ("", 10234)
// - "" -> ("", -1)
func parseClashProcessPath(raw string) (string, int) {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return "", -1
	}
	if n, err := strconv.Atoi(trimmed); err == nil && n >= 0 {
		return "", n
	}
	uid := -1
	clean := trimmed
	if strings.HasSuffix(trimmed, ")") {
		if idx := strings.LastIndex(trimmed, " ("); idx > 0 {
			inside := strings.TrimSpace(trimmed[idx+2 : len(trimmed)-1])
			if parsed, ok := parseUserOrUID(inside); ok {
				uid = parsed
				clean = strings.TrimSpace(trimmed[:idx])
			}
		}
	}
	return clean, uid
}

func parseUserOrUID(value string) (int, bool) {
	v := strings.TrimSpace(value)
	if v == "" {
		return -1, false
	}
	if n, err := strconv.Atoi(v); err == nil && n >= 0 {
		return n, true
	}
	switch strings.ToLower(v) {
	case "root":
		return 0, true
	case "system":
		return 1000, true
	case "radio":
		return 1001, true
	}
	if m := androidUserRegex.FindStringSubmatch(v); len(m) == 3 {
		userID, err1 := strconv.Atoi(m[1])
		appOffset, err2 := strconv.Atoi(m[2])
		if err1 == nil && err2 == nil {
			return userID*100000 + 10000 + appOffset, true
		}
	}
	return -1, false
}

type logProcessMeta struct {
	processPath string
	uid         int
}

var (
	logConnIDRegex       = regexp.MustCompile(`\[(\d+)\s+[^]]+\]`)
	logPackageRegex      = regexp.MustCompile(`router:\s+found package name:\s+(.+)$`)
	logProcessPathRegex  = regexp.MustCompile(`router:\s+found process path:\s+([^,]+)(?:,\s+user(?: id)?:\s+(.+))?$`)
	logDirectRegex       = regexp.MustCompile(`outbound/direct\[([^\]]+)\]:\s+outbound\s+(packet\s+)?connection\s+to\s+(\S+)`)
	logBlockRegex        = regexp.MustCompile(`outbound/block\[([^\]]+)\]:\s+blocked\s+(packet\s+)?connection\s+to\s+(\S+)`)
	logTimestampPrefixRe = regexp.MustCompile(`^(?:[+-]\d{4}\s+)?(\d{4}-\d{2}-\d{2}[ T]\d{2}:\d{2}:\d{2})`)
)

func readRecentLogConnections(coreLogPath string, active []ConnectionItem) []ConnectionItem {
	content, err := logfile.TailLines(coreLogPath, recentLogTailLines)
	if err != nil || len(content) == 0 {
		return nil
	}
	return parseRecentLogConnections(string(content), active)
}

func parseRecentLogConnections(content string, active []ConnectionItem) []ConnectionItem {
	lines := strings.Split(content, "\n")
	procByConnID := make(map[string]logProcessMeta)
	for _, line := range lines {
		idMatch := logConnIDRegex.FindStringSubmatch(line)
		if len(idMatch) < 2 {
			continue
		}
		connID := idMatch[1]
		if m := logPackageRegex.FindStringSubmatch(line); len(m) == 2 {
			pkg := strings.TrimSpace(strings.Split(m[1], ",")[0])
			meta := procByConnID[connID]
			if meta.uid == 0 && meta.processPath == "" {
				meta.uid = -1
			}
			meta.processPath = pkg
			procByConnID[connID] = meta
			continue
		}
		if m := logProcessPathRegex.FindStringSubmatch(line); len(m) >= 2 {
			meta := procByConnID[connID]
			if meta.processPath == "" {
				meta.processPath = strings.TrimSpace(m[1])
			}
			if meta.uid == 0 && meta.processPath != "" {
				meta.uid = -1
			}
			if len(m) >= 3 && strings.TrimSpace(m[2]) != "" {
				if parsed, ok := parseUserOrUID(m[2]); ok {
					meta.uid = parsed
				}
			}
			procByConnID[connID] = meta
		}
	}

	activeKeys := make(map[string]struct{}, len(active))
	for _, item := range active {
		key := strings.ToLower(item.Metadata.Host) + "|" + item.Metadata.DestinationIP + ":" + item.Metadata.DestinationPort
		activeKeys[key] = struct{}{}
	}

	seenRecent := make(map[string]struct{})
	recent := make([]ConnectionItem, 0, maxRecentLogConnections)
	for i := len(lines) - 1; i >= 0 && len(recent) < maxRecentLogConnections; i-- {
		line := strings.TrimSpace(lines[i])
		if line == "" {
			continue
		}
		var routeTag, target string
		var isPacket bool
		if m := logDirectRegex.FindStringSubmatch(line); len(m) == 4 {
			routeTag = "direct"
			isPacket = strings.TrimSpace(m[2]) != ""
			target = strings.TrimSpace(m[3])
		} else if m := logBlockRegex.FindStringSubmatch(line); len(m) == 4 {
			routeTag = "block"
			isPacket = strings.TrimSpace(m[2]) != ""
			target = strings.TrimSpace(m[3])
		} else {
			continue
		}

		host, destIP, destPort := splitTargetHostPort(target)
		dedupeKey := routeTag + "|" + strings.ToLower(host) + "|" + destIP + ":" + destPort
		if _, dup := seenRecent[dedupeKey]; dup {
			continue
		}
		if _, live := activeKeys[strings.ToLower(host)+"|"+destIP+":"+destPort]; live {
			continue
		}
		seenRecent[dedupeKey] = struct{}{}

		uid := -1
		processPath := ""
		connID := ""
		if idMatch := logConnIDRegex.FindStringSubmatch(line); len(idMatch) >= 2 {
			connID = idMatch[1]
			if meta, ok := procByConnID[connID]; ok {
				processPath = meta.processPath
				uid = meta.uid
			}
		}
		startTime := ""
		if ts := logTimestampPrefixRe.FindStringSubmatch(line); len(ts) >= 2 {
			startTime = ts[1]
		}
		network := "tcp"
		if isPacket {
			network = "udp"
		}
		id := "log-" + routeTag + "-" + target
		if connID != "" {
			id = "log-" + connID + "-" + routeTag
		}
		recent = append(recent, ConnectionItem{
			ID:       id,
			Active:   false,
			Upload:   0,
			Download: 0,
			Start:    startTime,
			Chains:   []string{routeTag},
			Rule:     "",
			Metadata: ConnectionMetadata{
				Network:         network,
				Type:            "log",
				DestinationIP:   destIP,
				DestinationPort: destPort,
				Host:            host,
				UID:             uid,
				ProcessPath:     processPath,
			},
		})
	}
	return recent
}

func splitTargetHostPort(target string) (host, destIP, port string) {
	h, p, err := net.SplitHostPort(target)
	if err != nil {
		h = strings.Trim(target, "[]")
		p = ""
	}
	if net.ParseIP(h) != nil {
		return "", h, p
	}
	return h, "", p
}
