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
	snapshot, err := ReadConnections(context.Background(), Options{StateFile: stateFile}, filepath.Join(dir, "config.json"))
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

func TestReadConnections_ParsesClashPayload(t *testing.T) {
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
						"type": "TProxy/tproxy-in",
						"sourceIP": "127.0.0.1",
						"destinationIP": "142.250.190.78",
						"sourcePort": "52000",
						"destinationPort": "443",
						"host": "www.google.com",
						"dnsMode": "normal",
						"uid": 10234,
						"process": "com.android.chrome",
						"processPath": "com.android.chrome"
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

	snapshot, err := ReadConnections(context.Background(), Options{StateFile: stateFile}, runtimeConfig)
	if err != nil {
		t.Fatalf("ReadConnections failed: %v", err)
	}
	if !snapshot.Running {
		t.Fatalf("expected Running=true")
	}
	if snapshot.DownloadTotal != 98765 || snapshot.UploadTotal != 12345 {
		t.Fatalf("unexpected totals: %+v", snapshot)
	}
	if len(snapshot.Connections) != 1 {
		t.Fatalf("expected 1 connection, got %d", len(snapshot.Connections))
	}
	conn := snapshot.Connections[0]
	if conn.ID != "conn-1" || conn.Metadata.Host != "www.google.com" || conn.Metadata.UID != 10234 {
		t.Fatalf("unexpected connection item: %+v", conn)
	}
	if len(conn.Chains) != 2 || conn.Chains[0] != "yihao-y1rmcb88" || conn.Chains[1] != "Proxy" {
		t.Fatalf("unexpected chains: %+v", conn.Chains)
	}
}
