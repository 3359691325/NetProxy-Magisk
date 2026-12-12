package module

import (
	"bytes"
	"context"
	"encoding/json/jsontext"
	json "encoding/json/v2"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"regexp"
	"slices"
	"sort"
	"strings"
	"time"

	moduleconfig "github.com/Fanju6/NetProxy-Magisk/src/native/netproxy/internal/config"
	"github.com/Fanju6/NetProxy-Magisk/src/native/netproxy/internal/inbound"
	"github.com/Fanju6/NetProxy-Magisk/src/native/netproxy/internal/paths"
)

// ConfigMigrationChange 描述升级时单条自动补齐、修改、移除或重置的配置项。
type ConfigMigrationChange struct {
	File     string `json:"file"`
	Field    string `json:"field"`
	Action   string `json:"action"`
	OldValue string `json:"old_value,omitempty"`
	NewValue string `json:"new_value,omitempty"`
	Reason   string `json:"reason"`
}

// ConfigMigrationNotice 描述模块更新后需要向用户展示的一次性配置迁移提示。
type ConfigMigrationNotice struct {
	FromVersion string                  `json:"from_version,omitempty"`
	ToVersion   string                  `json:"to_version,omitempty"`
	MigratedAt  string                  `json:"migrated_at"`
	Changes     []ConfigMigrationChange `json:"changes"`
}

// MigrateConfigOptions 配置自动迁移执行参数。
type MigrateConfigOptions struct {
	ModuleDir     string
	DefaultsDir   string
	FromProp      string
	ToProp        string
	SkipCoreCheck bool
}

var legacyTUNFields = []string{
	"stack", "gso", "inet4_address", "inet6_address",
	"inet4_route_address", "inet6_route_address",
	"inet4_route_exclude_address", "inet6_route_exclude_address",
	"endpoint_independent_nat", "sniff", "sniff_override_destination",
	"sniff_timeout", "domain_strategy", "udp_disable_domain_unmapping",
}

var unknownFieldPattern = regexp.MustCompile(`unknown field "([^"]+)"`)

// MigrateConfig 将用户已有配置与新版本默认配置自动合并迁移，保证模块能够正常通过检查并启动。
// 仅当存在新增、修改、移除或重置参数时写入一次性迁移提示文件；若完全无改动则清除旧提示。
func MigrateConfig(ctx context.Context, opts MigrateConfigOptions) (ConfigMigrationNotice, error) {
	if strings.TrimSpace(opts.ModuleDir) == "" {
		return ConfigMigrationNotice{}, errors.New("缺少模块目录")
	}
	if strings.TrimSpace(opts.DefaultsDir) == "" {
		return ConfigMigrationNotice{}, errors.New("缺少新版本默认配置目录")
	}
	layout := paths.New(opts.ModuleDir)
	var changes []ConfigMigrationChange

	moduleChanges, err := migrateModuleConfig(
		layout.ModuleConfig(),
		filepath.Join(opts.DefaultsDir, "module.json"),
	)
	if err != nil {
		return ConfigMigrationNotice{}, err
	}
	changes = append(changes, moduleChanges...)

	inboundChanges, err := migrateInboundConfig(
		layout.InboundConfig(),
		filepath.Join(opts.DefaultsDir, "inbound", "inbound.json"),
	)
	if err != nil {
		return ConfigMigrationNotice{}, err
	}
	changes = append(changes, inboundChanges...)

	localRuleChanges, err := migrateLocalRules(
		paths.SingBoxLocalRulesDir(layout.SingBoxDir()),
		filepath.Join(opts.DefaultsDir, "singbox", "rules", "local"),
	)
	if err != nil {
		return ConfigMigrationNotice{}, err
	}
	changes = append(changes, localRuleChanges...)

	singBoxChanges, err := migrateSingBoxConfig(
		ctx,
		NewOptions(opts.ModuleDir),
		paths.SingBoxConfig(layout.SingBoxDir()),
		filepath.Join(opts.DefaultsDir, "singbox", "config.json"),
		opts.SkipCoreCheck,
	)
	if err != nil {
		return ConfigMigrationNotice{}, err
	}
	changes = append(changes, singBoxChanges...)

	notice := ConfigMigrationNotice{
		FromVersion: readModulePropVersion(opts.FromProp),
		ToVersion:   readModulePropVersion(opts.ToProp),
		MigratedAt:  time.Now().UTC().Format(time.RFC3339),
		Changes:     changes,
	}
	if notice.ToVersion == "" {
		notice.ToVersion = readModulePropVersion(layout.ModuleProp())
	}

	noticePath := layout.ConfigMigrationNotice()
	if len(changes) == 0 {
		if err := os.Remove(noticePath); err != nil && !os.IsNotExist(err) {
			return notice, err
		}
		return notice, nil
	}
	if err := os.MkdirAll(filepath.Dir(noticePath), 0o700); err != nil {
		return notice, err
	}
	encoded, err := json.Marshal(notice, json.Deterministic(true), jsontext.WithIndent("  "))
	if err != nil {
		return notice, err
	}
	if err := writeConfigAtomic(noticePath, append(encoded, '\n'), 0o600); err != nil {
		return notice, err
	}
	return notice, nil
}

// ReadConfigMigrationNotice 读取尚未确认的配置迁移提示；不存在或无变更时返回 nil。
func ReadConfigMigrationNotice(options Options) (*ConfigMigrationNotice, error) {
	noticePath := paths.New(options.ModuleDir).ConfigMigrationNotice()
	content, err := os.ReadFile(noticePath)
	if err != nil {
		if os.IsNotExist(err) {
			return nil, nil
		}
		return nil, err
	}
	var notice ConfigMigrationNotice
	if err := json.Unmarshal(content, &notice); err != nil {
		return nil, nil
	}
	if len(notice.Changes) == 0 {
		return nil, nil
	}
	return &notice, nil
}

// DismissConfigMigrationNotice 清除配置迁移提示文件。
func DismissConfigMigrationNotice(options Options) error {
	noticePath := paths.New(options.ModuleDir).ConfigMigrationNotice()
	if err := os.Remove(noticePath); err != nil && !os.IsNotExist(err) {
		return err
	}
	return nil
}

func migrateModuleConfig(targetPath, defaultPath string) ([]ConfigMigrationChange, error) {
	const relFile = "config/module.json"
	defaultBytes, err := os.ReadFile(defaultPath)
	if err != nil {
		return nil, fmt.Errorf("读取默认模块配置失败: %w", err)
	}
	defaultMap, err := parseJSONObjectMap(defaultBytes)
	if err != nil {
		return nil, fmt.Errorf("默认模块配置格式无效: %w", err)
	}

	userBytes, err := os.ReadFile(targetPath)
	if err != nil {
		if os.IsNotExist(err) {
			if err := writeParentAndFile(targetPath, defaultBytes); err != nil {
				return nil, err
			}
			return []ConfigMigrationChange{{
				File:   relFile,
				Field:  "(整个文件)",
				Action: "added",
				Reason: "旧版本缺少该配置文件，已使用新版本默认配置补齐",
			}}, nil
		}
		return nil, err
	}

	userMap, err := parseJSONObjectMap(userBytes)
	if err != nil {
		if err := writeParentAndFile(targetPath, defaultBytes); err != nil {
			return nil, err
		}
		return []ConfigMigrationChange{{
			File:   relFile,
			Field:  "(整个文件)",
			Action: "reset",
			Reason: "原配置文件 JSON 格式无效，已重置为新版本默认配置",
		}}, nil
	}

	var changes []ConfigMigrationChange
	reconcileStrictObject(relFile, "", userMap, defaultMap, &changes)

	// 校验业务约束，仅修正不合法的单个字段。
	if wifi, ok := userMap["wifi"].(map[string]any); ok {
		defaultWifi, _ := defaultMap["wifi"].(map[string]any)
		if mode, ok := wifi["mode"].(string); !ok || (mode != "blacklist" && mode != "whitelist") {
			oldVal := formatMigrationValue(wifi["mode"])
			wifi["mode"] = defaultWifi["mode"]
			changes = append(changes, ConfigMigrationChange{
				File:     relFile,
				Field:    "wifi.mode",
				Action:   "updated",
				OldValue: oldVal,
				NewValue: formatMigrationValue(wifi["mode"]),
				Reason:   "原值不受支持（仅支持 blacklist 或 whitelist），已恢复默认值",
			})
		}
		for _, listKey := range []string{"blacklist", "whitelist"} {
			if cleaned, modified, oldVal := sanitizeSSIDList(wifi[listKey]); modified {
				wifi[listKey] = cleaned
				changes = append(changes, ConfigMigrationChange{
					File:     relFile,
					Field:    "wifi." + listKey,
					Action:   "updated",
					OldValue: oldVal,
					NewValue: formatMigrationValue(cleaned),
					Reason:   "移除了无效或重复的 Wi-Fi 名称项",
				})
			}
		}
	}

	mergedBytes, err := marshalPrettyJSON(userMap)
	if err != nil {
		return nil, err
	}
	if _, err := moduleconfig.ParseModule(mergedBytes); err != nil {
		if writeErr := writeParentAndFile(targetPath, defaultBytes); writeErr != nil {
			return nil, writeErr
		}
		return []ConfigMigrationChange{{
			File:   relFile,
			Field:  "(整个文件)",
			Action: "reset",
			Reason: "原配置校验失败（" + summarizeMigrationError(err) + "），已重置为新版本默认配置",
		}}, nil
	}

	if len(changes) > 0 {
		if err := writeParentAndFile(targetPath, mergedBytes); err != nil {
			return nil, err
		}
	}
	return changes, nil
}

func migrateInboundConfig(targetPath, defaultPath string) ([]ConfigMigrationChange, error) {
	const relFile = "config/inbound/inbound.json"
	defaultBytes, err := os.ReadFile(defaultPath)
	if err != nil {
		return nil, fmt.Errorf("读取默认入站配置失败: %w", err)
	}
	defaultMap, err := parseJSONObjectMap(defaultBytes)
	if err != nil {
		return nil, fmt.Errorf("默认入站配置格式无效: %w", err)
	}

	userBytes, err := os.ReadFile(targetPath)
	if err != nil {
		if os.IsNotExist(err) {
			if err := writeParentAndFile(targetPath, defaultBytes); err != nil {
				return nil, err
			}
			return []ConfigMigrationChange{{
				File:   relFile,
				Field:  "(整个文件)",
				Action: "added",
				Reason: "旧版本缺少入站配置文件，已使用新版本默认配置补齐",
			}}, nil
		}
		return nil, err
	}

	userMap, err := parseJSONObjectMap(userBytes)
	if err != nil {
		if err := writeParentAndFile(targetPath, defaultBytes); err != nil {
			return nil, err
		}
		return []ConfigMigrationChange{{
			File:   relFile,
			Field:  "(整个文件)",
			Action: "reset",
			Reason: "原入站配置 JSON 格式无效，已重置为新版本默认配置",
		}}, nil
	}

	var changes []ConfigMigrationChange

	// 1. 顶层只允许白名单字段（与 inbound.parseOuter 的 RejectUnknownMembers 保持一致）。
	allowedTop := map[string]bool{
		"backend": true, "root_policy": true, "ipv6": true,
		"app": true, "ebpf": true, "tun": true,
	}
	for _, key := range sortedMapKeys(userMap) {
		if !allowedTop[key] {
			oldVal := formatMigrationValue(userMap[key])
			delete(userMap, key)
			changes = append(changes, ConfigMigrationChange{
				File:     relFile,
				Field:    key,
				Action:   "removed",
				OldValue: oldVal,
				Reason:   "新版本已移除该顶层参数",
			})
		}
	}

	// 2. 补齐并校验顶层非分区字段：backend、root_policy、ipv6、app。
	for _, key := range []string{"backend", "root_policy", "ipv6"} {
		defVal, hasDef := defaultMap[key]
		if !hasDef {
			continue
		}
		userVal, exists := userMap[key]
		if !exists {
			userMap[key] = cloneJSONValue(defVal)
			changes = append(changes, ConfigMigrationChange{
				File:     relFile,
				Field:    key,
				Action:   "added",
				NewValue: formatMigrationValue(defVal),
				Reason:   "新版本新增参数，已补充默认值",
			})
			continue
		}
		if userVal == nil || !jsonKindMatches(userVal, defVal) {
			oldVal := formatMigrationValue(userVal)
			userMap[key] = cloneJSONValue(defVal)
			changes = append(changes, ConfigMigrationChange{
				File:     relFile,
				Field:    key,
				Action:   "updated",
				OldValue: oldVal,
				NewValue: formatMigrationValue(defVal),
				Reason:   "参数类型与新版本不兼容，已恢复默认值",
			})
		}
	}
	if backend, _ := userMap["backend"].(string); backend != "ebpf" && backend != "tun" {
		oldVal := formatMigrationValue(userMap["backend"])
		userMap["backend"] = cloneJSONValue(defaultMap["backend"])
		changes = append(changes, ConfigMigrationChange{
			File:     relFile,
			Field:    "backend",
			Action:   "updated",
			OldValue: oldVal,
			NewValue: formatMigrationValue(userMap["backend"]),
			Reason:   "入站后端不受支持（仅支持 ebpf 或 tun），已恢复默认值",
		})
	}
	if rootPolicy, _ := userMap["root_policy"].(string); rootPolicy != "default" && rootPolicy != "include" && rootPolicy != "exclude" {
		oldVal := formatMigrationValue(userMap["root_policy"])
		userMap["root_policy"] = cloneJSONValue(defaultMap["root_policy"])
		changes = append(changes, ConfigMigrationChange{
			File:     relFile,
			Field:    "root_policy",
			Action:   "updated",
			OldValue: oldVal,
			NewValue: formatMigrationValue(userMap["root_policy"]),
			Reason:   "Root 进程策略不受支持，已恢复默认值",
		})
	}

	// 3. 合并 app 分区。
	defaultApp, _ := defaultMap["app"].(map[string]any)
	userApp, appOK := userMap["app"].(map[string]any)
	if !appOK {
		oldVal := formatMigrationValue(userMap["app"])
		action := "added"
		reason := "新版本缺少应用策略配置，已补充默认值"
		if _, exists := userMap["app"]; exists {
			action = "updated"
			reason = "应用策略格式无效，已恢复默认值"
		}
		userMap["app"] = cloneJSONValue(defaultApp)
		changes = append(changes, ConfigMigrationChange{
			File:     relFile,
			Field:    "app",
			Action:   action,
			OldValue: oldVal,
			NewValue: formatMigrationValue(defaultApp),
			Reason:   reason,
		})
	} else {
		reconcileStrictObject(relFile, "app.", userApp, defaultApp, &changes)
		if mode, _ := userApp["mode"].(string); mode != "blacklist" && mode != "whitelist" {
			oldVal := formatMigrationValue(userApp["mode"])
			userApp["mode"] = defaultApp["mode"]
			changes = append(changes, ConfigMigrationChange{
				File:     relFile,
				Field:    "app.mode",
				Action:   "updated",
				OldValue: oldVal,
				NewValue: formatMigrationValue(userApp["mode"]),
				Reason:   "分应用代理模式不受支持，已恢复默认值",
			})
		}
		for _, listKey := range []string{"proxy_apps", "bypass_apps"} {
			if cleaned, modified, oldVal := sanitizePackageList(userApp[listKey]); modified {
				userApp[listKey] = cleaned
				changes = append(changes, ConfigMigrationChange{
					File:     relFile,
					Field:    "app." + listKey,
					Action:   "updated",
					OldValue: oldVal,
					NewValue: formatMigrationValue(cleaned),
					Reason:   "移除了无效的应用包名条目",
				})
			}
		}
	}

	// 4. 合并并修复 ebpf 与 tun 分区（保留合法的自定义原生参数，补齐缺失默认值，剔除已废弃参数）。
	for _, section := range []string{"ebpf", "tun"} {
		defaultSec, _ := defaultMap[section].(map[string]any)
		userSec, ok := userMap[section].(map[string]any)
		if !ok {
			oldVal := formatMigrationValue(userMap[section])
			action := "added"
			reason := "缺少 " + section + " 入站分区，已使用新版本默认配置补齐"
			if _, exists := userMap[section]; exists {
				action = "updated"
				reason = section + " 入站分区格式无效，已恢复默认值"
			}
			userMap[section] = cloneJSONValue(defaultSec)
			changes = append(changes, ConfigMigrationChange{
				File:     relFile,
				Field:    section,
				Action:   action,
				OldValue: oldVal,
				NewValue: formatMigrationValue(defaultSec),
				Reason:   reason,
			})
			continue
		}

		// 确保受管入站身份字段正确。
		if kind, _ := userSec["type"].(string); kind != section {
			oldVal := formatMigrationValue(userSec["type"])
			userSec["type"] = section
			changes = append(changes, ConfigMigrationChange{
				File:     relFile,
				Field:    section + ".type",
				Action:   "updated",
				OldValue: oldVal,
				NewValue: formatMigrationValue(section),
				Reason:   "入站 type 必须与分区名一致，已自动修正",
			})
		}
		if tag, _ := userSec["tag"].(string); tag != inbound.Tag {
			oldVal := formatMigrationValue(userSec["tag"])
			userSec["tag"] = inbound.Tag
			changes = append(changes, ConfigMigrationChange{
				File:     relFile,
				Field:    section + ".tag",
				Action:   "updated",
				OldValue: oldVal,
				NewValue: formatMigrationValue(inbound.Tag),
				Reason:   "受管入站 tag 必须为 " + inbound.Tag + "，已自动修正",
			})
		}

		// 移除已废弃的旧版 TUN 字段。
		if section == "tun" {
			for _, legacy := range legacyTUNFields {
				if val, exists := userSec[legacy]; exists {
					delete(userSec, legacy)
					changes = append(changes, ConfigMigrationChange{
						File:     relFile,
						Field:    "tun." + legacy,
						Action:   "removed",
						OldValue: formatMigrationValue(val),
						Reason:   "新版本内核已移除该旧版 TUN 参数",
					})
				}
			}
		}

		// 递归补齐缺失默认字段（不盲目删除未知原生字段，留给校验阶段按需精准剔除）。
		backfillMissingKeys(relFile, section+".", userSec, defaultSec, &changes)

		// 使用真实 inbound.Validate 校验并精准修复该分区。
		repairInboundSection(relFile, section, userMap, defaultSec, &changes)
	}

	mergedBytes, err := marshalPrettyJSON(userMap)
	if err != nil {
		return nil, err
	}
	if err := inbound.Validate(mergedBytes, ""); err != nil {
		if writeErr := writeParentAndFile(targetPath, defaultBytes); writeErr != nil {
			return nil, writeErr
		}
		return []ConfigMigrationChange{{
			File:   relFile,
			Field:  "(整个文件)",
			Action: "reset",
			Reason: "原入站配置校验失败（" + summarizeMigrationError(err) + "），已重置为新版本默认配置",
		}}, nil
	}

	if len(changes) > 0 {
		if err := writeParentAndFile(targetPath, mergedBytes); err != nil {
			return nil, err
		}
	}
	return changes, nil
}

func repairInboundSection(relFile, section string, fullDoc map[string]any, defaultSec map[string]any, changes *[]ConfigMigrationChange) {
	validate := func() error {
		encoded, err := marshalPrettyJSON(fullDoc)
		if err != nil {
			return err
		}
		return inbound.Validate(encoded, section)
	}

	// 最多迭代修复 16 轮，防止死循环。
	for range 16 {
		err := validate()
		if err == nil {
			return
		}
		userSec, ok := fullDoc[section].(map[string]any)
		if !ok {
			break
		}

		// 1. 尝试直接从错误文本中提取未知字段名（例如 unknown field "auto_redirect_tproxy_mark"）。
		if match := unknownFieldPattern.FindStringSubmatch(err.Error()); len(match) == 2 {
			unknownKey := match[1]
			if path, oldVal, removed := deleteKeyRecursively(userSec, section, unknownKey); removed {
				*changes = append(*changes, ConfigMigrationChange{
					File:     relFile,
					Field:    path,
					Action:   "removed",
					OldValue: oldVal,
					Reason:   "新版本内核已不再支持该参数，已自动移除",
				})
				continue
			}
		}

		// 2. 若 ValidationError 明确指出字段路径，优先重置或移除该字段。
		if valErr, ok := errors.AsType[*inbound.ValidationError](err); ok && len(valErr.Diagnostics) > 0 {
			field := strings.TrimSpace(valErr.Diagnostics[0].Field)
			if strings.HasPrefix(field, section+".") {
				relPath := strings.TrimPrefix(field, section+".")
				if applied := resetOrDeleteFieldPath(relFile, section, relPath, userSec, defaultSec, valErr.Diagnostics[0].Message, changes); applied {
					continue
				}
			}
		}

		// 3. 尝试逐个移除不在默认配置中的多余字段，看能否消除错误或推进校验。
		if removed := pruneUnsupportedExtraField(relFile, section, userSec, defaultSec, validate, changes); removed {
			continue
		}

		// 4. 尝试逐个将与默认值不同的字段恢复为默认值，看能否通过校验。
		if restored := restoreIncompatibleDefaultField(relFile, section, userSec, defaultSec, validate, changes); restored {
			continue
		}

		// 无法按单字段修复，退出循环执行分区级兜底重置。
		break
	}

	if err := validate(); err != nil {
		fullDoc[section] = cloneJSONValue(defaultSec)
		*changes = append(*changes, ConfigMigrationChange{
			File:   relFile,
			Field:  section,
			Action: "reset",
			Reason: "原 " + section + " 入站配置与新版本不兼容（" + summarizeMigrationError(err) + "），已重置为新版本默认配置",
		})
	}
}

func migrateLocalRules(targetDir, defaultDir string) ([]ConfigMigrationChange, error) {
	entries, err := os.ReadDir(defaultDir)
	if err != nil {
		if os.IsNotExist(err) {
			return nil, nil
		}
		return nil, err
	}
	var changes []ConfigMigrationChange
	for _, entry := range entries {
		if entry.IsDir() {
			continue
		}
		name := entry.Name()
		dst := filepath.Join(targetDir, name)
		if _, err := os.Stat(dst); err == nil {
			continue
		}
		srcBytes, err := os.ReadFile(filepath.Join(defaultDir, name))
		if err != nil {
			return nil, err
		}
		if err := writeParentAndFile(dst, srcBytes); err != nil {
			return nil, err
		}
		changes = append(changes, ConfigMigrationChange{
			File:   "config/singbox/rules/local/" + name,
			Field:  "(整个文件)",
			Action: "added",
			Reason: "缺少本地规则文件，已从新版本默认配置补齐",
		})
	}
	return changes, nil
}

func migrateSingBoxConfig(ctx context.Context, options Options, targetPath, defaultPath string, skipCoreCheck bool) ([]ConfigMigrationChange, error) {
	const relFile = "config/singbox/config.json"
	defaultBytes, err := os.ReadFile(defaultPath)
	if err != nil {
		return nil, fmt.Errorf("读取默认 sing-box 配置失败: %w", err)
	}
	defaultMap, err := parseJSONObjectMap(defaultBytes)
	if err != nil {
		return nil, fmt.Errorf("默认 sing-box 配置格式无效: %w", err)
	}

	userBytes, err := os.ReadFile(targetPath)
	if err != nil {
		if os.IsNotExist(err) {
			if err := writeParentAndFile(targetPath, defaultBytes); err != nil {
				return nil, err
			}
			return []ConfigMigrationChange{{
				File:   relFile,
				Field:  "(整个文件)",
				Action: "added",
				Reason: "旧版本缺少 sing-box 主配置，已使用新版本默认配置补齐",
			}}, nil
		}
		return nil, err
	}

	userMap, err := parseJSONObjectMap(userBytes)
	if err != nil {
		if err := writeParentAndFile(targetPath, defaultBytes); err != nil {
			return nil, err
		}
		return []ConfigMigrationChange{{
			File:   relFile,
			Field:  "(整个文件)",
			Action: "reset",
			Reason: "原 sing-box 主配置 JSON 格式无效，已重置为新版本默认配置",
		}}, nil
	}

	checkCandidate := func(candidate map[string]any) error {
		encoded, err := marshalPrettyJSON(candidate)
		if err != nil {
			return err
		}
		if err := writeParentAndFile(targetPath, encoded); err != nil {
			return err
		}
		return verifyMigratedSingBox(ctx, options, skipCoreCheck)
	}

	// 先检查现有用户 sing-box 配置是否直接兼容新版本；若完全兼容则保留原样不改动。
	if err := verifyMigratedSingBox(ctx, options, skipCoreCheck); err == nil {
		return nil, nil
	}

	var changes []ConfigMigrationChange

	// 1. 尝试补齐新版本新增的顶层必需分区（如 services、http_clients、experimental 等）。
	missingAdded := false
	for _, key := range []string{"log", "experimental", "services", "http_clients", "dns", "inbounds", "outbounds", "route"} {
		defVal, hasDef := defaultMap[key]
		if !hasDef {
			continue
		}
		if _, exists := userMap[key]; !exists {
			userMap[key] = cloneJSONValue(defVal)
			changes = append(changes, ConfigMigrationChange{
				File:     relFile,
				Field:    key,
				Action:   "added",
				NewValue: formatMigrationValue(defVal),
				Reason:   "新版本需要该顶层配置分区，已补充默认值",
			})
			missingAdded = true
		}
	}
	if missingAdded {
		if err := checkCandidate(userMap); err == nil {
			return changes, nil
		}
	}

	// 2. 尝试按单个顶层分区回退为默认配置，尽量保留其余自定义配置（如 dns/route/outbounds）。
	sectionOrder := []string{"experimental", "services", "http_clients", "log", "inbounds", "dns", "route", "outbounds"}
	for _, key := range sectionOrder {
		defVal, hasDef := defaultMap[key]
		if !hasDef {
			continue
		}
		if jsonValuesEqual(userMap[key], defVal) {
			continue
		}
		candidate := cloneMap(userMap)
		candidate[key] = cloneJSONValue(defVal)
		if err := checkCandidate(candidate); err == nil {
			changes = append(changes, ConfigMigrationChange{
				File:   relFile,
				Field:  key,
				Action: "reset",
				Reason: "该分区与新版本内核不兼容，已重置为新版本默认配置（其余分区已保留）",
			})
			return changes, nil
		}
	}

	// 3. 单分区修复仍无法通过检查，兜底将 sing-box 主配置重置为新版本默认配置以确保能正常启动。
	lastErr := verifyMigratedSingBox(ctx, options, skipCoreCheck)
	if err := writeParentAndFile(targetPath, defaultBytes); err != nil {
		return nil, err
	}
	return []ConfigMigrationChange{{
		File:   relFile,
		Field:  "(整个文件)",
		Action: "reset",
		Reason: "原 sing-box 配置与新版本内核不兼容（" + summarizeMigrationError(lastErr) + "），已重置为新版本默认配置",
	}}, nil
}

func verifyMigratedSingBox(ctx context.Context, options Options, skipCoreCheck bool) error {
	// 后台热更新阶段 Magisk 的 TMPDIR（如 /dev/tmp）可能已被回收，临时检查目录必须建在模块 runtime 目录内。
	tempParent := options.RuntimeDir
	if strings.TrimSpace(tempParent) == "" {
		tempParent = filepath.Dir(options.StateFile)
	}
	if err := os.MkdirAll(tempParent, 0o700); err != nil {
		return err
	}
	temporary, err := os.MkdirTemp(tempParent, ".migrate-check-")
	if err != nil {
		return err
	}
	defer os.RemoveAll(temporary)
	checkOptions := options
	checkOptions.RuntimeDir = temporary
	checkOptions.StateFile = filepath.Join(temporary, "service.json")
	prepared, err := Prepare(ctx, checkOptions)
	if err != nil {
		return err
	}
	if skipCoreCheck {
		return nil
	}
	return checkPreparedConfiguration(ctx, checkOptions, prepared)
}

func reconcileStrictObject(relFile, prefix string, userMap, defaultMap map[string]any, changes *[]ConfigMigrationChange) {
	for _, key := range sortedMapKeys(userMap) {
		if _, exists := defaultMap[key]; !exists {
			oldVal := formatMigrationValue(userMap[key])
			delete(userMap, key)
			*changes = append(*changes, ConfigMigrationChange{
				File:     relFile,
				Field:    prefix + key,
				Action:   "removed",
				OldValue: oldVal,
				Reason:   "新版本已移除该参数",
			})
		}
	}
	for _, key := range sortedMapKeys(defaultMap) {
		defVal := defaultMap[key]
		userVal, exists := userMap[key]
		if !exists {
			userMap[key] = cloneJSONValue(defVal)
			*changes = append(*changes, ConfigMigrationChange{
				File:     relFile,
				Field:    prefix + key,
				Action:   "added",
				NewValue: formatMigrationValue(defVal),
				Reason:   "新版本新增参数，已补充默认值",
			})
			continue
		}
		if userVal == nil {
			userMap[key] = cloneJSONValue(defVal)
			*changes = append(*changes, ConfigMigrationChange{
				File:     relFile,
				Field:    prefix + key,
				Action:   "updated",
				OldValue: "null",
				NewValue: formatMigrationValue(defVal),
				Reason:   "参数值为空（null），已恢复默认值",
			})
			continue
		}
		defSub, defIsObj := defVal.(map[string]any)
		userSub, userIsObj := userVal.(map[string]any)
		if defIsObj && userIsObj {
			reconcileStrictObject(relFile, prefix+key+".", userSub, defSub, changes)
			continue
		}
		if !jsonKindMatches(userVal, defVal) {
			oldVal := formatMigrationValue(userVal)
			userMap[key] = cloneJSONValue(defVal)
			*changes = append(*changes, ConfigMigrationChange{
				File:     relFile,
				Field:    prefix + key,
				Action:   "updated",
				OldValue: oldVal,
				NewValue: formatMigrationValue(defVal),
				Reason:   "参数类型与新版本不兼容，已恢复默认值",
			})
		}
	}
}

func backfillMissingKeys(relFile, prefix string, userMap, defaultMap map[string]any, changes *[]ConfigMigrationChange) {
	for _, key := range sortedMapKeys(defaultMap) {
		defVal := defaultMap[key]
		userVal, exists := userMap[key]
		if !exists {
			userMap[key] = cloneJSONValue(defVal)
			*changes = append(*changes, ConfigMigrationChange{
				File:     relFile,
				Field:    prefix + key,
				Action:   "added",
				NewValue: formatMigrationValue(defVal),
				Reason:   "新版本新增参数，已补充默认值",
			})
			continue
		}
		if userVal == nil {
			userMap[key] = cloneJSONValue(defVal)
			*changes = append(*changes, ConfigMigrationChange{
				File:     relFile,
				Field:    prefix + key,
				Action:   "updated",
				OldValue: "null",
				NewValue: formatMigrationValue(defVal),
				Reason:   "参数值为空（null），已恢复默认值",
			})
			continue
		}
		defSub, defIsObj := defVal.(map[string]any)
		userSub, userIsObj := userVal.(map[string]any)
		if defIsObj && userIsObj {
			backfillMissingKeys(relFile, prefix+key+".", userSub, defSub, changes)
			continue
		}
		if !jsonKindMatches(userVal, defVal) {
			oldVal := formatMigrationValue(userVal)
			userMap[key] = cloneJSONValue(defVal)
			*changes = append(*changes, ConfigMigrationChange{
				File:     relFile,
				Field:    prefix + key,
				Action:   "updated",
				OldValue: oldVal,
				NewValue: formatMigrationValue(defVal),
				Reason:   "参数类型与新版本不兼容，已恢复默认值",
			})
		}
	}
}

func deleteKeyRecursively(obj map[string]any, prefix, targetKey string) (string, string, bool) {
	if val, exists := obj[targetKey]; exists {
		delete(obj, targetKey)
		return prefix + "." + targetKey, formatMigrationValue(val), true
	}
	for _, key := range sortedMapKeys(obj) {
		if sub, ok := obj[key].(map[string]any); ok {
			if path, oldVal, removed := deleteKeyRecursively(sub, prefix+"."+key, targetKey); removed {
				return path, oldVal, true
			}
		}
	}
	return "", "", false
}

func resetOrDeleteFieldPath(relFile, section, relPath string, userSec, defaultSec map[string]any, reason string, changes *[]ConfigMigrationChange) bool {
	parts := strings.Split(relPath, ".")
	if len(parts) == 0 {
		return false
	}
	curUser := userSec
	curDef := defaultSec
	for i := 0; i < len(parts)-1; i++ {
		nextUser, ok := curUser[parts[i]].(map[string]any)
		if !ok {
			return false
		}
		curUser = nextUser
		if curDef != nil {
			curDef, _ = curDef[parts[i]].(map[string]any)
		}
	}
	leaf := parts[len(parts)-1]
	oldVal, exists := curUser[leaf]
	if curDef != nil {
		if defVal, hasDef := curDef[leaf]; hasDef {
			if exists && jsonValuesEqual(oldVal, defVal) {
				return false
			}
			curUser[leaf] = cloneJSONValue(defVal)
			*changes = append(*changes, ConfigMigrationChange{
				File:     relFile,
				Field:    section + "." + relPath,
				Action:   "updated",
				OldValue: formatMigrationValue(oldVal),
				NewValue: formatMigrationValue(defVal),
				Reason:   "原参数不兼容（" + strings.TrimSpace(reason) + "），已恢复默认值",
			})
			return true
		}
	}
	if exists {
		delete(curUser, leaf)
		*changes = append(*changes, ConfigMigrationChange{
			File:     relFile,
			Field:    section + "." + relPath,
			Action:   "removed",
			OldValue: formatMigrationValue(oldVal),
			Reason:   "原参数不兼容（" + strings.TrimSpace(reason) + "），已自动移除",
		})
		return true
	}
	return false
}

func pruneUnsupportedExtraField(relFile, section string, userSec, defaultSec map[string]any, validate func() error, changes *[]ConfigMigrationChange) bool {
	beforeErr := validate()
	if beforeErr == nil {
		return false
	}
	return pruneExtraRecursive(relFile, section, userSec, defaultSec, beforeErr.Error(), validate, changes)
}

func pruneExtraRecursive(relFile, prefix string, userObj, defObj map[string]any, beforeMsg string, validate func() error, changes *[]ConfigMigrationChange) bool {
	for _, key := range sortedMapKeys(userObj) {
		val := userObj[key]
		defVal, inDef := defObj[key]
		if !inDef {
			delete(userObj, key)
			afterErr := validate()
			if afterErr == nil || afterErr.Error() != beforeMsg {
				*changes = append(*changes, ConfigMigrationChange{
					File:     relFile,
					Field:    prefix + "." + key,
					Action:   "removed",
					OldValue: formatMigrationValue(val),
					Reason:   "新版本内核不再支持该参数，已自动移除",
				})
				return true
			}
			userObj[key] = val
			continue
		}
		if subUser, ok := val.(map[string]any); ok {
			if subDef, ok := defVal.(map[string]any); ok {
				if pruneExtraRecursive(relFile, prefix+"."+key, subUser, subDef, beforeMsg, validate, changes) {
					return true
				}
			}
		}
	}
	return false
}

func restoreIncompatibleDefaultField(relFile, section string, userSec, defaultSec map[string]any, validate func() error, changes *[]ConfigMigrationChange) bool {
	beforeErr := validate()
	if beforeErr == nil {
		return false
	}
	return restoreDefaultRecursive(relFile, section, userSec, defaultSec, beforeErr.Error(), validate, changes)
}

func restoreDefaultRecursive(relFile, prefix string, userObj, defObj map[string]any, beforeMsg string, validate func() error, changes *[]ConfigMigrationChange) bool {
	for _, key := range sortedMapKeys(defObj) {
		defVal := defObj[key]
		userVal, exists := userObj[key]
		if !exists {
			continue
		}
		if subUser, ok := userVal.(map[string]any); ok {
			if subDef, ok := defVal.(map[string]any); ok {
				if restoreDefaultRecursive(relFile, prefix+"."+key, subUser, subDef, beforeMsg, validate, changes) {
					return true
				}
				continue
			}
		}
		if jsonValuesEqual(userVal, defVal) {
			continue
		}
		userObj[key] = cloneJSONValue(defVal)
		afterErr := validate()
		if afterErr == nil || afterErr.Error() != beforeMsg {
			*changes = append(*changes, ConfigMigrationChange{
				File:     relFile,
				Field:    prefix + "." + key,
				Action:   "updated",
				OldValue: formatMigrationValue(userVal),
				NewValue: formatMigrationValue(defVal),
				Reason:   "原参数值与新版本不兼容，已恢复默认值",
			})
			return true
		}
		userObj[key] = userVal
	}
	return false
}

func sanitizeSSIDList(raw any) ([]any, bool, string) {
	items, ok := raw.([]any)
	if !ok {
		return []any{}, true, formatMigrationValue(raw)
	}
	seen := make(map[string]bool, len(items))
	cleaned := make([]any, 0, len(items))
	modified := false
	for _, item := range items {
		ssid, ok := item.(string)
		if !ok || moduleconfig.ValidateSSID(ssid) != nil || seen[ssid] {
			modified = true
			continue
		}
		seen[ssid] = true
		cleaned = append(cleaned, ssid)
	}
	if !modified {
		return nil, false, ""
	}
	return cleaned, true, formatMigrationValue(items)
}

func sanitizePackageList(raw any) ([]any, bool, string) {
	items, ok := raw.([]any)
	if !ok {
		return []any{}, true, formatMigrationValue(raw)
	}
	cleaned := make([]any, 0, len(items))
	seen := make(map[string]bool, len(items))
	modified := false
	for _, item := range items {
		pkg, ok := item.(string)
		if !ok {
			modified = true
			continue
		}
		if _, err := inbound.ParsePackageRef(pkg); err != nil {
			if !strings.Contains(pkg, ":") {
				upgraded := "0:" + pkg
				if _, upErr := inbound.ParsePackageRef(upgraded); upErr == nil {
					modified = true
					if !seen[upgraded] {
						seen[upgraded] = true
						cleaned = append(cleaned, upgraded)
					}
					continue
				}
			}
			modified = true
			continue
		}
		if !seen[pkg] {
			seen[pkg] = true
			cleaned = append(cleaned, pkg)
		} else {
			modified = true
		}
	}
	if !modified {
		return nil, false, ""
	}
	return cleaned, true, formatMigrationValue(items)
}

func parseJSONObjectMap(content []byte) (map[string]any, error) {
	trimmed := bytes.TrimSpace(content)
	if len(trimmed) == 0 || trimmed[0] != '{' {
		return nil, errors.New("JSON 根节点必须是对象")
	}
	var obj map[string]any
	if err := json.Unmarshal(trimmed, &obj); err != nil {
		return nil, err
	}
	if obj == nil {
		return nil, errors.New("JSON 对象不能为空")
	}
	return obj, nil
}

func marshalPrettyJSON(value any) ([]byte, error) {
	encoded, err := json.Marshal(value, json.Deterministic(true), jsontext.WithIndent("  "))
	if err != nil {
		return nil, err
	}
	return append(encoded, '\n'), nil
}

func writeParentAndFile(path string, content []byte) error {
	if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
		return err
	}
	return writeConfigAtomic(path, content, 0o600)
}

func sortedMapKeys(m map[string]any) []string {
	keys := make([]string, 0, len(m))
	for key := range m {
		keys = append(keys, key)
	}
	sort.Strings(keys)
	return keys
}

func jsonKindMatches(a, b any) bool {
	switch a.(type) {
	case bool:
		_, ok := b.(bool)
		return ok
	case string:
		_, ok := b.(string)
		return ok
	case float64:
		_, ok := b.(float64)
		return ok
	case []any:
		_, ok := b.([]any)
		return ok
	case map[string]any:
		_, ok := b.(map[string]any)
		return ok
	default:
		return false
	}
}

func jsonValuesEqual(a, b any) bool {
	ab, errA := json.Marshal(a, json.Deterministic(true))
	bb, errB := json.Marshal(b, json.Deterministic(true))
	return errA == nil && errB == nil && bytes.Equal(ab, bb)
}

func cloneJSONValue(v any) any {
	encoded, err := json.Marshal(v)
	if err != nil {
		return v
	}
	var cloned any
	if err := json.Unmarshal(encoded, &cloned); err != nil {
		return v
	}
	return cloned
}

func cloneMap(src map[string]any) map[string]any {
	cloned, _ := cloneJSONValue(src).(map[string]any)
	if cloned == nil {
		return map[string]any{}
	}
	return cloned
}

func formatMigrationValue(v any) string {
	if v == nil {
		return "null"
	}
	encoded, err := json.Marshal(v, json.Deterministic(true))
	if err != nil {
		return fmt.Sprint(v)
	}
	text := string(encoded)
	if len(text) > 120 {
		return text[:117] + "..."
	}
	return text
}

func summarizeMigrationError(err error) string {
	if err == nil {
		return "未知错误"
	}
	msg := strings.TrimSpace(err.Error())
	if idx := strings.IndexByte(msg, '\n'); idx >= 0 {
		msg = strings.TrimSpace(msg[:idx])
	}
	if len(msg) > 120 {
		return msg[:117] + "..."
	}
	return msg
}

func readModulePropVersion(path string) string {
	if strings.TrimSpace(path) == "" {
		return ""
	}
	content, err := os.ReadFile(path)
	if err != nil {
		return ""
	}
	for _, line := range strings.Split(string(content), "\n") {
		line = strings.TrimSpace(line)
		if strings.HasPrefix(line, "version=") {
			return strings.TrimSpace(strings.TrimPrefix(line, "version="))
		}
	}
	return ""
}

// 供编译期确保 slices 已引入。
var _ = slices.Contains[[]string, string]
