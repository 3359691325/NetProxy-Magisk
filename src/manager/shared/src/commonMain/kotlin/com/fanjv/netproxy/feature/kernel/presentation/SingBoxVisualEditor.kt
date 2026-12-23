package com.fanjv.netproxy.feature.kernel.presentation

import com.fanjv.netproxy.feature.kernel.editor.singBoxSchemaJson

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.ExpandLess
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore1
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fanjv.netproxy.shared.resources.*
import com.fanjv.netproxy.core.ui.component.AppContentCard
import com.fanjv.netproxy.core.ui.component.AppDialog as OverlayDialog
import com.fanjv.netproxy.core.ui.component.AppDialogButton
import com.fanjv.netproxy.core.ui.component.DialogActionRole
import com.fanjv.netproxy.core.ui.component.TelegramBadgeColors
import com.fanjv.netproxy.core.ui.component.dialogTextFieldColors
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

internal object SingBoxVisualJsonHelper {
    private val prettyJson = Json(singBoxSchemaJson) { prettyPrint = true }

    fun encodePretty(root: JsonObject): String = prettyJson.encodeToString(root)

    fun sectionObject(root: JsonObject, section: String): JsonObject =
        (root[section] as? JsonObject) ?: JsonObject(emptyMap())

    fun updateSectionObject(
        root: JsonObject,
        section: String,
        transform: (JsonObject) -> JsonObject,
    ): JsonObject {
        val current = sectionObject(root, section)
        return JsonObject(mapOf(section to transform(current)))
    }

    fun sectionArray(root: JsonObject, section: String): List<JsonElement> =
        (root[section] as? JsonArray)?.toList() ?: emptyList()

    fun updateSectionArray(
        root: JsonObject,
        section: String,
        transform: (List<JsonElement>) -> List<JsonElement>,
    ): JsonObject {
        val current = sectionArray(root, section)
        return JsonObject(mapOf(section to JsonArray(transform(current))))
    }

    fun withBoolean(obj: JsonObject, key: String, value: Boolean): JsonObject {
        val map = obj.toMutableMap()
        map[key] = JsonPrimitive(value)
        return JsonObject(map)
    }

    fun withStringOrRemove(obj: JsonObject, key: String, value: String): JsonObject {
        val map = obj.toMutableMap()
        val trimmed = value.trim()
        if (trimmed.isEmpty()) map.remove(key) else map[key] = JsonPrimitive(trimmed)
        return JsonObject(map)
    }

    fun withIntOrRemove(obj: JsonObject, key: String, value: Int?): JsonObject {
        val map = obj.toMutableMap()
        if (value == null) map.remove(key) else map[key] = JsonPrimitive(value)
        return JsonObject(map)
    }

    fun withNestedObject(
        obj: JsonObject,
        key: String,
        transform: (JsonObject) -> JsonObject,
    ): JsonObject {
        val map = obj.toMutableMap()
        val current = (obj[key] as? JsonObject) ?: JsonObject(emptyMap())
        val next = transform(current)
        if (next.isEmpty()) map.remove(key) else map[key] = next
        return JsonObject(map)
    }

    fun withNestedArray(
        obj: JsonObject,
        key: String,
        transform: (List<JsonElement>) -> List<JsonElement>,
    ): JsonObject {
        val map = obj.toMutableMap()
        val current = (obj[key] as? JsonArray)?.toList() ?: emptyList()
        map[key] = JsonArray(transform(current))
        return JsonObject(map)
    }

    fun withStringList(obj: JsonObject, key: String, values: List<String>): JsonObject {
        val map = obj.toMutableMap()
        val cleaned = values.map(String::trim).filter(String::isNotEmpty).distinct()
        if (cleaned.isEmpty()) map.remove(key) else map[key] = JsonArray(cleaned.map(::JsonPrimitive))
        return JsonObject(map)
    }

    fun parseScalar(raw: String, existing: JsonElement?): JsonElement {
        val trimmed = raw.trim()
        if (existing is JsonPrimitive) {
            if (!existing.isString) {
                when {
                    trimmed.equals("true", ignoreCase = true) -> return JsonPrimitive(true)
                    trimmed.equals("false", ignoreCase = true) -> return JsonPrimitive(false)
                    trimmed.toLongOrNull() != null -> return JsonPrimitive(trimmed.toLong())
                    trimmed.toDoubleOrNull() != null -> return JsonPrimitive(trimmed.toDouble())
                }
            }
            return JsonPrimitive(trimmed)
        }
        return when {
            trimmed.equals("true", ignoreCase = true) -> JsonPrimitive(true)
            trimmed.equals("false", ignoreCase = true) -> JsonPrimitive(false)
            trimmed.toLongOrNull() != null -> JsonPrimitive(trimmed.toLong())
            else -> JsonPrimitive(trimmed)
        }
    }

    fun readStringList(obj: JsonObject, key: String): List<String> =
        when (val elem = obj[key]) {
            is JsonArray -> elem.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            is JsonPrimitive -> listOfNotNull(elem.contentOrNull?.takeIf(String::isNotBlank))
            else -> emptyList()
        }

    fun moveItem(list: List<JsonElement>, from: Int, to: Int): List<JsonElement> {
        if (from !in list.indices || to !in list.indices || from == to) return list
        val mutable = list.toMutableList()
        val item = mutable.removeAt(from)
        mutable.add(to, item)
        return mutable
    }

    fun stringOrNull(element: JsonElement?): String? =
        (element as? JsonPrimitive)?.contentOrNull

    fun booleanOrNull(element: JsonElement?): Boolean? =
        (element as? JsonPrimitive)?.booleanOrNull

    fun intOrNull(element: JsonElement?): Int? =
        (element as? JsonPrimitive)?.intOrNull

    fun displayTextOrNull(element: JsonElement?): String? = when (element) {
        is JsonPrimitive -> element.contentOrNull?.takeIf(String::isNotBlank)
        is JsonArray -> element.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }
            .joinToString(", ")
            .takeIf(String::isNotBlank)
        is JsonObject -> stringOrNull(element["server"])
            ?: stringOrNull(element["tag"])
            ?: stringOrNull(element["type"])
        else -> null
    }
}

private val ArrayConfigSections = setOf(
    "inbounds",
    "outbounds",
    "services",
    "http_clients",
    "providers",
    "endpoints",
    "certificate_providers",
    "network_namespaces",
)

private val LogLevels = listOf("trace", "debug", "info", "warn", "error", "fatal", "panic")
private val ClashModes = listOf("rule", "global", "direct")
private val DnsStrategies = listOf("prefer_ipv4", "prefer_ipv6", "ipv4_only", "ipv6_only")
private val LocalRuleFieldKeys = listOf(
    "domain_suffix",
    "domain",
    "domain_keyword",
    "ip_cidr",
    "package_name",
    "process_name",
)

@Composable
internal fun SingBoxVisualEditor(
    documentId: String,
    section: String,
    category: SingBoxDocumentCategory?,
    editable: Boolean,
    root: JsonObject,
    contentPadding: PaddingValues,
    onRootChange: (JsonObject) -> Unit,
) {
    val effectiveSection = section.ifEmpty {
        when {
            documentId.startsWith("singbox/") && documentId != "singbox/config.json" &&
                !documentId.startsWith("singbox/rules/") -> documentId.removePrefix("singbox/")
            documentId.startsWith("inbound/") -> documentId.removePrefix("inbound/")
            else -> ""
        }
    }
    val isLocalRule = documentId.startsWith("singbox/rules/local/")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = contentPadding.calculateTopPadding() + 10.dp,
            bottom = contentPadding.calculateBottomPadding() + 32.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            isLocalRule -> item(key = "visual_local_rule") {
                LocalRuleSetVisualEditor(
                    root = root,
                    editable = editable,
                    onRootChange = onRootChange,
                )
            }

            effectiveSection == "log" -> item(key = "visual_log") {
                LogVisualEditor(
                    root = root,
                    editable = editable,
                    onRootChange = onRootChange,
                )
            }

            effectiveSection == "experimental" -> item(key = "visual_experimental") {
                ExperimentalVisualEditor(
                    root = root,
                    editable = editable,
                    onRootChange = onRootChange,
                )
            }

            effectiveSection == "dns" -> item(key = "visual_dns") {
                DnsVisualEditor(
                    root = root,
                    editable = editable,
                    onRootChange = onRootChange,
                )
            }

            effectiveSection == "route" -> item(key = "visual_route") {
                RouteVisualEditor(
                    root = root,
                    editable = editable,
                    onRootChange = onRootChange,
                )
            }

            effectiveSection == "ntp" -> item(key = "visual_ntp") {
                NtpVisualEditor(
                    root = root,
                    editable = editable,
                    onRootChange = onRootChange,
                )
            }

            effectiveSection in ArrayConfigSections -> item(key = "visual_array_$effectiveSection") {
                ArraySectionVisualEditor(
                    section = effectiveSection,
                    root = root,
                    editable = editable,
                    onRootChange = onRootChange,
                )
            }

            effectiveSection.isNotEmpty() -> item(key = "visual_section_$effectiveSection") {
                GenericSectionVisualEditor(
                    section = effectiveSection,
                    root = root,
                    editable = editable,
                    onRootChange = onRootChange,
                )
            }

            else -> item(key = "visual_full_config") {
                FullConfigVisualEditor(
                    root = root,
                    editable = editable,
                    onRootChange = onRootChange,
                )
            }
        }

    }
}

@Composable
private fun LogVisualEditor(
    root: JsonObject,
    editable: Boolean,
    onRootChange: (JsonObject) -> Unit,
) {
    val logObj = SingBoxVisualJsonHelper.sectionObject(root, "log")
    val disabled = logObj["disabled"].let(SingBoxVisualJsonHelper::booleanOrNull) ?: false
    val timestamp = logObj["timestamp"].let(SingBoxVisualJsonHelper::booleanOrNull) ?: true
    val level = logObj["level"].let(SingBoxVisualJsonHelper::stringOrNull) ?: "info"
    val output = logObj["output"].let(SingBoxVisualJsonHelper::stringOrNull).orEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
            SwitchPreference(
                title = stringResource(Res.string.visual_log_disabled),
                summary = stringResource(Res.string.visual_log_disabled_summary),
                checked = disabled,
                enabled = editable,
                onCheckedChange = { checked ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "log") {
                        SingBoxVisualJsonHelper.withBoolean(it, "disabled", checked)
                    })
                },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            SwitchPreference(
                title = stringResource(Res.string.visual_log_timestamp),
                summary = stringResource(Res.string.visual_log_timestamp_summary),
                checked = timestamp,
                enabled = editable,
                onCheckedChange = { checked ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "log") {
                        SingBoxVisualJsonHelper.withBoolean(it, "timestamp", checked)
                    })
                },
            )
        }

        AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
            VisualSectionLabel(stringResource(Res.string.visual_log_level))
            Spacer(Modifier.height(10.dp))
            VisualOptionChips(
                options = LogLevels,
                selected = level,
                enabled = editable,
                onSelect = { next ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "log") {
                        SingBoxVisualJsonHelper.withStringOrRemove(it, "level", next)
                    })
                },
            )
            Spacer(Modifier.height(14.dp))
            VisualEditableTextRow(
                label = stringResource(Res.string.visual_log_output),
                value = output,
                placeholder = stringResource(Res.string.visual_optional_default),
                editable = editable,
                onSave = { next ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "log") {
                        SingBoxVisualJsonHelper.withStringOrRemove(it, "output", next)
                    })
                },
            )
        }
    }
}

@Composable
private fun ExperimentalVisualEditor(
    root: JsonObject,
    editable: Boolean,
    onRootChange: (JsonObject) -> Unit,
) {
    val expObj = SingBoxVisualJsonHelper.sectionObject(root, "experimental")
    val cacheObj = (expObj["cache_file"] as? JsonObject) ?: JsonObject(emptyMap())
    val clashObj = (expObj["clash_api"] as? JsonObject) ?: JsonObject(emptyMap())

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        VisualGroupHeader(stringResource(Res.string.visual_exp_cache_file))
        AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
            SwitchPreference(
                title = stringResource(Res.string.visual_exp_cache_enabled),
                checked = cacheObj["enabled"].let(SingBoxVisualJsonHelper::booleanOrNull) ?: false,
                enabled = editable,
                onCheckedChange = { checked ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "experimental") {
                        SingBoxVisualJsonHelper.withNestedObject(it, "cache_file") { c ->
                            SingBoxVisualJsonHelper.withBoolean(c, "enabled", checked)
                        }
                    })
                },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            SwitchPreference(
                title = stringResource(Res.string.visual_exp_store_fakeip),
                checked = cacheObj["store_fakeip"].let(SingBoxVisualJsonHelper::booleanOrNull) ?: false,
                enabled = editable,
                onCheckedChange = { checked ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "experimental") {
                        SingBoxVisualJsonHelper.withNestedObject(it, "cache_file") { c ->
                            SingBoxVisualJsonHelper.withBoolean(c, "store_fakeip", checked)
                        }
                    })
                },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            SwitchPreference(
                title = stringResource(Res.string.visual_exp_store_rdns),
                checked = cacheObj["store_rdns"].let(SingBoxVisualJsonHelper::booleanOrNull) ?: false,
                enabled = editable,
                onCheckedChange = { checked ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "experimental") {
                        SingBoxVisualJsonHelper.withNestedObject(it, "cache_file") { c ->
                            SingBoxVisualJsonHelper.withBoolean(c, "store_rdns", checked)
                        }
                    })
                },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            Box(Modifier.padding(16.dp)) {
                VisualEditableTextRow(
                    label = stringResource(Res.string.visual_exp_cache_path),
                    value = cacheObj["path"].let(SingBoxVisualJsonHelper::stringOrNull).orEmpty(),
                    placeholder = "cache.db",
                    editable = editable,
                    onSave = { next ->
                        onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "experimental") {
                            SingBoxVisualJsonHelper.withNestedObject(it, "cache_file") { c ->
                                SingBoxVisualJsonHelper.withStringOrRemove(c, "path", next)
                            }
                        })
                    },
                )
            }
        }

        VisualGroupHeader(stringResource(Res.string.visual_exp_clash_api))
        AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
            VisualSectionLabel(stringResource(Res.string.visual_exp_default_mode))
            Spacer(Modifier.height(8.dp))
            VisualOptionChips(
                options = ClashModes,
                selected = clashObj["default_mode"].let(SingBoxVisualJsonHelper::stringOrNull) ?: "rule",
                enabled = editable,
                onSelect = { mode ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "experimental") {
                        SingBoxVisualJsonHelper.withNestedObject(it, "clash_api") { c ->
                            SingBoxVisualJsonHelper.withStringOrRemove(c, "default_mode", mode)
                        }
                    })
                },
            )
            Spacer(Modifier.height(14.dp))
            VisualEditableTextRow(
                label = stringResource(Res.string.visual_exp_external_controller),
                value = clashObj["external_controller"].let(SingBoxVisualJsonHelper::stringOrNull).orEmpty(),
                placeholder = "127.0.0.1:9090",
                editable = editable,
                onSave = { next ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "experimental") {
                        SingBoxVisualJsonHelper.withNestedObject(it, "clash_api") { c ->
                            SingBoxVisualJsonHelper.withStringOrRemove(c, "external_controller", next)
                        }
                    })
                },
            )
            Spacer(Modifier.height(10.dp))
            VisualEditableTextRow(
                label = stringResource(Res.string.visual_exp_secret),
                value = clashObj["secret"].let(SingBoxVisualJsonHelper::stringOrNull).orEmpty(),
                placeholder = stringResource(Res.string.visual_optional_default),
                editable = editable,
                onSave = { next ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "experimental") {
                        SingBoxVisualJsonHelper.withNestedObject(it, "clash_api") { c ->
                            SingBoxVisualJsonHelper.withStringOrRemove(c, "secret", next)
                        }
                    })
                },
            )
            Spacer(Modifier.height(10.dp))
            VisualEditableTextRow(
                label = stringResource(Res.string.visual_exp_external_ui),
                value = clashObj["external_ui"].let(SingBoxVisualJsonHelper::stringOrNull).orEmpty(),
                placeholder = stringResource(Res.string.visual_optional_default),
                editable = editable,
                onSave = { next ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "experimental") {
                        SingBoxVisualJsonHelper.withNestedObject(it, "clash_api") { c ->
                            SingBoxVisualJsonHelper.withStringOrRemove(c, "external_ui", next)
                        }
                    })
                },
            )
        }
    }
}

@Composable
private fun DnsVisualEditor(
    root: JsonObject,
    editable: Boolean,
    onRootChange: (JsonObject) -> Unit,
) {
    val dnsObj = SingBoxVisualJsonHelper.sectionObject(root, "dns")
    val servers = (dnsObj["servers"] as? JsonArray)?.toList() ?: emptyList()
    val rules = (dnsObj["rules"] as? JsonArray)?.toList() ?: emptyList()
    val strategy = dnsObj["strategy"].let(SingBoxVisualJsonHelper::stringOrNull).orEmpty()
    val finalServer = dnsObj["final"].let(SingBoxVisualJsonHelper::stringOrNull).orEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        VisualGroupHeader(stringResource(Res.string.visual_dns_general))
        AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
            VisualEditableTextRow(
                label = stringResource(Res.string.visual_dns_final),
                value = finalServer,
                placeholder = "dns_proxy",
                editable = editable,
                onSave = { next ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "dns") {
                        SingBoxVisualJsonHelper.withStringOrRemove(it, "final", next)
                    })
                },
            )
            Spacer(Modifier.height(12.dp))
            VisualSectionLabel(stringResource(Res.string.visual_dns_strategy))
            Spacer(Modifier.height(8.dp))
            VisualOptionChips(
                options = DnsStrategies,
                selected = strategy,
                enabled = editable,
                onSelect = { next ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "dns") {
                        SingBoxVisualJsonHelper.withStringOrRemove(it, "strategy", next)
                    })
                },
            )
        }

        AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
            SwitchPreference(
                title = stringResource(Res.string.visual_dns_independent_cache),
                checked = dnsObj["independent_cache"].let(SingBoxVisualJsonHelper::booleanOrNull) ?: false,
                enabled = editable,
                onCheckedChange = { checked ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "dns") {
                        SingBoxVisualJsonHelper.withBoolean(it, "independent_cache", checked)
                    })
                },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            SwitchPreference(
                title = stringResource(Res.string.visual_dns_optimistic),
                checked = dnsObj["optimistic"].let(SingBoxVisualJsonHelper::booleanOrNull) ?: false,
                enabled = editable,
                onCheckedChange = { checked ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "dns") {
                        SingBoxVisualJsonHelper.withBoolean(it, "optimistic", checked)
                    })
                },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            SwitchPreference(
                title = stringResource(Res.string.visual_dns_disable_cache),
                checked = dnsObj["disable_cache"].let(SingBoxVisualJsonHelper::booleanOrNull) ?: false,
                enabled = editable,
                onCheckedChange = { checked ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "dns") {
                        SingBoxVisualJsonHelper.withBoolean(it, "disable_cache", checked)
                    })
                },
            )
        }

        ObjectArraySectionBlock(
            title = stringResource(Res.string.visual_dns_servers, servers.size),
            items = servers,
            editable = editable,
            newItemTemplate = {
                JsonObject(mapOf("tag" to JsonPrimitive("dns_new"), "type" to JsonPrimitive("udp"), "server" to JsonPrimitive("8.8.8.8")))
            },
            onItemsChange = { updated ->
                onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "dns") {
                    SingBoxVisualJsonHelper.withNestedArray(it, "servers") { updated }
                })
            },
        )

        ObjectArraySectionBlock(
            title = stringResource(Res.string.visual_dns_rules, rules.size),
            items = rules,
            editable = editable,
            newItemTemplate = {
                JsonObject(mapOf("action" to JsonPrimitive("route"), "server" to JsonPrimitive(finalServer.ifBlank { "dns_direct" })))
            },
            onItemsChange = { updated ->
                onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "dns") {
                    SingBoxVisualJsonHelper.withNestedArray(it, "rules") { updated }
                })
            },
        )
    }
}

@Composable
private fun RouteVisualEditor(
    root: JsonObject,
    editable: Boolean,
    onRootChange: (JsonObject) -> Unit,
) {
    val routeObj = SingBoxVisualJsonHelper.sectionObject(root, "route")
    val ruleSets = (routeObj["rule_set"] as? JsonArray)?.toList() ?: emptyList()
    val rules = (routeObj["rules"] as? JsonArray)?.toList() ?: emptyList()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        VisualGroupHeader(stringResource(Res.string.visual_route_general))
        AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
            VisualEditableTextRow(
                label = stringResource(Res.string.visual_route_final),
                value = routeObj["final"].let(SingBoxVisualJsonHelper::stringOrNull).orEmpty(),
                placeholder = "Proxy",
                editable = editable,
                onSave = { next ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "route") {
                        SingBoxVisualJsonHelper.withStringOrRemove(it, "final", next)
                    })
                },
            )
            Spacer(Modifier.height(10.dp))
            VisualEditableTextRow(
                label = stringResource(Res.string.visual_route_default_resolver),
                value = SingBoxVisualJsonHelper.displayTextOrNull(routeObj["default_domain_resolver"]).orEmpty(),
                placeholder = "dns_direct",
                editable = editable,
                onSave = { next ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "route") { currentRoute ->
                        val existing = currentRoute["default_domain_resolver"]
                        if (existing is JsonObject) {
                            SingBoxVisualJsonHelper.withNestedObject(currentRoute, "default_domain_resolver") { resolverObj ->
                                SingBoxVisualJsonHelper.withStringOrRemove(resolverObj, "server", next)
                            }
                        } else {
                            SingBoxVisualJsonHelper.withStringOrRemove(currentRoute, "default_domain_resolver", next)
                        }
                    })
                },
            )
        }

        AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
            SwitchPreference(
                title = stringResource(Res.string.visual_route_find_process),
                checked = routeObj["find_process"].let(SingBoxVisualJsonHelper::booleanOrNull) ?: false,
                enabled = editable,
                onCheckedChange = { checked ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "route") {
                        SingBoxVisualJsonHelper.withBoolean(it, "find_process", checked)
                    })
                },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            SwitchPreference(
                title = stringResource(Res.string.visual_route_auto_detect),
                checked = routeObj["auto_detect_interface"].let(SingBoxVisualJsonHelper::booleanOrNull) ?: false,
                enabled = editable,
                onCheckedChange = { checked ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "route") {
                        SingBoxVisualJsonHelper.withBoolean(it, "auto_detect_interface", checked)
                    })
                },
            )
        }

        ObjectArraySectionBlock(
            title = stringResource(Res.string.visual_route_rule_sets, ruleSets.size),
            items = ruleSets,
            editable = editable,
            newItemTemplate = {
                JsonObject(mapOf("tag" to JsonPrimitive("custom_set"), "type" to JsonPrimitive("remote"), "format" to JsonPrimitive("binary"), "url" to JsonPrimitive("https://")))
            },
            onItemsChange = { updated ->
                onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "route") {
                    SingBoxVisualJsonHelper.withNestedArray(it, "rule_set") { updated }
                })
            },
        )

        ObjectArraySectionBlock(
            title = stringResource(Res.string.visual_route_rules, rules.size),
            items = rules,
            editable = editable,
            newItemTemplate = {
                JsonObject(mapOf("action" to JsonPrimitive("route"), "outbound" to JsonPrimitive("Proxy")))
            },
            onItemsChange = { updated ->
                onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "route") {
                    SingBoxVisualJsonHelper.withNestedArray(it, "rules") { updated }
                })
            },
        )
    }
}

@Composable
private fun NtpVisualEditor(
    root: JsonObject,
    editable: Boolean,
    onRootChange: (JsonObject) -> Unit,
) {
    val ntpObj = SingBoxVisualJsonHelper.sectionObject(root, "ntp")
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
            SwitchPreference(
                title = stringResource(Res.string.visual_ntp_enabled),
                checked = ntpObj["enabled"].let(SingBoxVisualJsonHelper::booleanOrNull) ?: false,
                enabled = editable,
                onCheckedChange = { checked ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "ntp") {
                        SingBoxVisualJsonHelper.withBoolean(it, "enabled", checked)
                    })
                },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            SwitchPreference(
                title = stringResource(Res.string.visual_ntp_write_to_system),
                checked = ntpObj["write_to_system"].let(SingBoxVisualJsonHelper::booleanOrNull) ?: false,
                enabled = editable,
                onCheckedChange = { checked ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "ntp") {
                        SingBoxVisualJsonHelper.withBoolean(it, "write_to_system", checked)
                    })
                },
            )
        }
        AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
            VisualEditableTextRow(
                label = stringResource(Res.string.visual_ntp_server),
                value = ntpObj["server"].let(SingBoxVisualJsonHelper::stringOrNull).orEmpty(),
                placeholder = "time.apple.com",
                editable = editable,
                onSave = { next ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "ntp") {
                        SingBoxVisualJsonHelper.withStringOrRemove(it, "server", next)
                    })
                },
            )
            Spacer(Modifier.height(10.dp))
            VisualEditableTextRow(
                label = stringResource(Res.string.visual_ntp_port),
                value = ntpObj["server_port"].let(SingBoxVisualJsonHelper::intOrNull)?.toString().orEmpty(),
                placeholder = "123",
                editable = editable,
                onSave = { next ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "ntp") {
                        SingBoxVisualJsonHelper.withIntOrRemove(it, "server_port", next.trim().toIntOrNull())
                    })
                },
            )
            Spacer(Modifier.height(10.dp))
            VisualEditableTextRow(
                label = stringResource(Res.string.visual_ntp_interval),
                value = ntpObj["interval"].let(SingBoxVisualJsonHelper::stringOrNull).orEmpty(),
                placeholder = "30m",
                editable = editable,
                onSave = { next ->
                    onRootChange(SingBoxVisualJsonHelper.updateSectionObject(root, "ntp") {
                        SingBoxVisualJsonHelper.withStringOrRemove(it, "interval", next)
                    })
                },
            )
        }
    }
}

@Composable
private fun ArraySectionVisualEditor(
    section: String,
    root: JsonObject,
    editable: Boolean,
    onRootChange: (JsonObject) -> Unit,
) {
    val items = SingBoxVisualJsonHelper.sectionArray(root, section)
    ObjectArraySectionBlock(
        title = "$section (${items.size})",
        items = items,
        editable = editable,
        newItemTemplate = {
            when (section) {
                "inbounds" -> JsonObject(mapOf("type" to JsonPrimitive("mixed"), "tag" to JsonPrimitive("mixed-in"), "listen" to JsonPrimitive("127.0.0.1"), "listen_port" to JsonPrimitive(7890)))
                "outbounds" -> JsonObject(mapOf("type" to JsonPrimitive("direct"), "tag" to JsonPrimitive("new-out")))
                else -> JsonObject(mapOf("tag" to JsonPrimitive("new-$section")))
            }
        },
        onItemsChange = { updated ->
            onRootChange(SingBoxVisualJsonHelper.updateSectionArray(root, section) { updated })
        },
    )
}

@Composable
private fun GenericSectionVisualEditor(
    section: String,
    root: JsonObject,
    editable: Boolean,
    onRootChange: (JsonObject) -> Unit,
) {
    val value = root[section]
    when (value) {
        is JsonPrimitive -> {
            AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                val boolVal = value.booleanOrNull
                if (boolVal != null) {
                    SwitchPreference(
                        title = section,
                        checked = boolVal,
                        enabled = editable,
                        onCheckedChange = { checked ->
                            onRootChange(JsonObject(mapOf(section to JsonPrimitive(checked))))
                        },
                    )
                } else {
                    VisualEditableTextRow(
                        label = section,
                        value = value.contentOrNull.orEmpty(),
                        placeholder = "",
                        editable = editable,
                        onSave = { next ->
                            onRootChange(JsonObject(mapOf(section to SingBoxVisualJsonHelper.parseScalar(next, value))))
                        },
                    )
                }
            }
        }

        is JsonArray -> {
            ArraySectionVisualEditor(section, root, editable, onRootChange)
        }

        else -> {
            val obj = (value as? JsonObject) ?: JsonObject(emptyMap())
            KeyValueObjectCard(
                title = section,
                obj = obj,
                editable = editable,
                onChange = { nextObj ->
                    onRootChange(JsonObject(mapOf(section to nextObj)))
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalRuleSetVisualEditor(
    root: JsonObject,
    editable: Boolean,
    onRootChange: (JsonObject) -> Unit,
) {
    val rulesArray = (root["rules"] as? JsonArray)?.toList() ?: emptyList()
    val firstRule = (rulesArray.firstOrNull() as? JsonObject) ?: JsonObject(emptyMap())
    var addingField by remember { mutableStateOf<String?>(null) }
    var newEntryText by remember { mutableStateOf("") }

    fun updateFirstRule(transform: (JsonObject) -> JsonObject) {
        val nextFirst = transform(firstRule)
        val nextRules = if (rulesArray.isEmpty()) listOf(nextFirst) else listOf(nextFirst) + rulesArray.drop(1)
        val map = root.toMutableMap()
        if (!map.containsKey("version")) map["version"] = JsonPrimitive(3)
        map["rules"] = JsonArray(nextRules)
        onRootChange(JsonObject(map))
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LocalRuleFieldKeys.forEach { fieldKey ->
            val values = SingBoxVisualJsonHelper.readStringList(firstRule, fieldKey)
            AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = localRuleFieldTitle(fieldKey),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = "$fieldKey · ${values.size}",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    if (editable) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(colorScheme.primary.copy(alpha = 0.12f))
                                .clickable {
                                    addingField = fieldKey
                                    newEntryText = ""
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = stringResource(Res.string.common_add),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.primary,
                            )
                        }
                    }
                }
                if (values.isEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(Res.string.visual_empty_list),
                        fontSize = 12.sp,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                } else {
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        values.forEach { entry ->
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colorScheme.secondaryContainer)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = entry,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (editable) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Close1.toImageVector(),
                                        contentDescription = stringResource(Res.string.common_delete),
                                        tint = colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clickable {
                                                updateFirstRule { rule ->
                                                    SingBoxVisualJsonHelper.withStringList(
                                                        rule,
                                                        fieldKey,
                                                        values.filterNot { it == entry },
                                                    )
                                                }
                                            },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val activeField = addingField
    OverlayDialog(
        show = activeField != null,
        title = activeField?.let { localRuleFieldTitle(it) }.orEmpty(),
        onDismissRequest = { addingField = null },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassTextField(
                colors = dialogTextFieldColors(),
                value = newEntryText,
                onValueChange = { newEntryText = it },
                label = stringResource(Res.string.visual_rule_entry_hint),
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 5,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppDialogButton(
                    text = stringResource(Res.string.common_cancel),
                    onClick = { addingField = null },
                    modifier = Modifier.weight(1f),
                )
                AppDialogButton(
                    text = stringResource(Res.string.common_add),
                    enabled = newEntryText.isNotBlank(),
                    role = DialogActionRole.Primary,
                    onClick = {
                        val field = activeField ?: return@AppDialogButton
                        val added = newEntryText.lines().map(String::trim).filter(String::isNotEmpty)
                        val existing = SingBoxVisualJsonHelper.readStringList(firstRule, field)
                        updateFirstRule { rule ->
                            SingBoxVisualJsonHelper.withStringList(rule, field, existing + added)
                        }
                        addingField = null
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun FullConfigVisualEditor(
    root: JsonObject,
    editable: Boolean,
    onRootChange: (JsonObject) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (root.isEmpty()) {
            AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                Text(
                    text = stringResource(Res.string.visual_empty_list),
                    fontSize = 13.sp,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
            return@Column
        }
        root.entries.forEach { (key, value) ->
            var expanded by remember(key) { mutableStateOf(false) }
            val countLabel = when (value) {
                is JsonArray -> stringResource(Res.string.visual_item_count, value.size)
                is JsonObject -> stringResource(Res.string.visual_field_count, value.size)
                else -> value.toString().trim('"')
            }
            AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = key,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = countLabel,
                            fontSize = 12.sp,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = if (expanded) MiuixIcons.Symbol.ExpandLess.toImageVector() else MiuixIcons.Symbol.ExpandMore1.toImageVector(),
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (expanded) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                    when (value) {
                        is JsonObject -> KeyValueObjectFields(
                            obj = value,
                            editable = editable,
                            onChange = { next ->
                                val map = root.toMutableMap()
                                map[key] = next
                                onRootChange(JsonObject(map))
                            },
                        )

                        is JsonArray -> ObjectArrayInlineList(
                            items = value.toList(),
                            editable = editable,
                            onItemsChange = { next ->
                                val map = root.toMutableMap()
                                map[key] = JsonArray(next)
                                onRootChange(JsonObject(map))
                            },
                        )

                        else -> VisualEditableTextRow(
                            label = key,
                            value = (value as? JsonPrimitive)?.contentOrNull.orEmpty(),
                            placeholder = "",
                            editable = editable,
                            onSave = { next ->
                                val map = root.toMutableMap()
                                map[key] = SingBoxVisualJsonHelper.parseScalar(next, value)
                                onRootChange(JsonObject(map))
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ObjectArraySectionBlock(
    title: String,
    items: List<JsonElement>,
    editable: Boolean,
    newItemTemplate: () -> JsonObject,
    onItemsChange: (List<JsonElement>) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurfaceVariantSummary,
            )
            if (editable) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(colorScheme.primary.copy(alpha = 0.12f))
                        .clickable { onItemsChange(items + newItemTemplate()) }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Add.toImageVector(),
                        contentDescription = null,
                        tint = colorScheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(Res.string.common_add),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.primary,
                    )
                }
            }
        }

        if (items.isEmpty()) {
            AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                Text(
                    text = stringResource(Res.string.visual_empty_list),
                    fontSize = 13.sp,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        } else {
            ObjectArrayInlineList(
                items = items,
                editable = editable,
                onItemsChange = onItemsChange,
            )
        }
    }
}

@Composable
private fun ObjectArrayInlineList(
    items: List<JsonElement>,
    editable: Boolean,
    onItemsChange: (List<JsonElement>) -> Unit,
) {
    var editingIndex by remember { mutableStateOf<Int?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { index, element ->
            val obj = element as? JsonObject
            val primaryLabel = obj?.let { itemPrimaryTitle(it, index) } ?: element.toString().trim('"')
            val typeTag = obj?.get("type").let(SingBoxVisualJsonHelper::stringOrNull)
                ?: obj?.get("action").let(SingBoxVisualJsonHelper::stringOrNull)
            val subtitle = obj?.let { itemSubtitle(it) }.orEmpty()

            AppContentCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(14.dp),
                onClick = if (obj != null) { { editingIndex = index } } else null,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = primaryLabel,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (!typeTag.isNullOrBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(TelegramBadgeColors.Blue.copy(alpha = 0.13f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = typeTag,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace,
                                        color = TelegramBadgeColors.Blue,
                                    )
                                }
                            }
                        }
                        if (subtitle.isNotBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = subtitle,
                                fontSize = 12.sp,
                                color = colorScheme.onSurfaceVariantSummary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (editable) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (index > 0) {
                                SmallIconAction(MiuixIcons.Symbol.ExpandLess.toImageVector(), colorScheme.onSurfaceVariantSummary) {
                                    onItemsChange(SingBoxVisualJsonHelper.moveItem(items, index, index - 1))
                                }
                            }
                            if (index < items.lastIndex) {
                                SmallIconAction(MiuixIcons.Symbol.ExpandMore1.toImageVector(), colorScheme.onSurfaceVariantSummary) {
                                    onItemsChange(SingBoxVisualJsonHelper.moveItem(items, index, index + 1))
                                }
                            }
                            if (obj != null) {
                                SmallIconAction(MiuixIcons.Symbol.Edit.toImageVector(), colorScheme.primary) {
                                    editingIndex = index
                                }
                            }
                            SmallIconAction(MiuixIcons.Symbol.Delete.toImageVector(), TelegramBadgeColors.Red) {
                                onItemsChange(items.filterIndexed { i, _ -> i != index })
                            }
                        }
                    }
                }
            }
        }
    }

    val activeIndex = editingIndex
    val activeObj = activeIndex?.let { items.getOrNull(it) as? JsonObject }
    if (activeIndex != null && activeObj != null) {
        ObjectEditorDialog(
            title = itemPrimaryTitle(activeObj, activeIndex),
            initialObj = activeObj,
            editable = editable,
            onDismiss = { editingIndex = null },
            onSave = { updated ->
                val next = items.toMutableList()
                next[activeIndex] = updated
                onItemsChange(next)
                editingIndex = null
            },
        )
    }
}

@Composable
private fun ObjectEditorDialog(
    title: String,
    initialObj: JsonObject,
    editable: Boolean,
    onDismiss: () -> Unit,
    onSave: (JsonObject) -> Unit,
) {
    var draft by remember(initialObj) { mutableStateOf(initialObj) }
    var newKey by remember { mutableStateOf("") }
    var newVal by remember { mutableStateOf("") }

    OverlayDialog(
        show = true,
        title = title,
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            KeyValueObjectFields(
                obj = draft,
                editable = editable,
                onChange = { draft = it },
            )
            if (editable) {
                HorizontalDivider()
                Text(
                    text = stringResource(Res.string.visual_add_field),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassTextField(
                        colors = dialogTextFieldColors(),
                        value = newKey,
                        onValueChange = { newKey = it },
                        label = stringResource(Res.string.visual_field_key),
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                    GlassTextField(
                        colors = dialogTextFieldColors(),
                        value = newVal,
                        onValueChange = { newVal = it },
                        label = stringResource(Res.string.visual_field_value),
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                    )
                }
                if (newKey.isNotBlank()) {
                    AppDialogButton(
                        text = stringResource(Res.string.visual_add_field_confirm),
                        onClick = {
                            val map = draft.toMutableMap()
                            map[newKey.trim()] = SingBoxVisualJsonHelper.parseScalar(newVal, null)
                            draft = JsonObject(map)
                            newKey = ""
                            newVal = ""
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AppDialogButton(
                    text = stringResource(Res.string.common_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                if (editable) {
                    AppDialogButton(
                        text = stringResource(Res.string.save_text),
                        role = DialogActionRole.Primary,
                        onClick = { onSave(draft) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyValueObjectCard(
    title: String,
    obj: JsonObject,
    editable: Boolean,
    onChange: (JsonObject) -> Unit,
) {
    AppContentCard(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
        VisualSectionLabel(title)
        Spacer(Modifier.height(10.dp))
        KeyValueObjectFields(obj = obj, editable = editable, onChange = onChange)
    }
}

@Composable
private fun KeyValueObjectFields(
    obj: JsonObject,
    editable: Boolean,
    onChange: (JsonObject) -> Unit,
) {
    if (obj.isEmpty()) {
        Text(
            text = stringResource(Res.string.visual_empty_list),
            fontSize = 12.sp,
            color = colorScheme.onSurfaceVariantSummary,
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        obj.entries.forEach { (key, elem) ->
            when {
                elem is JsonPrimitive && elem.booleanOrNull != null -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = key,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            color = colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        val current = elem.booleanOrNull ?: false
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (current) TelegramBadgeColors.Green.copy(alpha = 0.16f)
                                    else colorScheme.secondaryContainer
                                )
                                .clickable(enabled = editable) {
                                    onChange(SingBoxVisualJsonHelper.withBoolean(obj, key, !current))
                                }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = if (current) "true" else "false",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = FontFamily.Monospace,
                                color = if (current) TelegramBadgeColors.Green else colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }

                elem is JsonPrimitive -> {
                    VisualEditableTextRow(
                        label = key,
                        value = elem.contentOrNull.orEmpty(),
                        placeholder = "",
                        editable = editable,
                        onSave = { next ->
                            val map = obj.toMutableMap()
                            if (next.isBlank()) map.remove(key)
                            else map[key] = SingBoxVisualJsonHelper.parseScalar(next, elem)
                            onChange(JsonObject(map))
                        },
                    )
                }

                elem is JsonArray && elem.all { it is JsonPrimitive } -> {
                    val joined = elem.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.joinToString(", ")
                    VisualEditableTextRow(
                        label = key,
                        value = joined,
                        placeholder = "a, b, c",
                        editable = editable,
                        onSave = { next ->
                            val parts = next.split(",", "\n").map(String::trim).filter(String::isNotEmpty)
                            onChange(SingBoxVisualJsonHelper.withStringList(obj, key, parts))
                        },
                    )
                }

                else -> {
                    val summary = when (elem) {
                        is JsonArray -> "[${elem.size} items]"
                        is JsonObject -> "{${elem.size} fields}"
                        is JsonNull -> "null"
                        else -> elem.toString()
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colorScheme.secondaryContainer.copy(alpha = 0.5f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = key,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = summary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VisualEditableTextRow(
    label: String,
    value: String,
    placeholder: String,
    editable: Boolean,
    onSave: (String) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    var draft by remember(value) { mutableStateOf(value) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colorScheme.secondaryContainer.copy(alpha = 0.55f))
            .clickable(enabled = editable) {
                draft = value
                editing = true
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value.ifBlank { placeholder.ifBlank { "-" } },
                fontSize = 14.sp,
                fontFamily = FontFamily.Monospace,
                color = if (value.isBlank()) colorScheme.onSurfaceVariantSummary else colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (editable) {
            Icon(
                imageVector = MiuixIcons.Symbol.Edit.toImageVector(),
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
        }
    }

    OverlayDialog(
        show = editing,
        title = label,
        onDismissRequest = { editing = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassTextField(
                colors = dialogTextFieldColors(),
                value = draft,
                onValueChange = { draft = it },
                label = placeholder.ifBlank { label },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppDialogButton(
                    text = stringResource(Res.string.common_cancel),
                    onClick = { editing = false },
                    modifier = Modifier.weight(1f),
                )
                AppDialogButton(
                    text = stringResource(Res.string.common_confirm),
                    role = DialogActionRole.Primary,
                    onClick = {
                        onSave(draft)
                        editing = false
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun VisualOptionChips(
    options: List<String>,
    selected: String,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (isSelected) colorScheme.primary.copy(alpha = 0.16f)
                        else colorScheme.secondaryContainer
                    )
                    .border(
                        width = if (isSelected) 1.dp else 0.dp,
                        color = if (isSelected) colorScheme.primary else Color.Transparent,
                        shape = RoundedCornerShape(10.dp),
                    )
                    .clickable(enabled = enabled) { onSelect(option) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(
                    text = option,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                    color = if (isSelected) colorScheme.primary else colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun VisualGroupHeader(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun VisualSectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = colorScheme.onSurface,
    )
}

@Composable
private fun SmallIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(17.dp),
        )
    }
}

internal fun itemPrimaryTitle(obj: JsonObject, index: Int): String {
    val tag = SingBoxVisualJsonHelper.displayTextOrNull(obj["tag"])
    if (!tag.isNullOrBlank()) return tag
    val outbound = SingBoxVisualJsonHelper.displayTextOrNull(obj["outbound"])
    val server = SingBoxVisualJsonHelper.displayTextOrNull(obj["server"])
    val action = SingBoxVisualJsonHelper.displayTextOrNull(obj["action"])
    return when {
        !outbound.isNullOrBlank() -> "→ $outbound"
        !server.isNullOrBlank() -> "→ $server"
        !action.isNullOrBlank() -> "#${index + 1} $action"
        else -> "#${index + 1}"
    }
}

internal fun itemSubtitle(obj: JsonObject): String {
    val parts = buildList {
        SingBoxVisualJsonHelper.stringOrNull(obj["server"])?.let { s ->
            val port = SingBoxVisualJsonHelper.stringOrNull(obj["server_port"])
            add(if (port != null) "$s:$port" else s)
        }
        SingBoxVisualJsonHelper.stringOrNull(obj["listen"])?.let { l ->
            val port = SingBoxVisualJsonHelper.stringOrNull(obj["listen_port"])
            add(if (port != null) "$l:$port" else l)
        }
        SingBoxVisualJsonHelper.displayTextOrNull(obj["url"])?.let(::add)
        SingBoxVisualJsonHelper.displayTextOrNull(obj["path"])?.let(::add)
        SingBoxVisualJsonHelper.stringOrNull(obj["detour"])?.let { add("detour: $it") }
        SingBoxVisualJsonHelper.stringOrNull(obj["clash_mode"])?.let { add("mode: $it") }
        (obj["rule_set"] as? JsonArray)?.let { arr ->
            if (arr.isNotEmpty()) add("rule_set: ${arr.joinToString(",") { it.toString().trim('"') }}")
        }
        (obj["rule_set"] as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)?.let {
            add("rule_set: $it")
        }
        (obj["domain_suffix"] as? JsonArray)?.let { arr ->
            if (arr.isNotEmpty()) add("domain_suffix(${arr.size})")
        }
        (obj["outbounds"] as? JsonArray)?.let { arr ->
            if (arr.isNotEmpty()) add("${arr.size} outbounds")
        }
    }
    if (parts.isNotEmpty()) return parts.joinToString(" · ")
    return obj.keys.take(4).joinToString(", ")
}

@Composable
private fun localRuleFieldTitle(fieldKey: String): String = when (fieldKey) {
    "domain_suffix" -> stringResource(Res.string.visual_rule_domain_suffix)
    "domain" -> stringResource(Res.string.visual_rule_domain)
    "domain_keyword" -> stringResource(Res.string.visual_rule_domain_keyword)
    "ip_cidr" -> stringResource(Res.string.visual_rule_ip_cidr)
    "package_name" -> stringResource(Res.string.visual_rule_package_name)
    "process_name" -> stringResource(Res.string.visual_rule_process_name)
    else -> fieldKey
}
