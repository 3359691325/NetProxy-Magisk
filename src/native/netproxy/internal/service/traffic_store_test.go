package service

import (
	"os"
	"path/filepath"
	"testing"
	"time"
)

func TestTrafficStorePersistsAcrossRestartsAndUpdates(t *testing.T) {
	resetTrafficStoreCache()
	path := filepath.Join(t.TempDir(), "config", "telemetry", "traffic.json")

	// 第一段会话：启动时间 1000，累计上传 500 KiB、下载 2 MiB。
	up, down := RecordTraffic(path, 1000, 500*1024, 2*1024*1024, false)
	if up != 500*1024 || down != 2*1024*1024 {
		t.Fatalf("第一段会话初值不符: up=%d down=%d", up, down)
	}

	// 同一会话继续增长。
	up, down = RecordTraffic(path, 1000, 1200*1024, 5*1024*1024, true)
	if up != 1200*1024 || down != 5*1024*1024 {
		t.Fatalf("第一段会话增长后不符: up=%d down=%d", up, down)
	}

	// 模拟停服状态（不传实时数据，只读取持久化总量）。
	resetTrafficStoreCache()
	stoppedUp, stoppedDown := ReadPersistedTraffic(path)
	if stoppedUp != 1200*1024 || stoppedDown != 5*1024*1024 {
		t.Fatalf("停服读取累计流量不符: up=%d down=%d", stoppedUp, stoppedDown)
	}

	// 模拟模块更新 / 核心重启：新会话启动时间 2000，sing-box 计数器从 0 重新开始。
	up, down = RecordTraffic(path, 2000, 0, 0, false)
	if up != 1200*1024 || down != 5*1024*1024 {
		t.Fatalf("更新重启后累计流量归零: up=%d down=%d", up, down)
	}

	// 新会话产生流量，应在原有总量基础上继续累加。
	up, down = RecordTraffic(path, 2000, 300*1024, 1*1024*1024, true)
	if up != 1500*1024 || down != 6*1024*1024 {
		t.Fatalf("第二段会话累加不符: up=%d down=%d", up, down)
	}

	// 再次重启（第三段会话 3000），重新加载磁盘后仍应保留前两段总和。
	resetTrafficStoreCache()
	up, down = RecordTraffic(path, 3000, 100*1024, 512*1024, true)
	if up != 1600*1024 || down != 6*1024*1024+512*1024 {
		t.Fatalf("第三段会话累加不符: up=%d down=%d", up, down)
	}
}

func TestTrafficStoreDetectsExternalProcessFlush(t *testing.T) {
	resetTrafficStoreCache()
	path := filepath.Join(t.TempDir(), "config", "telemetry", "traffic.json")

	// 模拟长驻 worker 进程已记录 100/200。
	up, down := RecordTraffic(path, 1000, 100, 200, true)
	if up != 100 || down != 200 {
		t.Fatalf("初始记录不符: up=%d down=%d", up, down)
	}

	// 模拟另一个进程（如 customize.sh 调用 netproxyctl service stop）在停服前把最终流量 900/1800 写入磁盘。
	futureTime := time.Now().Add(2 * time.Second)
	if _, err := writeTrafficTotalsAtomic(path, TrafficTotals{
		Schema:                 trafficStoreSchema,
		SessionStartedAtMillis: 1000,
		SessionUpload:          900,
		SessionDownload:        1800,
		UpdatedAt:              futureTime.Unix(),
	}); err != nil {
		t.Fatalf("模拟外部进程写入失败: %v", err)
	}
	if err := os.Chtimes(path, futureTime, futureTime); err != nil {
		t.Fatalf("更新文件时间戳失败: %v", err)
	}

	// 长驻进程收到更新后的新会话（2000）流量 50/60，必须先加载外部写入的 900/1800 再叠加。
	up, down = RecordTraffic(path, 2000, 50, 60, true)
	if up != 950 || down != 1860 {
		t.Fatalf("未感知外部进程落盘结果: got up=%d down=%d, want up=950 down=1860", up, down)
	}
}
