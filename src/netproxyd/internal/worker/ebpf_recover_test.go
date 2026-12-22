package worker

import (
	"context"
	"io"
	"log"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"
)

func TestNetworkWatcherTriggersEBPFRecoverOnIndexChangeAndOutage(t *testing.T) {
	type readOutcome struct {
		state NetworkState
		err   error
	}
	sequence := []readOutcome{
		// 初始启动：仅记录初始网卡状态，不触发 eBPF 恢复
		{state: NetworkState{NetworkType: "not_wifi", ActiveInterface: "rmnet_data0", ActiveInterfaceIndex: 30}},
		// 同名网卡索引重建（例如夜间 5G 重连 rmnet_data0 index 30 -> 49）
		{state: NetworkState{NetworkType: "not_wifi", ActiveInterface: "rmnet_data0", ActiveInterfaceIndex: 49}},
		// 默认路由中断
		{err: networkUnavailable("默认路由表中没有可用网络接口")},
		// 中断后恢复
		{state: NetworkState{NetworkType: "not_wifi", ActiveInterface: "rmnet_data0", ActiveInterfaceIndex: 49}},
		// 网卡切换（5G -> Wi-Fi）
		{state: NetworkState{NetworkType: "wifi", SSID: "Home", ActiveInterface: "wlan0", ActiveInterfaceIndex: 22}},
	}

	var index atomic.Int32
	trigger := make(chan struct{}, 8)
	recovered := make(chan string, 8)
	var clockMu sync.Mutex
	currentTime := time.Date(2026, 12, 9, 4, 14, 0, 0, time.UTC)

	ctx, cancel := context.WithCancel(t.Context())
	defer cancel()

	done := make(chan struct{})
	go func() {
		defer close(done)
		runNetworkWatcher(ctx, Options{
			NetworkWatchEnabled:     true,
			NetworkDebounceInterval: 5 * time.Millisecond,
			EBPFRecoverCooldown:     10 * time.Second,
			Now: func() time.Time {
				clockMu.Lock()
				defer clockMu.Unlock()
				return currentTime
			},
			NetworkEventSource: func(ctx context.Context, notify func()) error {
				for {
					select {
					case <-ctx.Done():
						return nil
					case <-trigger:
						notify()
					}
				}
			},
			NetworkStateReader: func(context.Context) (NetworkState, error) {
				i := int(index.Add(1)) - 1
				if i >= len(sequence) {
					i = len(sequence) - 1
				}
				return sequence[i].state, sequence[i].err
			},
			EBPFRecover: func(_ context.Context, reason string) error {
				recovered <- reason
				return nil
			},
		}, log.New(io.Discard, "", 0))
	}()

	advanceClock := func(d time.Duration) {
		clockMu.Lock()
		currentTime = currentTime.Add(d)
		clockMu.Unlock()
	}

	waitReads := func(target int32) {
		t.Helper()
		deadline := time.After(2 * time.Second)
		for index.Load() < target {
			select {
			case <-deadline:
				t.Fatalf("等待网络读取次数达到 %d 超时，当前=%d", target, index.Load())
			case <-time.After(5 * time.Millisecond):
			}
		}
	}

	// 1. 首次读取不应触发恢复
	waitReads(1)
	select {
	case reason := <-recovered:
		t.Fatalf("首次启动不应触发 eBPF 恢复，却收到: %s", reason)
	case <-time.After(30 * time.Millisecond):
	}

	// 2. 索引变更 rmnet_data0 30 -> 49 应触发恢复
	advanceClock(30 * time.Second)
	trigger <- struct{}{}
	select {
	case reason := <-recovered:
		if !strings.Contains(reason, "index 30 -> 49") {
			t.Fatalf("期望包含索引变更原因，实际=%q", reason)
		}
	case <-time.After(2 * time.Second):
		t.Fatal("等待索引变更触发 eBPF 恢复超时")
	}

	// 3. 默认路由中断
	advanceClock(30 * time.Second)
	trigger <- struct{}{}
	waitReads(3)

	// 4. 中断后恢复应触发 eBPF 恢复
	advanceClock(30 * time.Second)
	trigger <- struct{}{}
	select {
	case reason := <-recovered:
		if !strings.Contains(reason, "默认路由中断后恢复") {
			t.Fatalf("期望包含断网恢复原因，实际=%q", reason)
		}
	case <-time.After(2 * time.Second):
		t.Fatal("等待断网恢复触发 eBPF 恢复超时")
	}

	// 5. 冷却期内网卡切换应被抑制
	advanceClock(2 * time.Second)
	trigger <- struct{}{}
	waitReads(5)
	select {
	case reason := <-recovered:
		t.Fatalf("冷却期内不应重复触发 eBPF 恢复，却收到: %s", reason)
	case <-time.After(40 * time.Millisecond):
	}

	cancel()
	<-done
}
