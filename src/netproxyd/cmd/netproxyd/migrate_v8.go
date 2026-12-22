package main

import (
	"encoding/json/jsontext"
	json "encoding/json/v2"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strings"

	moduleconfig "github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/config"
	"github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/inbound"
	"github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/paths"
	"github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/platform"
	"github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/provider"
)

const (
	legacyV8ModuleRootPrefix  = "/data/adb/modules/netproxy/"
	legacyV8SingBoxDirPrefix  = "/data/adb/modules/netproxy/config/singbox/"
	v9RelativeSingBoxCacheDB  = "../../data/singbox/cache.db"
)

func prepareLegacyV8InstallHome(layout paths.Layout, target platform.OS, mode installMode, legacyDir, parent, prefix, destination string) error {
	if _, err := os.Lstat(layout.Home); err == nil {
		return errors.New("已存在 V9 用户数据目录，拒绝执行 V8 迁移")
	} else if !errors.Is(err, os.ErrNotExist) {
		return err
	}
	info, err := os.Lstat(legacyDir)
	if err != nil {
		return fmt.Errorf("无法读取 V8 旧版模块目录: %w", err)
	}
	if !info.IsDir() || info.Mode()&os.ModeSymlink != 0 {
		return errors.New("V8 旧版模块目录无效")
	}
	candidate, err := buildLegacyV8Home(layout, target, mode, legacyDir, parent, prefix)
	if err != nil {
		return fmt.Errorf("构建 V8 迁移候选目录失败: %w", err)
	}
	defer os.RemoveAll(candidate)
	if err := setInstallOwner(candidate, target); err != nil {
		return fmt.Errorf("设置 V8 迁移候选目录权限失败: %w", err)
	}
	if err := replaceHome(destination, candidate); err != nil {
		return fmt.Errorf("提交 V8 迁移候选目录失败: %w", err)
	}
	return nil
}

func buildLegacyV8Home(layout paths.Layout, target platform.OS, mode installMode, legacyDir, parent, prefix string) (string, error) {
	candidate, err := os.MkdirTemp(parent, prefix)
	if err != nil {
		return "", err
	}
	cleanup := func(err error) (string, error) {
		return "", errors.Join(err, os.RemoveAll(candidate))
	}
	next := layout
	next.Home = candidate
	next.StateRoot = filepath.Join(candidate, "runtime", "state")
	if err := initializeHome(next, target); err != nil {
		return cleanup(fmt.Errorf("初始化 V9 默认数据失败: %w", err))
	}
	if mode == installFresh {
		return candidate, nil
	}
	if err := migrateLegacyV8Catalog(legacyDir, next); err != nil {
		return cleanup(err)
	}
	if err := migrateLegacyV8Logs(legacyDir, next); err != nil {
		return cleanup(err)
	}
	if mode == installNodes {
		return candidate, nil
	}
	if err := migrateLegacyV8HostConfig(legacyDir, next); err != nil {
		return cleanup(err)
	}
	if err := migrateLegacyV8InboundConfig(legacyDir, next); err != nil {
		return cleanup(err)
	}
	if err := migrateLegacyV8SingBoxConfig(legacyDir, next); err != nil {
		return cleanup(err)
	}
	if err := migrateLegacyV8RulesDir(legacyDir, next); err != nil {
		return cleanup(err)
	}
	if err := migrateLegacyV8CacheDB(legacyDir, next); err != nil {
		return cleanup(err)
	}
	return candidate, nil
}

func migrateLegacyV8HostConfig(legacyDir string, next paths.Layout) error {
	src := filepath.Join(legacyDir, "config", "module.json")
	info, err := os.Lstat(src)
	if errors.Is(err, os.ErrNotExist) {
		return nil
	}
	if err != nil {
		return fmt.Errorf("读取 V8 module.json 失败: %w", err)
	}
	if !info.Mode().IsRegular() {
		return errors.New("V8 module.json 必须是普通文件")
	}
	content, err := os.ReadFile(src)
	if err != nil {
		return fmt.Errorf("读取 V8 module.json 失败: %w", err)
	}
	cfg, err := moduleconfig.ParseModule(content)
	if err != nil {
		return fmt.Errorf("迁移 V8 module.json 失败: %w", err)
	}
	encoded, err := json.Marshal(cfg, json.Deterministic(true), jsontext.WithIndent("  "))
	if err != nil {
		return fmt.Errorf("序列化 V9 netproxy.json 失败: %w", err)
	}
	encoded = append(encoded, '\n')
	return provider.WriteAtomic(next.HostConfig(), encoded, 0600)
}

func migrateLegacyV8InboundConfig(legacyDir string, next paths.Layout) error {
	src := filepath.Join(legacyDir, "config", "singbox", "inbound.json")
	info, err := os.Lstat(src)
	if errors.Is(err, os.ErrNotExist) {
		return nil
	}
	if err != nil {
		return fmt.Errorf("读取 V8 inbound.json 失败: %w", err)
	}
	if !info.Mode().IsRegular() {
		return errors.New("V8 inbound.json 必须是普通文件")
	}
	content, err := os.ReadFile(src)
	if err != nil {
		return fmt.Errorf("读取 V8 inbound.json 失败: %w", err)
	}
	migrated, err := migrateV8InboundJSON(content)
	if err != nil {
		return fmt.Errorf("迁移 V8 inbound.json 失败: %w", err)
	}
	return provider.WriteAtomic(next.InboundConfig(), migrated, 0600)
}

func migrateV8InboundJSON(content []byte) ([]byte, error) {
	var raw map[string]jsontext.Value
	if err := json.Unmarshal(content, &raw); err != nil || raw == nil {
		return nil, errors.New("V8 inbound.json JSON 格式无效")
	}
	filtered := make(map[string]jsontext.Value, 5)
	for _, key := range []string{"backend", "root_policy", "app", "ebpf", "tun"} {
		if value, ok := raw[key]; ok {
			filtered[key] = value
		}
	}
	if rawApp, ok := filtered["app"]; ok {
		var app map[string]any
		if err := json.Unmarshal(rawApp, &app); err == nil && app != nil {
			changed := false
			for _, field := range []string{"proxy_apps", "bypass_apps"} {
				items, ok := app[field].([]any)
				if !ok {
					continue
				}
				for i, item := range items {
					pkg, ok := item.(string)
					if ok && pkg != "" && !strings.Contains(pkg, ":") {
						items[i] = "0:" + pkg
						changed = true
					}
				}
			}
			if changed {
				if encodedApp, err := json.Marshal(app, json.Deterministic(true)); err == nil {
					filtered["app"] = encodedApp
				}
			}
		}
	}
	encoded, err := json.Marshal(filtered, json.Deterministic(true), jsontext.WithIndent("  "))
	if err != nil {
		return nil, err
	}
	if _, err := inbound.Parse(encoded); err != nil {
		return nil, err
	}
	return append(encoded, '\n'), nil
}

func migrateLegacyV8SingBoxConfig(legacyDir string, next paths.Layout) error {
	src := filepath.Join(legacyDir, "config", "singbox", "config.json")
	info, err := os.Lstat(src)
	if errors.Is(err, os.ErrNotExist) {
		return nil
	}
	if err != nil {
		return fmt.Errorf("读取 V8 sing-box config.json 失败: %w", err)
	}
	if !info.Mode().IsRegular() {
		return errors.New("V8 sing-box config.json 必须是普通文件")
	}
	content, err := os.ReadFile(src)
	if err != nil {
		return fmt.Errorf("读取 V8 sing-box config.json 失败: %w", err)
	}
	migrated, err := migrateV8SingBoxConfigJSON(content)
	if err != nil {
		return fmt.Errorf("迁移 V8 sing-box config.json 失败: %w", err)
	}
	return provider.WriteAtomic(paths.SingBoxConfig(next.SingBoxDir()), migrated, 0600)
}

func migrateV8SingBoxConfigJSON(content []byte) ([]byte, error) {
	var root map[string]jsontext.Value
	if err := json.Unmarshal(content, &root); err != nil || root == nil {
		return nil, errors.New("V8 sing-box config.json JSON 格式无效")
	}
	if rawExp, ok := root["experimental"]; ok {
		var experimental map[string]any
		if err := json.Unmarshal(rawExp, &experimental); err == nil && experimental != nil {
			expChanged := false
			if cacheFile, ok := experimental["cache_file"].(map[string]any); ok {
				if pathVal, ok := cacheFile["path"].(string); ok && strings.HasPrefix(pathVal, legacyV8ModuleRootPrefix) {
					cacheFile["path"] = v9RelativeSingBoxCacheDB
					expChanged = true
				}
			}
			if clashAPI, ok := experimental["clash_api"].(map[string]any); ok {
				if ctrl, ok := clashAPI["external_controller"].(string); ok && strings.HasSuffix(ctrl, ":9090") {
					clashAPI["external_controller"] = strings.TrimSuffix(ctrl, ":9090") + ":9092"
					expChanged = true
				}
			}
			if expChanged {
				if encoded, err := json.Marshal(experimental, json.Deterministic(true)); err == nil {
					root["experimental"] = encoded
				}
			}
		}
	}
	if rawServices, ok := root["services"]; ok {
		var services []any
		if err := json.Unmarshal(rawServices, &services); err == nil && len(services) > 0 {
			changed := false
			for _, item := range services {
				svc, ok := item.(map[string]any)
				if !ok {
					continue
				}
				if svcType, _ := svc["type"].(string); svcType == "api" {
					if port, ok := svc["listen_port"].(float64); ok && int(port) == 9090 {
						svc["listen_port"] = 9091
						changed = true
					}
				}
			}
			if changed {
				if encoded, err := json.Marshal(services, json.Deterministic(true)); err == nil {
					root["services"] = encoded
				}
			}
		}
	}
	if rawRoute, ok := root["route"]; ok {
		var route map[string]any
		if err := json.Unmarshal(rawRoute, &route); err == nil && route != nil {
			if ruleSets, ok := route["rule_set"].([]any); ok {
				changed := false
				for _, item := range ruleSets {
					rs, ok := item.(map[string]any)
					if !ok {
						continue
					}
					for _, field := range []string{"path", "initial_path"} {
						if val, ok := rs[field].(string); ok && strings.HasPrefix(val, legacyV8SingBoxDirPrefix) {
							rs[field] = "./" + strings.TrimPrefix(val, legacyV8SingBoxDirPrefix)
							changed = true
						}
					}
				}
				if changed {
					if encoded, err := json.Marshal(route, json.Deterministic(true)); err == nil {
						root["route"] = encoded
					}
				}
			}
		}
	}
	encoded, err := json.Marshal(root, json.Deterministic(true), jsontext.WithIndent("  "))
	if err != nil {
		return nil, err
	}
	return append(encoded, '\n'), nil
}

func migrateLegacyV8RulesDir(legacyDir string, next paths.Layout) error {
	src := filepath.Join(legacyDir, "config", "singbox", "rules")
	info, err := os.Lstat(src)
	if errors.Is(err, os.ErrNotExist) {
		return nil
	}
	if err != nil {
		return fmt.Errorf("读取 V8 规则目录失败: %w", err)
	}
	if !info.IsDir() || info.Mode()&os.ModeSymlink != 0 {
		return errors.New("V8 规则目录无效")
	}
	return copyTree(src, paths.SingBoxRulesDir(next.SingBoxDir()))
}

func migrateLegacyV8Catalog(legacyDir string, next paths.Layout) error {
	src := filepath.Join(legacyDir, "data", "catalog")
	info, err := os.Lstat(src)
	if errors.Is(err, os.ErrNotExist) {
		return nil
	}
	if err != nil {
		return fmt.Errorf("读取 V8 节点与订阅目录失败: %w", err)
	}
	if !info.IsDir() || info.Mode()&os.ModeSymlink != 0 {
		return errors.New("V8 节点与订阅目录无效")
	}
	if err := os.RemoveAll(next.Catalog()); err != nil {
		return err
	}
	if err := copyCatalog(src, next.Catalog()); err != nil {
		return fmt.Errorf("迁移 V8 节点与订阅失败: %w", err)
	}
	return nil
}

func migrateLegacyV8CacheDB(legacyDir string, next paths.Layout) error {
	src := filepath.Join(legacyDir, "data", "singbox", "cache.db")
	info, err := os.Lstat(src)
	if errors.Is(err, os.ErrNotExist) {
		return nil
	}
	if err != nil {
		return fmt.Errorf("读取 V8 缓存数据库失败: %w", err)
	}
	if !info.Mode().IsRegular() {
		return nil
	}
	content, err := os.ReadFile(src)
	if err != nil {
		return fmt.Errorf("读取 V8 缓存数据库失败: %w", err)
	}
	return provider.WriteAtomic(filepath.Join(next.SingBoxData(), "cache.db"), content, 0600)
}

func migrateLegacyV8Logs(legacyDir string, next paths.Layout) error {
	src := filepath.Join(legacyDir, "logs")
	info, err := os.Lstat(src)
	if errors.Is(err, os.ErrNotExist) {
		return nil
	}
	if err != nil {
		return fmt.Errorf("读取 V8 日志目录失败: %w", err)
	}
	if !info.IsDir() || info.Mode()&os.ModeSymlink != 0 {
		return nil
	}
	return copyTree(src, next.Logs())
}
