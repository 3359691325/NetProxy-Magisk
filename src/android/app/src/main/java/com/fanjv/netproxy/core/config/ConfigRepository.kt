package com.fanjv.netproxy.core.config

import com.fanjv.netproxy.core.api.ModuleApiClient
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

internal data class RemoteRuleUpdateResult(
    val total: Int,
    val updated: Int,
    val failed: Int,
)

/** 模块与 sing-box 配置的事务读取、校验和写入入口。 */
internal class ConfigRepository(
    private val client: ModuleApiClient,
    private val awaitPendingWrites: suspend (String) -> Unit = {}
) {
    suspend fun listDocuments(): List<ManagedConfigDocument> =
        client.read("/configs")

    private fun configPath(target: String) = "/configs/" + java.net.URLEncoder.encode(target, "UTF-8").replace("+", "%20")

    suspend fun read(target: String): String =
        readSnapshot(target).content

    suspend fun readSnapshot(target: String): ConfigSnapshot {
        awaitPendingWrites(target)
        return client.read(configPath(target))
    }

    suspend fun apply(target: String, content: String, revision: String): String =
        client.put(configPath(target), buildJsonObject { put("content", content); put("revision", revision) }).data.jsonObject["revision"]?.jsonPrimitive?.content
            ?: error("模块没有返回配置版本")

    suspend fun check() {
        client.post("/service/check")
    }

    suspend fun validate(target: String, content: String, revision: String) {
        client.post(configPath(target) + "/validate", buildJsonObject { put("content", content); put("revision", revision) },
            mutation = false)
    }

    suspend fun ebpfStatus(mode: String = "configured"): String =
        client.post("/diagnostics/ebpf", buildJsonObject { put("mode", mode) }).data.jsonObject["content"]
            ?.jsonPrimitive?.content
            ?: error("模块没有返回 eBPF 诊断结果")

    suspend fun remoteRulesLastUpdated(): String? {
        val items = client.get("/rules/remote").data.jsonObject["items"]?.jsonArray ?: return null
        val latest = items.mapNotNull { element ->
            val raw = element.jsonObject["modified_at"]?.jsonPrimitive?.content.orEmpty()
            if (raw.isBlank()) null else runCatching { Instant.parse(raw) }.getOrNull()
        }.maxOrNull() ?: return null
        return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault())
            .format(latest)
    }

    suspend fun updateRemoteRules(): RemoteRuleUpdateResult {
        val data = client.post("/rules/remote/update").data.jsonObject
        return RemoteRuleUpdateResult(
            total = data["total"]?.jsonPrimitive?.intOrNull ?: 0,
            updated = data["updated"]?.jsonPrimitive?.intOrNull ?: 0,
            failed = data["failed"]?.jsonPrimitive?.intOrNull ?: 0,
        )
    }

    suspend fun savedWifiNetworks(): List<String> =
        client.json.decodeFromJsonElement(client.get("/network/wifi").data.jsonObject.getValue("ssids"))
}
