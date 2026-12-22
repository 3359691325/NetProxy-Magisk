package service

import (
	"context"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"testing"
)

func TestReadConnections_StoppedReturnsNotRunning(t *testing.T) {
	dir := t.TempDir()
	stateFile := filepath.Join(dir, "state.json")
	if err := os.WriteFile(stateFile, []byte(`{"state":"stopped"}`), 0o600); err != nil {
		t.Fatal(err)
	}
	snapshot, err := ReadConnections(context.Background(), Options{StateFile: stateFile}, filepath.Join(dir, "config.json"), "")
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	if snapshot.Running {
		t.Fatalf("expected Running=false when service is stopped")
	}
	if len(snapshot.Connections) != 0 {
		t.Fatalf("expected empty connections, got %d", len(snapshot.Connections))
	}
}

func TestReadConnections_ParsesClashPayloadAndProcessPath(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/connections" {
			http.NotFound(w, r)
			return
		}
		if r.Header.Get("Authorization") != "Bearer test-secret" {
			w.WriteHeader(http.StatusUnauthorized)
			return
		}
		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(`{
			"downloadTotal": 98765,
			"uploadTotal": 12345,
			"connections": [
				{
					"id": "conn-1",
					"upload": 1000,
					"download": 5000,
					"start": "2026-12-09T04:14:21Z",
					"chains": ["yihao-y1rmcb88", "Proxy"],
					"rule": "rule_set=geosite/google",
					"rulePayload": "",
					"metadata": {
						"network": "tcp",
						"type": "ebpf/netproxy-in",
						"sourceIP": "127.0.0.1",
						"destinationIP": "142.250.190.78",
						"sourcePort": "52000",
						"destinationPort": "443",
						"host": "",
						"sniffHost": "www.google.com",
						"dnsMode": "normal",
						"processPath": "com.android.chrome (10234)"
					}
				},
				{
					"id": "conn-2",
					"upload": 100,
					"download": 200,
					"start": "2026-12-09T04:14:22Z",
					"chains": ["yihao-y1rmcb88", "Proxy"],
					"rule": "final",
					"metadata": {
						"network": "tcp",
						"destinationIP": "1.1.1.1",
						"destinationPort": "443",
						"processPath": ""
					}
				}
			]
		}`))
	}))
	defer server.Close()

	parsedURL, err := url.Parse(server.URL)
	if err != nil {
		t.Fatal(err)
	}
	dir := t.TempDir()
	stateFile := filepath.Join(dir, "state.json")
	if err := os.WriteFile(stateFile, []byte(`{"state":"ready"}`), 0o600); err != nil {
		t.Fatal(err)
	}
	runtimeConfig := filepath.Join(dir, "config.json")
	configJSON := `{"experimental":{"clash_api":{"external_controller":"` + parsedURL.Host + `","secret":"test-secret"}}}`
	if err := os.WriteFile(runtimeConfig, []byte(configJSON), 0o600); err != nil {
		t.Fatal(err)
	}

	coreLog := filepath.Join(dir, "sing-box.log")
	logContent := `+0800 2026-12-09 12:00:01 INFO [1001 2ms] router: found package name: com.tencent.mm
+0800 2026-12-09 12:00:01 INFO [1001 5ms] outbound/direct[direct]: outbound connection to szshort.weixin.qq.com:443
+0800 2026-12-09 12:00:02 INFO [1002 1ms] router: found package name: com.example.ads
+0800 2026-12-09 12:00:02 INFO [1002 2ms] outbound/block[block]: blocked connection to ads.example.com:443
`
	if err := os.WriteFile(coreLog, []byte(logContent), 0o600); err != nil {
		t.Fatal(err)
	}

	snapshot, err := ReadConnections(context.Background(), Options{StateFile: stateFile}, runtimeConfig, coreLog)
	if err != nil {
		t.Fatalf("ReadConnections failed: %v", err)
	}
	if !snapshot.Running {
		t.Fatalf("expected Running=true")
	}
	if len(snapshot.Connections) != 4 {
		t.Fatalf("expected 4 connections (2 live + 2 log), got %d", len(snapshot.Connections))
	}
	c1 := snapshot.Connections[0]
	if !c1.Active || c1.Metadata.Host != "www.google.com" || c1.Metadata.ProcessPath != "com.android.chrome" || c1.Metadata.UID != 10234 {
		t.Fatalf("unexpected c1: %+v", c1)
	}
	c2 := snapshot.Connections[1]
	if c2.Metadata.UID != -1 {
		t.Fatalf("expected unknown UID to be -1, got %d", c2.Metadata.UID)
	}
	// Recent log entries (newest first: block then direct)
	cBlock := snapshot.Connections[2]
	if cBlock.Active || len(cBlock.Chains) != 1 || cBlock.Chains[0] != "block" || cBlock.Metadata.ProcessPath != "com.example.ads" || cBlock.Metadata.Host != "ads.example.com" {
		t.Fatalf("unexpected block log item: %+v", cBlock)
	}
	cDirect := snapshot.Connections[3]
	if cDirect.Active || len(cDirect.Chains) != 1 || cDirect.Chains[0] != "direct" || cDirect.Metadata.ProcessPath != "com.tencent.mm" || cDirect.Metadata.Host != "szshort.weixin.qq.com" {
		t.Fatalf("unexpected direct log item: %+v", cDirect)
	}
}

func TestParseClashProcessPath(t *testing.T) {
	cases := []struct {
		raw      string
		wantPath string
		wantUID  int
	}{
		{"", "", -1},
		{"com.tencent.mm (10234)", "com.tencent.mm", 10234},
		{"com.tencent.mm (u0_a234)", "com.tencent.mm", 10234},
		{"/data/adb/modules/netproxy/bin/netproxyctl (root)", "/data/adb/modules/netproxy/bin/netproxyctl", 0},
		{"10512", "", 10512},
		{"com.android.chrome", "com.android.chrome", -1},
	}
	for _, tc := range cases {
		gotPath, gotUID := parseClashProcessPath(tc.raw)
		if gotPath != tc.wantPath || gotUID != tc.wantUID {
			t.Fatalf("parseClashProcessPath(%q) = (%q, %d), want (%q, %d)", tc.raw, gotPath, gotUID, tc.wantPath, tc.wantUID)
		}
	}
}
