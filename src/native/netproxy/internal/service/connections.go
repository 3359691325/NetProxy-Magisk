package service

import (
	"context"
	json "encoding/json/v2"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"strconv"
	"strings"
	"time"
)

const connectionsMaxBodyBytes = 4 * 1024 * 1024

type ConnectionsSnapshot struct {
	Running       bool             `json:"running"`
	DownloadTotal int64            `json:"download_total"`
	UploadTotal   int64            `json:"upload_total"`
	Connections   []ConnectionItem `json:"connections"`
}

type ConnectionItem struct {
	ID          string             `json:"id"`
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
	DNSMode         string `json:"dnsMode"`
	UID             int    `json:"uid"`
	Process         string `json:"process"`
	ProcessPath     string `json:"processPath"`
}

func ReadConnections(ctx context.Context, options Options, runtimeConfig string) (ConnectionsSnapshot, error) {
	empty := ConnectionsSnapshot{Running: false, Connections: []ConnectionItem{}}
	state, err := ReadRecordedState(options.StateFile)
	if err != nil || state.State != "ready" {
		return empty, nil
	}
	return queryClashConnections(ctx, runtimeConfig)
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
		items = append(items, ConnectionItem{
			ID:          conn.ID,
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
				Host:            conn.Metadata.Host,
				DNSMode:         conn.Metadata.DNSMode,
				UID:             conn.Metadata.UID,
				Process:         conn.Metadata.Process,
				ProcessPath:     conn.Metadata.ProcessPath,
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
