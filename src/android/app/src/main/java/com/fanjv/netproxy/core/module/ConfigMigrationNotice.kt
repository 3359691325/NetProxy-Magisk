package com.fanjv.netproxy.core.module

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class ConfigMigrationChange(
    val file: String,
    val field: String,
    val action: String,
    @SerialName("old_value") val oldValue: String = "",
    @SerialName("new_value") val newValue: String = "",
    val reason: String,
)

@Serializable
internal data class ConfigMigrationNotice(
    @SerialName("from_version") val fromVersion: String = "",
    @SerialName("to_version") val toVersion: String = "",
    @SerialName("migrated_at") val migratedAt: String = "",
    val changes: List<ConfigMigrationChange> = emptyList(),
)

@Serializable
internal data class ConfigMigrationNoticeEnvelope(
    val pending: Boolean = false,
    val notice: ConfigMigrationNotice? = null,
)
