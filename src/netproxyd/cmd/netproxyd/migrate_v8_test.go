package main

import (
	"os"
	"path/filepath"
	"strings"
	"testing"

	moduleconfig "github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/config"
	"github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/configschema"
	"github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/inbound"
	"github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/paths"
	"github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/platform"
)

func createLegacyV8Fixture(t *testing.T) string {
	t.Helper()
	legacy := filepath.Join(t.TempDir(), "legacy-v8")
	for _, dir := range []string{
		filepath.Join(legacy, "config", "singbox", "rules", "custom"),
		filepath.Join(legacy, "data", "catalog", "default"),
		filepath.Join(legacy, "data", "catalog", "sub-1"),
		filepath.Join(legacy, "data", "singbox"),
		filepath.Join(legacy, "logs"),
	} {
		if err := os.MkdirAll(dir, 0700); err != nil {
			t.Fatal(err)
		}
	}
	if err := os.WriteFile(filepath.Join(legacy, "config", "module.json"), []byte(`{
  "auto_start": true,
  "wifi": {
    "enabled": true,
    "mode": "whitelist",
    "blacklist": [],
    "whitelist": ["HomeWiFi"],
    "proxy_on_non_wifi": true
  }
}`), 0600); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(legacy, "config", "singbox", "inbound.json"), []byte(`{
  "backend": "ebpf",
  "root_policy": "include",
  "ipv6": true,
  "app": {
    "enabled": true,
    "mode": "blacklist",
    "proxy_apps": [],
    "bypass_apps": ["0:com.example.work", "com.example.bank"]
  },
  "ebpf": {
    "type": "ebpf",
    "tag": "netproxy-in",
    "network": ["tcp", "udp"],
    "udp_timeout": "5m",
    "tc_priority": 1,
    "local": {
      "enabled": true,
      "data_plane": "socket_assign",
      "dns_mode": "respect_policy",
      "ipv6": false,
      "bypass_private_address": true,
      "bypass_rule_set": ["geoip/cn"]
    },
    "shared": {
      "enabled": false,
      "data_plane": "socket_assign",
      "dns_mode": "hijack",
      "interface": ["wlan2"],
      "ipv6": false,
      "bypass_private_address": true,
      "bypass_rule_set": ["geoip/cn"]
    }
  },
  "tun": {
    "type": "tun",
    "tag": "netproxy-in",
    "interface_name": "netproxy",
    "address": ["172.19.0.1/30"],
    "auto_route": true,
    "auto_redirect": true,
    "include_interface": ["lo"],
    "dns_mode": "hijack"
  }
}`), 0600); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(legacy, "config", "singbox", "config.json"), []byte(`{
  "experimental": {
    "cache_file": {
      "enabled": true,
      "path": "/data/adb/modules/netproxy/data/singbox/cache.db"
    },
    "clash_api": {
      "external_controller": "127.0.0.1:9090"
    }
  },
  "services": [
    {
      "type": "api",
      "listen": "127.0.0.1",
      "listen_port": 9090,
      "secret": "NETPROXY"
    }
  ],
  "route": {
    "find_process": true,
    "rules": [
      {"domain": ["api.sun.weather.com"], "action": "route", "outbound": "Proxy"}
    ],
    "rule_set": [
      {"type": "local", "tag": "custom-rule", "path": "/data/adb/modules/netproxy/config/singbox/rules/custom/my.srs"}
    ]
  }
}`), 0600); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(legacy, "config", "singbox", "rules", "custom", "my.srs"), []byte("SRS-CUSTOM"), 0600); err != nil {
		t.Fatal(err)
	}
	for _, group := range []string{"default", "sub-1"} {
		if err := os.WriteFile(filepath.Join(legacy, "data", "catalog", group, "meta.json"), []byte(`{"id":"`+group+`"}`), 0600); err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(filepath.Join(legacy, "data", "catalog", group, "provider.json"), []byte(`{"outbounds":[{"tag":"node-`+group+`"}]}`), 0600); err != nil {
			t.Fatal(err)
		}
	}
	if err := os.WriteFile(filepath.Join(legacy, "data", "singbox", "cache.db"), []byte("CACHE-DB"), 0600); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(legacy, "logs", "service.log"), []byte("v8-log"), 0600); err != nil {
		t.Fatal(err)
	}
	return legacy
}

func TestMigrateLegacyV8Preserve(t *testing.T) {
	legacy := createLegacyV8Fixture(t)
	installRoot := t.TempDir()
	// Copy defaults from repo so initializeHome works across Linux/Windows CI
	repoDefaults, err := filepath.Abs(filepath.Join("..", "..", "..", "defaults"))
	if err != nil {
		t.Fatal(err)
	}
	if err := copyTree(repoDefaults, filepath.Join(installRoot, "defaults")); err != nil {
		t.Fatal(err)
	}
	layout := paths.New(filepath.Join(t.TempDir(), "nonexistent-v9-home"))
	layout.InstallRoot = installRoot
	layout.StateRoot = filepath.Join(t.TempDir(), "state")

	t.Setenv("NETPROXY_LEGACY_V8_DIR", legacy)
	if err := stageInstallHome(layout, platform.Android, installPreserve); err != nil {
		t.Fatalf("stageInstallHome preserve failed: %v", err)
	}
	pending := installStagePath(layout)
	if err := checkInstallHome(pending); err != nil {
		t.Fatalf("checkInstallHome failed: %v", err)
	}
	if err := configschema.Check(paths.New(pending)); err != nil {
		t.Fatalf("configschema.Check failed: %v", err)
	}

	hostCfg, err := moduleconfig.LoadModule(filepath.Join(pending, "config", "netproxy.json"))
	if err != nil {
		t.Fatalf("LoadModule failed: %v", err)
	}
	if !hostCfg.AutoStart || hostCfg.WiFi.Mode != "whitelist" || hostCfg.API.Listen != moduleconfig.DefaultAPIListen {
		t.Fatalf("unexpected migrated hostCfg: %+v", hostCfg)
	}

	inCfg, err := inbound.Load(filepath.Join(pending, "config", "singbox", "inbound.json"))
	if err != nil {
		t.Fatalf("inbound.Load failed: %v", err)
	}
	if inCfg.Backend != "ebpf" || !inCfg.App.Enabled || len(inCfg.App.BypassApps) != 2 || inCfg.App.BypassApps[0] != "0:com.example.work" || inCfg.App.BypassApps[1] != "0:com.example.bank" {
		t.Fatalf("unexpected migrated inbound: %+v", inCfg)
	}

	sbBytes, err := os.ReadFile(filepath.Join(pending, "config", "singbox", "config.json"))
	if err != nil {
		t.Fatal(err)
	}
	sbText := string(sbBytes)
	if !strings.Contains(sbText, v9RelativeSingBoxCacheDB) || strings.Contains(sbText, legacyV8ModuleRootPrefix) {
		t.Fatalf("sing-box config legacy path not rewritten: %s", sbText)
	}
	if !strings.Contains(sbText, "api.sun.weather.com") || !strings.Contains(sbText, "./rules/custom/my.srs") {
		t.Fatalf("sing-box custom rules not preserved: %s", sbText)
	}
	if !strings.Contains(sbText, `"listen_port": 9091`) || strings.Contains(sbText, `: 9090`) {
		t.Fatalf("sing-box api service port 9090 not migrated to 9091: %s", sbText)
	}
	if !strings.Contains(sbText, `"external_controller": "127.0.0.1:9092"`) {
		t.Fatalf("sing-box clash_api port 9090 not migrated to 9092: %s", sbText)
	}

	if _, err := os.Stat(filepath.Join(pending, "config", "singbox", "rules", "custom", "my.srs")); err != nil {
		t.Fatalf("custom rule file not copied: %v", err)
	}
	if _, err := os.Stat(filepath.Join(pending, "data", "catalog", "sub-1", "provider.json")); err != nil {
		t.Fatalf("subscription catalog not migrated: %v", err)
	}
	if _, err := os.Stat(filepath.Join(pending, "data", "singbox", "cache.db")); err != nil {
		t.Fatalf("cache.db not migrated: %v", err)
	}
	if _, err := os.Stat(filepath.Join(pending, "logs", "service.log")); err != nil {
		t.Fatalf("logs not migrated: %v", err)
	}
}

func TestMigrateLegacyV8RejectsExistingV9Home(t *testing.T) {
	legacy := createLegacyV8Fixture(t)
	layout := installFixture(t)
	t.Setenv("NETPROXY_LEGACY_V8_DIR", legacy)
	if err := stageInstallHome(layout, platform.Android, installPreserve); err == nil {
		t.Fatal("expected error when V9 home already exists")
	}
}
