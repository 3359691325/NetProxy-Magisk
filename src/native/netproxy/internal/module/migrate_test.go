package module

import (
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"testing"

	moduleconfig "github.com/Fanju6/NetProxy-Magisk/src/native/netproxy/internal/config"
	"github.com/Fanju6/NetProxy-Magisk/src/native/netproxy/internal/apiconfig"
	"github.com/Fanju6/NetProxy-Magisk/src/native/netproxy/internal/inbound"
	"github.com/Fanju6/NetProxy-Magisk/src/native/netproxy/internal/paths"
)

func setupMigrateFixture(t *testing.T) (moduleDir, defaultsDir string) {
	t.Helper()
	root := t.TempDir()
	moduleDir = filepath.Join(root, "module")
	defaultsDir = filepath.Join(root, "defaults")

	repoConfig := filepath.Join("..", "..", "..", "..", "module", "config")
	for _, rel := range []string{
		"module.json",
		"singbox/inbound.json",
		"singbox/config.json",

	} {
		data, err := os.ReadFile(filepath.Join(repoConfig, rel))
		if err != nil {
			t.Fatalf("read fixture %s: %v", rel, err)
		}
		for _, base := range []string{defaultsDir, filepath.Join(moduleDir, "config")} {
			dst := filepath.Join(base, rel)
			if err := os.MkdirAll(filepath.Dir(dst), 0o700); err != nil {
				t.Fatal(err)
			}
			if err := os.WriteFile(dst, data, 0o600); err != nil {
				t.Fatal(err)
			}
		}
	}

	// 提供最小默认 Catalog，保证 Prepare 能正常生成运行时配置。
	catalogDir := filepath.Join(moduleDir, "data", "catalog", "default")
	if err := os.MkdirAll(catalogDir, 0o700); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(catalogDir, "meta.json"), []byte(`{"id":"default","name":"默认","type":"local"}`+"\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(catalogDir, "provider.json"), []byte(`{"outbounds":[]}`+"\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(moduleDir, "module.prop"), []byte("id=netproxy\nversion=v8.7.5\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	return moduleDir, defaultsDir
}

func TestMigrateConfigPreservesCompatibleSettingsWithoutNotice(t *testing.T) {
	// 模拟后台热更新时 Magisk 的 /dev/tmp 已被清理的场景，确认不会误判配置不兼容。
	t.Setenv("TMPDIR", filepath.Join(t.TempDir(), "deleted-dev-tmp"))
	moduleDir, defaultsDir := setupMigrateFixture(t)
	layout := paths.New(moduleDir)

	customModule := `{
  "auto_start": true,
  "wifi": {
    "enabled": true,
    "mode": "whitelist",
    "blacklist": [],
    "whitelist": ["HomeWiFi"],
    "proxy_on_non_wifi": false
  }
}`
	if err := os.WriteFile(layout.ModuleConfig(), []byte(customModule), 0o600); err != nil {
		t.Fatal(err)
	}

	notice, err := MigrateConfig(t.Context(), MigrateConfigOptions{
		ModuleDir:     moduleDir,
		DefaultsDir:   defaultsDir,
		SkipCoreCheck: true,
	})
	if err != nil {
		t.Fatalf("MigrateConfig failed: %v", err)
	}
	if len(notice.Changes) != 0 {
		t.Fatalf("expected 0 changes, got %+v", notice.Changes)
	}
	pending, err := ReadConfigMigrationNotice(NewOptions(moduleDir))
	if err != nil {
		t.Fatalf("ReadConfigMigrationNotice failed: %v", err)
	}
	if pending != nil {
		t.Fatalf("expected no pending notice, got %+v", pending)
	}
	loaded, err := moduleconfig.LoadModule(layout.ModuleConfig())
	if err != nil {
		t.Fatal(err)
	}
	if !loaded.AutoStart || !loaded.WiFi.Enabled || loaded.WiFi.Mode != "whitelist" || len(loaded.WiFi.Whitelist) != 1 || loaded.WiFi.Whitelist[0] != "HomeWiFi" {
		t.Fatalf("user module config was not preserved: %+v", loaded)
	}
}

func TestMigrateConfigBackfillsMissingAndRemovesDeprecatedFields(t *testing.T) {
	moduleDir, defaultsDir := setupMigrateFixture(t)
	layout := paths.New(moduleDir)

	// 1. module.json 缺少 wifi.proxy_on_non_wifi，并包含废弃字段 legacy_flag。
	oldModule := `{
  "auto_start": true,
  "legacy_flag": 123,
  "wifi": {
    "enabled": true,
    "mode": "blacklist",
    "blacklist": ["CorpWiFi"],
    "whitelist": []
  }
}`
	if err := os.WriteFile(layout.ModuleConfig(), []byte(oldModule), 0o600); err != nil {
		t.Fatal(err)
	}

	// 2. inbound.json 缺少 ipv6 和 ebpf.local.data_plane，同时包含已移除的 auto_redirect_tproxy_mark 和旧版 tun.stack。
	oldInbound := `{
  "backend": "ebpf",
  "root_policy": "exclude",
  "app": {
    "enabled": true,
    "mode": "blacklist",
    "proxy_apps": [],
    "bypass_apps": ["0:com.example.bank"]
  },
  "ebpf": {
    "type": "ebpf",
    "tag": "netproxy-in",
    "local": {
      "enabled": true,
      "auto_redirect_tproxy_mark": 1234
    },
    "shared": {
      "enabled": false
    }
  },
  "tun": {
    "type": "tun",
    "tag": "netproxy-in",
    "interface_name": "custom0",
    "address": ["172.19.0.1/30"],
    "auto_route": true,
    "auto_redirect": true,
    "dns_mode": "hijack",
    "stack": "system"
  }
}`
	if err := os.WriteFile(layout.InboundConfig(), []byte(oldInbound), 0o600); err != nil {
		t.Fatal(err)
	}

	// 3. 模拟旧版 config/inbound/inbound.json 路径迁移至 config/singbox/inbound.json。
	legacyInbound := filepath.Join(layout.Config(), "inbound", "inbound.json")
	if err := os.MkdirAll(filepath.Dir(legacyInbound), 0o700); err != nil {
		t.Fatal(err)
	}
	if err := os.Rename(layout.InboundConfig(), legacyInbound); err != nil {
		t.Fatal(err)
	}

	fromProp := filepath.Join(t.TempDir(), "old-module.prop")
	if err := os.WriteFile(fromProp, []byte("id=netproxy\nversion=v8.7.4\n"), 0o600); err != nil {
		t.Fatal(err)
	}

	notice, err := MigrateConfig(t.Context(), MigrateConfigOptions{
		ModuleDir:     moduleDir,
		DefaultsDir:   defaultsDir,
		FromProp:      fromProp,
		ToProp:        layout.ModuleProp(),
		SkipCoreCheck: true,
	})
	if err != nil {
		t.Fatalf("MigrateConfig failed: %v", err)
	}
	if notice.FromVersion != "v8.7.4" || notice.ToVersion != "v8.7.5" {
		t.Fatalf("unexpected versions: %+v", notice)
	}
	if len(notice.Changes) == 0 {
		t.Fatal("expected migration changes to be recorded")
	}

	// 校验 module.json 保留用户设置且可通过严格校验。
	modCfg, err := moduleconfig.LoadModule(layout.ModuleConfig())
	if err != nil {
		t.Fatalf("migrated module.json invalid: %v", err)
	}
	if !modCfg.AutoStart || !modCfg.WiFi.ProxyOnNonWiFi || len(modCfg.WiFi.Blacklist) != 1 || modCfg.WiFi.Blacklist[0] != "CorpWiFi" {
		t.Fatalf("unexpected migrated module config: %+v", modCfg)
	}

	// 校验 inbound.json 保留用户设置（backend/root_policy/bypass_apps/interface_name）且通过全分区校验。
	inbBytes, err := os.ReadFile(layout.InboundConfig())
	if err != nil {
		t.Fatal(err)
	}
	if err := inbound.Validate(inbBytes, ""); err != nil {
		t.Fatalf("migrated inbound.json failed validation: %v\n%s", err, string(inbBytes))
	}
	inbCfg, err := inbound.Parse(inbBytes)
	if err != nil {
		t.Fatal(err)
	}
	if inbCfg.Backend != "ebpf" || inbCfg.RootPolicy != "exclude" || len(inbCfg.App.BypassApps) != 1 || inbCfg.App.BypassApps[0] != "0:com.example.bank" {
		t.Fatalf("user inbound settings lost: %+v", inbCfg)
	}
	if !strings.Contains(string(inbBytes), `"custom0"`) {
		t.Fatalf("user tun.interface_name lost: %s", string(inbBytes))
	}

	// 校验通知文件持久化与清除。
	pending, err := ReadConfigMigrationNotice(NewOptions(moduleDir))
	if err != nil || pending == nil {
		t.Fatalf("expected persisted notice, got pending=%v err=%v", pending, err)
	}
	assertHasChange := func(file, field, action string) {
		t.Helper()
		for _, c := range pending.Changes {
			if c.File == file && c.Field == field && c.Action == action {
				return
			}
		}
		t.Fatalf("missing expected change file=%s field=%s action=%s in %+v", file, field, action, pending.Changes)
	}
	assertHasChange("config/module.json", "legacy_flag", "removed")
	assertHasChange("config/module.json", "wifi.proxy_on_non_wifi", "added")
	assertHasChange("config/singbox/inbound.json", "ipv6", "added")
	assertHasChange("config/singbox/inbound.json", "tun.stack", "removed")
	assertHasChange("config/singbox/inbound.json", "ebpf.local.auto_redirect_tproxy_mark", "removed")

	if err := DismissConfigMigrationNotice(NewOptions(moduleDir)); err != nil {
		t.Fatalf("DismissConfigMigrationNotice failed: %v", err)
	}
	after, err := ReadConfigMigrationNotice(NewOptions(moduleDir))
	if err != nil || after != nil {
		t.Fatalf("expected nil after dismiss, got after=%v err=%v", after, err)
	}
}

func TestMigrateConfigSingBoxSectionRepair(t *testing.T) {
	moduleDir, defaultsDir := setupMigrateFixture(t)
	layout := paths.New(moduleDir)

	// 构造一个模拟 sing-box：若配置文件包含 "deprecated_exp_field" 则检查失败，否则通过。
	binDir := filepath.Join(moduleDir, "bin")
	if err := os.MkdirAll(binDir, 0o755); err != nil {
		t.Fatal(err)
	}
	fakeSingBox := `#!/bin/sh
for arg in "$@"; do last="$arg"; done
if grep -q "deprecated_exp_field" "$last"; then
  echo "unknown field \"deprecated_exp_field\"" >&2
  exit 1
fi
exit 0
`
	if err := os.WriteFile(layout.SingBox(), []byte(fakeSingBox), 0o755); err != nil {
		t.Fatal(err)
	}

	origBytes, err := os.ReadFile(paths.SingBoxConfig(layout.SingBoxDir()))
	if err != nil {
		t.Fatal(err)
	}
	// 在 experimental 中注入废弃字段，同时在 log 中保留用户自定义 level: "debug"。
	modified := strings.Replace(string(origBytes), `"level": "warn"`, `"level": "debug"`, 1)
	modified = strings.Replace(modified, `"external_controller": "127.0.0.1:9092"`, `"external_controller": "127.0.0.1:9092", "deprecated_exp_field": true`, 1)
	if err := os.WriteFile(paths.SingBoxConfig(layout.SingBoxDir()), []byte(modified), 0o600); err != nil {
		t.Fatal(err)
	}

	notice, err := MigrateConfig(t.Context(), MigrateConfigOptions{
		ModuleDir:   moduleDir,
		DefaultsDir: defaultsDir,
	})
	if err != nil {
		t.Fatalf("MigrateConfig failed: %v", err)
	}
	if len(notice.Changes) != 1 || notice.Changes[0].File != "config/singbox/config.json" || notice.Changes[0].Field != "experimental" || notice.Changes[0].Action != "reset" {
		t.Fatalf("expected single experimental section reset, got %+v", notice.Changes)
	}
	afterBytes, err := os.ReadFile(paths.SingBoxConfig(layout.SingBoxDir()))
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(afterBytes), `"debug"`) {
		t.Fatalf("expected user custom log.level=debug to be preserved, got:\n%s", string(afterBytes))
	}
}

func TestMigrateConfigMergesUpdatedDefaultsWithUserCustomRules(t *testing.T) {
	moduleDir, defaultsDir := setupMigrateFixture(t)
	layout := paths.New(moduleDir)

	// 模拟升级前手机上的旧版 config.json：
	// - 使用旧版内置 dns.rules（前置 evaluate dns-proxy）
	// - 用户额外自定义了一条 DNS 规则、一个 DNS 服务器、一条路由规则和一个自定义 rule_set
	singBoxPath := paths.SingBoxConfig(layout.SingBoxDir())
	defaultBytes, err := os.ReadFile(filepath.Join(defaultsDir, "singbox", "config.json"))
	if err != nil {
		t.Fatal(err)
	}
	userMap, err := parseJSONObjectMap(defaultBytes)
	if err != nil {
		t.Fatal(err)
	}
	dnsObj := userMap["dns"].(map[string]any)
	dnsObj["servers"] = append(dnsObj["servers"].([]any), map[string]any{
		"tag":    "my-custom-dns",
		"type":   "udp",
		"server": "119.29.29.29",
	})
	dnsObj["rules"] = []any{
		map[string]any{"clash_mode": "Proxy", "action": "route", "server": "dns-proxy"},
		map[string]any{"clash_mode": "Direct", "action": "route", "server": "dns-direct"},
		map[string]any{"action": "evaluate", "server": "dns-proxy"},
		map[string]any{"domain_suffix": []any{"my-custom.example"}, "action": "route", "server": "my-custom-dns"},
		map[string]any{"match_response": true, "rule_set": []any{"direct", "geosite/apple-cn"}, "action": "route", "server": "dns-direct"},
		map[string]any{"rule_set": []any{"geosite/cn"}, "action": "route", "server": "dns-direct"},
	}

	routeObj := userMap["route"].(map[string]any)
	routeObj["rule_set"] = append(routeObj["rule_set"].([]any), map[string]any{
		"type":   "local",
		"tag":    "my-custom-set",
		"format": "source",
		"path":   "./rules/local/custom.json",
	})
	userRouteRules := routeObj["rules"].([]any)
	customRouteRule := map[string]any{
		"package_name": []any{"com.google.android.gms"},
		"action":       "route",
		"outbound":     "Proxy",
	}
	routeObj["rules"] = insertRulesAt(userRouteRules, 7, []any{customRouteRule})

	userBytes, err := marshalPrettyJSON(userMap)
	if err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(singBoxPath, userBytes, 0o600); err != nil {
		t.Fatal(err)
	}

	// 第一次升级：新默认 dns.rules 应覆盖旧版 evaluate(dns-proxy)，同时保留所有用户自定义项。
	notice, err := MigrateConfig(t.Context(), MigrateConfigOptions{
		ModuleDir:     moduleDir,
		DefaultsDir:   defaultsDir,
		SkipCoreCheck: true,
	})
	if err != nil {
		t.Fatalf("MigrateConfig failed: %v", err)
	}
	if len(notice.Changes) == 0 {
		t.Fatal("expected dns update change in notice")
	}

	mergedBytes, err := os.ReadFile(singBoxPath)
	if err != nil {
		t.Fatal(err)
	}
	mergedText := string(mergedBytes)
	if strings.Contains(mergedText, `"action": "evaluate",\n        "server": "dns-proxy"`) || strings.Contains(mergedText, `"server": "dns-proxy",\n        "action": "evaluate"`) {
		t.Fatalf("legacy evaluate(dns-proxy) should have been replaced:\n%s", mergedText)
	}
	for _, want := range []string{
		`"geosite/bilibili"`,
		`"server": "dns-direct"`,
		`"my-custom.example"`,
		`"my-custom-dns"`,
		`"com.google.android.gms"`,
		`"my-custom-set"`,
	} {
		if !strings.Contains(mergedText, want) {
			t.Fatalf("merged config missing %s:\n%s", want, mergedText)
		}
	}

	// 验证快照已落盘，且紧接着再次运行无变更升级不会重复弹窗。
	if _, err := os.Stat(layout.SingBoxDefaultsSnapshot()); err != nil {
		t.Fatalf("expected defaults snapshot to be saved: %v", err)
	}
	secondNotice, err := MigrateConfig(t.Context(), MigrateConfigOptions{
		ModuleDir:     moduleDir,
		DefaultsDir:   defaultsDir,
		SkipCoreCheck: true,
	})
	if err != nil {
		t.Fatalf("second MigrateConfig failed: %v", err)
	}
	if len(secondNotice.Changes) != 0 {
		t.Fatalf("expected 0 changes on unchanged defaults re-run, got %+v", secondNotice.Changes)
	}

	// 模拟下一次模块更新：新版本在默认 route.rules 中新增内置规则、在默认 local/direct.json 中新增规则；
	// 同时用户在 local/direct.json 里也有自己写的规则 -> 两者应合并共存。
	userLocalDirect := filepath.Join(filepath.Join(layout.SingBoxDir(), "rules", "local"), "direct.json")
	if err := os.MkdirAll(filepath.Dir(userLocalDirect), 0o700); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(userLocalDirect, []byte(`{"version":1,"rules":[{"domain_suffix":["user-home.lan"]}]}`+"\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	defLocalDirect := filepath.Join(defaultsDir, "singbox", "rules", "local", "direct.json")
	if err := os.MkdirAll(filepath.Dir(defLocalDirect), 0o700); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(defLocalDirect, []byte(`{"version":1,"rules":[{"domain_suffix":["module-added.cn"]}]}`+"\n"), 0o600); err != nil {
		t.Fatal(err)
	}

	nextDefMap, err := parseJSONObjectMap(defaultBytes)
	if err != nil {
		t.Fatal(err)
	}
	nextDefRoute := nextDefMap["route"].(map[string]any)
	nextDefRoute["rules"] = insertRulesAt(nextDefRoute["rules"].([]any), 8, []any{
		map[string]any{"rule_set": "geosite/openai", "action": "route", "outbound": "Proxy"},
	})
	nextDefBytes, err := marshalPrettyJSON(nextDefMap)
	if err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(defaultsDir, "singbox", "config.json"), nextDefBytes, 0o600); err != nil {
		t.Fatal(err)
	}

	thirdNotice, err := MigrateConfig(t.Context(), MigrateConfigOptions{
		ModuleDir:     moduleDir,
		DefaultsDir:   defaultsDir,
		SkipCoreCheck: true,
	})
	if err != nil {
		t.Fatalf("third MigrateConfig failed: %v", err)
	}
	if len(thirdNotice.Changes) < 2 {
		t.Fatalf("expected both route and local direct.json changes, got %+v", thirdNotice.Changes)
	}

	finalSingBox, err := os.ReadFile(singBoxPath)
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{`"geosite/openai"`, `"com.google.android.gms"`, `"my-custom-set"`} {
		if !strings.Contains(string(finalSingBox), want) {
			t.Fatalf("3-way merged sing-box config missing %s:\n%s", want, string(finalSingBox))
		}
	}
	finalLocalDirect, err := os.ReadFile(userLocalDirect)
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{`"user-home.lan"`, `"module-added.cn"`} {
		if !strings.Contains(string(finalLocalDirect), want) {
			t.Fatalf("merged local direct.json missing %s:\n%s", want, string(finalLocalDirect))
		}
	}
}

func TestMigrateConfigUpgradesLegacyTLSAPIConfig(t *testing.T) {
	moduleDir, defaultsDir := setupMigrateFixture(t)
	layout := paths.New(moduleDir)

	legacySecret := "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
	legacyAPI := fmt.Sprintf(`{"listen":"127.0.0.1:9091","secret":%q,"certificate":"-----BEGIN CERTIFICATE-----\nOLD\n-----END CERTIFICATE-----","private_key":"-----BEGIN PRIVATE KEY-----\nOLD\n-----END PRIVATE KEY-----"}`, legacySecret)
	if err := os.WriteFile(layout.APIConfig(), []byte(legacyAPI), 0o600); err != nil {
		t.Fatal(err)
	}
	if _, err := apiconfig.Load(layout.APIConfig()); err == nil {
		t.Fatalf("expected legacy api.json to fail apiconfig.Load before migration")
	}

	notice, err := MigrateConfig(t.Context(), MigrateConfigOptions{
		ModuleDir:     moduleDir,
		DefaultsDir:   defaultsDir,
		SkipCoreCheck: true,
	})
	if err != nil {
		t.Fatalf("MigrateConfig failed: %v", err)
	}
	loaded, err := apiconfig.Load(layout.APIConfig())
	if err != nil {
		t.Fatalf("migrated api.json failed apiconfig.Load: %v", err)
	}
	if loaded.Listen != "127.0.0.1:9091" || loaded.Secret != legacySecret {
		t.Fatalf("unexpected migrated api config: %+v", loaded)
	}
	found := false
	for _, c := range notice.Changes {
		if c.File == "config/api.json" && c.Action == "updated" {
			found = true
			break
		}
	}
	if !found {
		t.Fatalf("expected config/api.json migration change, got %+v", notice.Changes)
	}
}
