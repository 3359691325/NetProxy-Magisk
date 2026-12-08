package com.fanjv.netproxy.core.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Icon

/** Telegram / iOS 风格彩色圆角图标徽章色板。 */
internal object TelegramBadgeColors {
    val Blue = Color(0xFF2B95FF)
    val Cyan = Color(0xFF14B8C4)
    val Green = Color(0xFF34C759)
    val Orange = Color(0xFFFF9500)
    val Purple = Color(0xFFA855F7)
    val Indigo = Color(0xFF5856D6)
    val Red = Color(0xFFFF3B5C)
    val Teal = Color(0xFF2AA7DF)
    val Pink = Color(0xFFEC4899)
}

/** 仿 Telegram / Nekogram 设置项的彩色圆角图标徽章。 */
@Composable
internal fun TelegramIconBadge(
    imageVector: ImageVector,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
    iconSize: Dp = 19.dp,
) {
    val darker = Color(
        red = (backgroundColor.red * 0.86f).coerceIn(0f, 1f),
        green = (backgroundColor.green * 0.86f).coerceIn(0f, 1f),
        blue = (backgroundColor.blue * 0.92f).coerceIn(0f, 1f),
        alpha = 1f,
    )
    Box(
        modifier = modifier
            .padding(end = 8.dp)
            .size(size)
            .clip(RoundedCornerShape(11.dp))
            .background(Brush.verticalGradient(listOf(backgroundColor, darker))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(iconSize),
        )
    }
}
