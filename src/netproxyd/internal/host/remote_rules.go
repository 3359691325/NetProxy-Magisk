package host

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/fetch"
	"github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/paths"
)

// RemoteRuleItem 描述一条云端规则集及其本地文件状态。
type RemoteRuleItem struct {
	Tag        string `json:"tag"`
	Format     string `json:"format"`
	URL        string `json:"url"`
	Path       string `json:"path"`
	Exists     bool   `json:"exists"`
	Size       int64  `json:"size"`
	ModifiedAt string `json:"modified_at,omitempty"`
}

// RemoteRuleUpdateItem 描述单条云端规则的更新结果。
type RemoteRuleUpdateItem struct {
	Tag     string `json:"tag"`
	Path    string `json:"path"`
	Updated bool   `json:"updated"`
	Size    int64  `json:"size"`
	Error   string `json:"error,omitempty"`
}

// RemoteRulesUpdateResult 汇总一次云端规则更新的结果。
type RemoteRulesUpdateResult struct {
	Total   int                    `json:"total"`
	Updated int                    `json:"updated"`
	Failed  int                    `json:"failed"`
	Results []RemoteRuleUpdateItem `json:"results"`
}

type rawSingBoxRuleSetConfig struct {
	Route struct {
		RuleSet []rawRuleSetEntry `json:"rule_set"`
	} `json:"route"`
}

type rawRuleSetEntry struct {
	Type        string          `json:"type"`
	Tag         json.RawMessage `json:"tag"`
	Format      string          `json:"format"`
	URL         string          `json:"url"`
	InitialPath string          `json:"initial_path"`
	Path        string          `json:"path"`
}

// ListRemoteRules 读取主配置中的云端规则集并附带本地文件状态。
func ListRemoteRules(options Options) ([]RemoteRuleItem, error) {
	specs, err := parseRemoteRuleSpecs(options.SingBoxDir)
	if err != nil {
		return nil, err
	}
	items := make([]RemoteRuleItem, 0, len(specs))
	for _, spec := range specs {
		item := RemoteRuleItem{
			Tag:    spec.tag,
			Format: spec.format,
			URL:    spec.url,
			Path:   spec.relPath,
		}
		if info, statErr := os.Stat(spec.absPath); statErr == nil && !info.IsDir() {
			item.Exists = true
			item.Size = info.Size()
			item.ModifiedAt = info.ModTime().UTC().Format(time.RFC3339)
		}
		items = append(items, item)
	}
	return items, nil
}

// UpdateRemoteRules 从云端拉取主配置中的所有 remote rule_set 并原子更新本地文件。
func UpdateRemoteRules(ctx context.Context, options Options) (RemoteRulesUpdateResult, error) {
	specs, err := parseRemoteRuleSpecs(options.SingBoxDir)
	if err != nil {
		return RemoteRulesUpdateResult{}, err
	}
	result := RemoteRulesUpdateResult{
		Total:   len(specs),
		Results: make([]RemoteRuleUpdateItem, len(specs)),
	}
	if len(specs) == 0 {
		return result, nil
	}

	proxyURL := detectLocalMixedProxy()
	const maxWorkers = 4
	sem := make(chan struct{}, maxWorkers)
	var wg sync.WaitGroup

	for i, spec := range specs {
		wg.Add(1)
		go func(idx int, s remoteRuleSpec) {
			defer wg.Done()
			select {
			case sem <- struct{}{}:
				defer func() { <-sem }()
			case <-ctx.Done():
				result.Results[idx] = RemoteRuleUpdateItem{
					Tag:   s.tag,
					Path:  s.relPath,
					Error: ctx.Err().Error(),
				}
				return
			}

			size, updateErr := downloadAndSaveRule(ctx, s, proxyURL)
			if updateErr != nil {
				result.Results[idx] = RemoteRuleUpdateItem{
					Tag:   s.tag,
					Path:  s.relPath,
					Error: updateErr.Error(),
				}
				return
			}
			result.Results[idx] = RemoteRuleUpdateItem{
				Tag:     s.tag,
				Path:    s.relPath,
				Updated: true,
				Size:    size,
			}
		}(i, spec)
	}
	wg.Wait()

	for _, item := range result.Results {
		if item.Updated {
			result.Updated++
		} else {
			result.Failed++
		}
	}
	return result, nil
}

type remoteRuleSpec struct {
	tag     string
	format  string
	url     string
	relPath string
	absPath string
}

func parseRemoteRuleSpecs(singBoxDir string) ([]remoteRuleSpec, error) {
	configPath := paths.SingBoxConfig(singBoxDir)
	raw, err := os.ReadFile(configPath)
	if err != nil {
		return nil, fmt.Errorf("读取 sing-box 配置失败: %w", err)
	}
	var parsed rawSingBoxRuleSetConfig
	if err := json.Unmarshal(raw, &parsed); err != nil {
		return nil, fmt.Errorf("解析 sing-box 配置失败: %w", err)
	}

	cleanBase, err := filepath.Abs(filepath.Clean(singBoxDir))
	if err != nil {
		return nil, err
	}

	var specs []remoteRuleSpec
	for _, entry := range parsed.Route.RuleSet {
		if strings.TrimSpace(entry.Type) != "remote" {
			continue
		}
		tags, err := decodeRuleTags(entry.Tag)
		if err != nil {
			return nil, err
		}
		rawPathTemplate := strings.TrimSpace(entry.InitialPath)
		if rawPathTemplate == "" {
			rawPathTemplate = strings.TrimSpace(entry.Path)
		}
		for _, tag := range tags {
			tag = strings.TrimSpace(tag)
			if tag == "" {
				continue
			}
			ruleURL := strings.ReplaceAll(strings.TrimSpace(entry.URL), "{tag}", tag)
			if ruleURL == "" {
				continue
			}
			relPath := strings.ReplaceAll(rawPathTemplate, "{tag}", tag)
			if relPath == "" {
				ext := ".srs"
				if strings.EqualFold(strings.TrimSpace(entry.Format), "source") ||
					strings.HasSuffix(strings.ToLower(strings.SplitN(ruleURL, "?", 2)[0]), ".json") {
					ext = ".json"
				}
				relPath = filepath.ToSlash(filepath.Join("rules", "remote", tag+ext))
			}

			targetPath := relPath
			if !filepath.IsAbs(targetPath) {
				targetPath = filepath.Join(cleanBase, targetPath)
			}
			absPath, err := filepath.Abs(filepath.Clean(targetPath))
			if err != nil {
				return nil, err
			}
			if !strings.HasPrefix(absPath, cleanBase+string(filepath.Separator)) {
				return nil, fmt.Errorf("规则路径超出允许目录: %s", relPath)
			}

			specs = append(specs, remoteRuleSpec{
				tag:     tag,
				format:  strings.TrimSpace(entry.Format),
				url:     ruleURL,
				relPath: relPath,
				absPath: absPath,
			})
		}
	}
	return specs, nil
}

func decodeRuleTags(raw json.RawMessage) ([]string, error) {
	if len(raw) == 0 {
		return nil, nil
	}
	var single string
	if err := json.Unmarshal(raw, &single); err == nil {
		return []string{single}, nil
	}
	var list []string
	if err := json.Unmarshal(raw, &list); err == nil {
		return list, nil
	}
	return nil, errors.New("rule_set.tag 必须为字符串或字符串数组")
}

func detectLocalMixedProxy() string {
	conn, err := net.DialTimeout("tcp", "127.0.0.1:7080", 150*time.Millisecond)
	if err != nil {
		return ""
	}
	_ = conn.Close()
	return "http://127.0.0.1:7080"
}

func downloadAndSaveRule(ctx context.Context, spec remoteRuleSpec, proxyURL string) (int64, error) {
	var resp fetch.Response
	var err error
	if proxyURL != "" {
		resp, err = fetch.Subscription(ctx, fetch.Request{
			URL:      spec.url,
			ProxyURL: proxyURL,
			Timeout:  45 * time.Second,
		})
	}
	if proxyURL == "" || err != nil {
		resp, err = fetch.Subscription(ctx, fetch.Request{
			URL:     spec.url,
			Timeout: 45 * time.Second,
		})
	}
	if err != nil {
		return 0, err
	}
	if len(resp.Body) == 0 {
		return 0, errors.New("云端返回内容为空")
	}
	if strings.EqualFold(spec.format, "source") || strings.HasSuffix(strings.ToLower(spec.absPath), ".json") {
		if !json.Valid(resp.Body) {
			return 0, errors.New("返回的 JSON 规则格式无效")
		}
	}

	parent := filepath.Dir(spec.absPath)
	if err := os.MkdirAll(parent, 0o755); err != nil {
		return 0, err
	}
	tmp, err := os.CreateTemp(parent, ".rule-update-*")
	if err != nil {
		return 0, err
	}
	tmpPath := tmp.Name()
	cleanup := true
	defer func() {
		if cleanup {
			_ = os.Remove(tmpPath)
		}
	}()

	if _, err := tmp.Write(resp.Body); err != nil {
		_ = tmp.Close()
		return 0, err
	}
	if err := tmp.Chmod(0o644); err != nil {
		_ = tmp.Close()
		return 0, err
	}
	if err := tmp.Close(); err != nil {
		return 0, err
	}
	if err := os.Rename(tmpPath, spec.absPath); err != nil {
		return 0, err
	}
	cleanup = false
	return int64(len(resp.Body)), nil
}
