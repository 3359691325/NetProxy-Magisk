package subscription

import (
	"context"
	json "encoding/json/v2"
	"errors"
	"fmt"
	"net"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"time"

	"github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/catalog"
	"github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/fetch"
	"github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/provider"
)

func subscriptionProxyCandidates(metadata catalog.Metadata) []string {
	var list []string
	add := func(raw string) {
		trimmed := strings.TrimSpace(raw)
		if trimmed == "" {
			return
		}
		for _, existing := range list {
			if existing == trimmed {
				return
			}
		}
		list = append(list, trimmed)
	}
	add(metadata.UpdateProxyNode)
	add(metadata.UpdateProxyFallbackNode)
	return list
}

func findCatalogNodeOutbound(ctx context.Context, root, nodeRef string) (map[string]any, error) {
	nodeRef = strings.TrimSpace(nodeRef)
	if nodeRef == "" {
		return nil, errors.New("未指定节点")
	}
	groups, err := catalog.Scan(ctx, catalog.ScanOptions{Root: root})
	if err != nil {
		return nil, err
	}
	wantGroup, wantTag, hasSlash := strings.Cut(nodeRef, "/")
	for _, snap := range groups {
		if hasSlash && snap.Group.RuntimeTag != wantGroup && snap.Group.Name != wantGroup && snap.Group.ID != wantGroup {
			continue
		}
		providerPath := filepath.Join(root, "groups", snap.Group.ID, "provider.json")
		doc, err := provider.LoadAllowEmpty(ctx, providerPath)
		if err != nil {
			continue
		}
		targetTag := nodeRef
		if hasSlash {
			targetTag = wantTag
		}
		selected, ok := provider.Select(doc, targetTag)
		if !ok || len(selected.Outbounds) == 0 {
			continue
		}
		rawDoc, err := provider.MarshalAllowEmpty(ctx, selected)
		if err != nil {
			return nil, fmt.Errorf("序列化节点 %q 配置失败: %w", nodeRef, err)
		}
		var parsed struct {
			Outbounds []map[string]any `json:"outbounds"`
		}
		if err := json.Unmarshal(rawDoc, &parsed); err != nil || len(parsed.Outbounds) == 0 {
			return nil, fmt.Errorf("解析节点 %q 配置失败: %w", nodeRef, err)
		}
		outbound := parsed.Outbounds[0]
		outbound["tag"] = "target"
		return outbound, nil
	}
	return nil, fmt.Errorf("未在节点库中找到节点 %q", nodeRef)
}

func reserveLocalTCPPort() (int, error) {
	listener, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return 0, err
	}
	addr, ok := listener.Addr().(*net.TCPAddr)
	_ = listener.Close()
	if !ok || addr.Port <= 0 {
		return 0, errors.New("无法分配本地临时代理端口")
	}
	return addr.Port, nil
}

func runWithCatalogNodeProxy(
	ctx context.Context,
	root, singBoxPath, nodeRef string,
	fn func(proxyURL string) (fetch.Response, error),
) (fetch.Response, error) {
	if strings.TrimSpace(singBoxPath) == "" {
		return fetch.Response{}, errors.New("未配置 sing-box 内核路径，无法使用指定节点代理")
	}
	outbound, err := findCatalogNodeOutbound(ctx, root, nodeRef)
	if err != nil {
		return fetch.Response{}, err
	}
	port, err := reserveLocalTCPPort()
	if err != nil {
		return fetch.Response{}, err
	}
	tmpParent := filepath.Join(root, ".sub-proxy-tmp")
	if err := os.MkdirAll(tmpParent, 0o700); err != nil {
		return fetch.Response{}, err
	}
	tmpDir, err := os.MkdirTemp(tmpParent, "node-*")
	if err != nil {
		return fetch.Response{}, err
	}
	defer os.RemoveAll(tmpDir)

	cfg := map[string]any{
		"log": map[string]any{"level": "error"},
		"dns": map[string]any{
			"servers": []map[string]any{
				{"type": "udp", "tag": "dns-local", "server": "223.5.5.5"},
				{"type": "udp", "tag": "dns-backup", "server": "8.8.8.8"},
			},
			"strategy": "prefer_ipv4",
		},
		"inbounds": []map[string]any{
			{
				"type":        "mixed",
				"tag":         "sub-in",
				"listen":      "127.0.0.1",
				"listen_port": port,
			},
		},
		"outbounds": []map[string]any{
			outbound,
			{"type": "direct", "tag": "direct"},
		},
		"route": map[string]any{
			"final":                   "target",
			"default_domain_resolver": "dns-local",
		},
	}
	rawCfg, err := json.Marshal(cfg)
	if err != nil {
		return fetch.Response{}, err
	}
	cfgPath := filepath.Join(tmpDir, "config.json")
	if err := os.WriteFile(cfgPath, rawCfg, 0o600); err != nil {
		return fetch.Response{}, err
	}

	procCtx, cancelProc := context.WithCancel(ctx)
	defer cancelProc()
	cmd := exec.CommandContext(procCtx, singBoxPath, "run", "-c", cfgPath)
	if err := cmd.Start(); err != nil {
		return fetch.Response{}, fmt.Errorf("启动临时节点代理失败: %w", err)
	}
	defer func() {
		cancelProc()
		if cmd.Process != nil {
			_ = cmd.Process.Kill()
		}
		_ = cmd.Wait()
	}()

	addr := fmt.Sprintf("127.0.0.1:%d", port)
	deadline := time.Now().Add(2500 * time.Millisecond)
	ready := false
	for time.Now().Before(deadline) {
		if ctx.Err() != nil {
			return fetch.Response{}, ctx.Err()
		}
		conn, dialErr := net.DialTimeout("tcp", addr, 80*time.Millisecond)
		if dialErr == nil {
			_ = conn.Close()
			ready = true
			break
		}
		time.Sleep(40 * time.Millisecond)
	}
	if !ready {
		return fetch.Response{}, fmt.Errorf("临时节点代理 %q 启动超时", nodeRef)
	}
	return fn("http://" + addr)
}
