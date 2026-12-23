package subscription

import (
	"context"
	"errors"
	"net/http"
	"net/http/httptest"
	"reflect"
	"testing"

	"github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/catalog"
	"github.com/NetProxy-Project/NetProxy/src/netproxyd/internal/fetch"
)

func TestFetchSubscriptionUsesFallbackNodeWhenPrimaryFails(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		_, _ = w.Write([]byte("ss://YWVzLTEyOC1nY206cGFzcw@1.2.3.4:443#OK"))
	}))
	defer server.Close()

	var attempted []string
	metadata := catalog.Metadata{
		ID:                      "sub-1",
		Type:                    "subscription",
		URL:                     server.URL,
		UpdateViaProxy:          "always",
		UpdateProxyNode:         "本地配置/primary",
		UpdateProxyFallbackNode: "本地配置/backup",
		Timeout:                 5,
	}
	options := UpdateOptions{
		GroupID:            "sub-1",
		UseConfiguredProxy: true,
		ProxyURL:           "http://127.0.0.1:7080",
		NodeProxyRunner: func(ctx context.Context, nodeRef string, fn func(proxyURL string) (fetch.Response, error)) (fetch.Response, error) {
			attempted = append(attempted, nodeRef)
			if nodeRef == "本地配置/primary" {
				return fetch.Response{}, errors.New("primary node unreachable")
			}
			// 备用节点通过不设代理直接访问本地 httptest server 模拟成功。
			return fn("")
		},
	}

	resp, usedProxy, err := fetchSubscription(t.Context(), metadata, options)
	if err != nil {
		t.Fatalf("expected fallback node to succeed, got err: %v", err)
	}
	if !usedProxy {
		t.Fatalf("expected usedProxy=true when fallback node succeeded")
	}
	if string(resp.Body) == "" {
		t.Fatalf("expected non-empty subscription body")
	}
	want := []string{"本地配置/primary", "本地配置/backup"}
	if !reflect.DeepEqual(attempted, want) {
		t.Fatalf("attempted nodes = %v, want %v", attempted, want)
	}
}

func TestFetchSubscriptionCandidatesDeduplicateAndTrim(t *testing.T) {
	got := subscriptionProxyCandidates(catalog.Metadata{
		UpdateProxyNode:         " 本地配置/a ",
		UpdateProxyFallbackNode: "本地配置/a",
	})
	want := []string{"本地配置/a"}
	if !reflect.DeepEqual(got, want) {
		t.Fatalf("candidates = %v, want %v", got, want)
	}
}
