package service

import (
	"context"
	json "encoding/json/v2"
	"os"
	"path/filepath"
	"sync"
	"time"

	"github.com/Fanju6/NetProxy-Magisk/src/native/netproxy/internal/serviceapi"
)

const (
	trafficStoreSchema      = 1
	trafficFlushMinInterval = 15 * time.Second
	trafficFlushMinDelta    = 1 << 20 // 1 MiB
)

// TrafficTotals 持久化跨重启与跨模块更新的累计流量计数。
type TrafficTotals struct {
	Schema                 int   `json:"schema"`
	BaseUpload             int64 `json:"base_upload"`
	BaseDownload           int64 `json:"base_download"`
	SessionStartedAtMillis int64 `json:"session_started_at_millis,omitempty"`
	SessionUpload          int64 `json:"session_upload,omitempty"`
	SessionDownload        int64 `json:"session_download,omitempty"`
	UpdatedAt              int64 `json:"updated_at,omitempty"`
}

func (t TrafficTotals) totals() (int64, int64) {
	up := max(t.BaseUpload, 0) + max(t.SessionUpload, 0)
	down := max(t.BaseDownload, 0) + max(t.SessionDownload, 0)
	return up, down
}

type trafficCacheEntry struct {
	data             TrafficTotals
	lastModTime      time.Time
	lastSize         int64
	lastDiskWrite    time.Time
	lastWrittenUp    int64
	lastWrittenDown  int64
	hasDiskMeta      bool
}

var (
	trafficStoreMu    sync.Mutex
	trafficStoreCache = map[string]*trafficCacheEntry{}
)

// ReadPersistedTraffic 读取已持久化的累计上传与下载字节数；文件不存在或无效时返回 0, 0。
func ReadPersistedTraffic(path string) (int64, int64) {
	if path == "" {
		return 0, 0
	}
	clean := filepath.Clean(path)
	trafficStoreMu.Lock()
	defer trafficStoreMu.Unlock()

	entry := loadTrafficEntryLocked(clean)
	return entry.data.totals()
}

// RecordTraffic 将当前 sing-box 会话的累计流量合并到持久化总量中，并返回全局累计上传/下载字节数。
// 当会话切换（例如重启、重载或模块更新）时会自动把上一会话流量并入基线并立即落盘；
// 同一会话内按时间/增量节流落盘，除非 forceFlush 为 true。
func RecordTraffic(path string, sessionStartedAtMs, rawUpload, rawDownload int64, forceFlush bool) (int64, int64) {
	rawUpload = max(rawUpload, 0)
	rawDownload = max(rawDownload, 0)
	if path == "" {
		return rawUpload, rawDownload
	}
	clean := filepath.Clean(path)
	trafficStoreMu.Lock()
	defer trafficStoreMu.Unlock()

	entry := loadTrafficEntryLocked(clean)
	state := entry.data
	sessionChanged := false

	switch {
	case sessionStartedAtMs > 0 && state.SessionStartedAtMillis == sessionStartedAtMs:
		// 同一 sing-box 实例：正常情况下计数器单调递增；若出现回退则将旧值并入基线。
		if rawUpload >= state.SessionUpload && rawDownload >= state.SessionDownload {
			state.SessionUpload = rawUpload
			state.SessionDownload = rawDownload
		} else if rawUpload < state.SessionUpload || rawDownload < state.SessionDownload {
			// 避免并发读取旧帧造成重复叠加：仅当两者同时明显归零/远小于当前值时视为内部重置，否则取较大值。
			if rawUpload*2 < state.SessionUpload && rawDownload*2 < state.SessionDownload {
				state.BaseUpload += state.SessionUpload
				state.BaseDownload += state.SessionDownload
				state.SessionUpload = rawUpload
				state.SessionDownload = rawDownload
				sessionChanged = true
			} else {
				state.SessionUpload = max(state.SessionUpload, rawUpload)
				state.SessionDownload = max(state.SessionDownload, rawDownload)
			}
		}
	case sessionStartedAtMs > 0:
		// 新 sing-box 实例（重启 / 重载 / 模块更新）：先将上一会话并入基线。
		if state.SessionUpload > 0 || state.SessionDownload > 0 {
			state.BaseUpload += state.SessionUpload
			state.BaseDownload += state.SessionDownload
		}
		state.SessionStartedAtMillis = sessionStartedAtMs
		state.SessionUpload = rawUpload
		state.SessionDownload = rawDownload
		sessionChanged = true
	default:
		// 无会话标识时的兜底逻辑。
		if state.SessionStartedAtMillis == 0 {
			if rawUpload >= state.SessionUpload && rawDownload >= state.SessionDownload {
				state.SessionUpload = rawUpload
				state.SessionDownload = rawDownload
			} else {
				state.BaseUpload += state.SessionUpload
				state.BaseDownload += state.SessionDownload
				state.SessionUpload = rawUpload
				state.SessionDownload = rawDownload
				sessionChanged = true
			}
		} else {
			if state.SessionUpload > 0 || state.SessionDownload > 0 {
				state.BaseUpload += state.SessionUpload
				state.BaseDownload += state.SessionDownload
			}
			state.SessionStartedAtMillis = 0
			state.SessionUpload = rawUpload
			state.SessionDownload = rawDownload
			sessionChanged = true
		}
	}

	state.Schema = trafficStoreSchema
	totalUp, totalDown := state.totals()
	now := time.Now()
	state.UpdatedAt = now.Unix()
	entry.data = state

	deltaUp := totalUp - entry.lastWrittenUp
	deltaDown := totalDown - entry.lastWrittenDown
	shouldFlush := forceFlush || sessionChanged || !entry.hasDiskMeta ||
		(deltaUp+deltaDown >= trafficFlushMinDelta) ||
		((deltaUp > 0 || deltaDown > 0) && now.Sub(entry.lastDiskWrite) >= trafficFlushMinInterval)

	if shouldFlush {
		if info, err := writeTrafficTotalsAtomic(clean, state); err == nil {
			entry.lastDiskWrite = now
			entry.lastWrittenUp = totalUp
			entry.lastWrittenDown = totalDown
			if info != nil {
				entry.lastModTime = info.ModTime()
				entry.lastSize = info.Size()
				entry.hasDiskMeta = true
			}
		}
	}

	return totalUp, totalDown
}

// SnapshotTraffic 在停服、重载或更新前主动向 sing-box 拉取最终流量并强制落盘。
func SnapshotTraffic(ctx context.Context, options Options, sessionStartedAtMs int64) (int64, int64, bool) {
	path := trafficStatsPath(options)
	if path == "" {
		return 0, 0, false
	}
	options = normalizeOptions(options)
	options.RequestTimeout = 500 * time.Millisecond
	client, requestContext, cancel, err := newClient(ctx, options)
	if err != nil {
		return 0, 0, false
	}
	defer cancel()
	defer client.Close()

	apiStatus, err := client.Status(requestContext)
	if err != nil {
		return 0, 0, false
	}
	if sessionStartedAtMs <= 0 {
		if started, err := client.StartedAt(requestContext); err == nil && started.UnixMilli > 0 {
			sessionStartedAtMs = started.UnixMilli
		}
	}
	up, down := RecordTraffic(path, sessionStartedAtMs, apiStatus.UplinkTotal, apiStatus.DownlinkTotal, true)
	return up, down, true
}

func loadTrafficEntryLocked(path string) *trafficCacheEntry {
	entry, exists := trafficStoreCache[path]
	info, statErr := os.Stat(path)
	if statErr != nil {
		if !exists {
			entry = &trafficCacheEntry{data: TrafficTotals{Schema: trafficStoreSchema}}
			trafficStoreCache[path] = entry
		}
		return entry
	}
	if exists && entry.hasDiskMeta && info.ModTime().Equal(entry.lastModTime) && info.Size() == entry.lastSize {
		return entry
	}
	raw, err := os.ReadFile(path)
	if err != nil {
		if !exists {
			entry = &trafficCacheEntry{data: TrafficTotals{Schema: trafficStoreSchema}}
			trafficStoreCache[path] = entry
		}
		return entry
	}
	var parsed TrafficTotals
	if err := json.Unmarshal(raw, &parsed); err != nil {
		if !exists {
			entry = &trafficCacheEntry{data: TrafficTotals{Schema: trafficStoreSchema}}
			trafficStoreCache[path] = entry
		}
		return entry
	}
	if parsed.Schema == 0 {
		parsed.Schema = trafficStoreSchema
	}
	parsed.BaseUpload = max(parsed.BaseUpload, 0)
	parsed.BaseDownload = max(parsed.BaseDownload, 0)
	parsed.SessionUpload = max(parsed.SessionUpload, 0)
	parsed.SessionDownload = max(parsed.SessionDownload, 0)
	up, down := parsed.totals()
	entry = &trafficCacheEntry{
		data:            parsed,
		lastModTime:     info.ModTime(),
		lastSize:        info.Size(),
		lastDiskWrite:   info.ModTime(),
		lastWrittenUp:   up,
		lastWrittenDown: down,
		hasDiskMeta:     true,
	}
	trafficStoreCache[path] = entry
	return entry
}

func writeTrafficTotalsAtomic(path string, value TrafficTotals) (os.FileInfo, error) {
	dir := filepath.Dir(path)
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return nil, err
	}
	payload, err := json.Marshal(value)
	if err != nil {
		return nil, err
	}
	tmp, err := os.CreateTemp(dir, ".traffic-*.tmp")
	if err != nil {
		return nil, err
	}
	tmpPath := tmp.Name()
	cleanup := true
	defer func() {
		if cleanup {
			_ = os.Remove(tmpPath)
		}
	}()
	if _, err := tmp.Write(payload); err != nil {
		_ = tmp.Close()
		return nil, err
	}
	if err := tmp.Chmod(0o600); err != nil {
		_ = tmp.Close()
		return nil, err
	}
	if err := tmp.Close(); err != nil {
		return nil, err
	}
	if err := os.Rename(tmpPath, path); err != nil {
		return nil, err
	}
	cleanup = false
	info, err := os.Stat(path)
	if err != nil {
		return nil, nil
	}
	return info, nil
}

// resetTrafficStoreCache 仅供测试清理内存缓存。
func resetTrafficStoreCache() {
	trafficStoreMu.Lock()
	defer trafficStoreMu.Unlock()
	trafficStoreCache = map[string]*trafficCacheEntry{}
}

var _ = serviceapi.Status{}
