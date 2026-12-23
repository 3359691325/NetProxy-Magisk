package com.fanjv.netproxy.feature.theme.presentation

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import com.fanjv.netproxy.core.ui.theme.AppThemeDefaults

enum class GlassBlurStyle {
    LIQUID,
    CRYSTAL,
    FROSTED,
    TINTED,
    OFF;

    companion object {
        fun fromName(name: String?): GlassBlurStyle =
            entries.firstOrNull { it.name == name } ?: LIQUID
    }
}

@Serializable
@Immutable
data class ThemeUiState(
    val miuixMonet: Boolean = AppThemeDefaults.miuixMonet,
    val keyColor: Int = AppThemeDefaults.keyColor,
    val colorStyle: String = AppThemeDefaults.paletteStyle.name,
    val colorSpec: String = AppThemeDefaults.colorSpec.name,
    val pageScale: Float = 1.0f,
    val glassBlurStyle: String = GlassBlurStyle.LIQUID.name,
    val glassBlurIntensity: Float = 1.0f,
)
