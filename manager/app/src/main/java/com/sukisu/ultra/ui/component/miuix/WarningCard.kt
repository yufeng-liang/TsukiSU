package com.sukisu.ultra.ui.component.miuix

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.ui.component.WarningLevel
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import com.sukisu.ultra.ui.theme.miuixWarningContainer
import com.sukisu.ultra.ui.theme.miuixWarningContent
import com.sukisu.ultra.ui.util.oneShotSource
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

@Composable
fun WarningCard(
    message: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    icon: Painter? = null,
    level: WarningLevel = WarningLevel.Error,
    onClick: (() -> Unit)? = null,
    oneShotRoute: NavKey? = null,
    oneShotKey: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val container = backgroundAwareColor(level.containerColor())
    val cardModifier = Modifier.oneShotSource(
        route = oneShotRoute,
        containerColor = container,
        cornerRadius = CardDefaults.CornerRadius,
        sourceKey = oneShotKey,
    )
    AppCard(
        modifier = modifier.then(cardModifier),
        onClick = { onClick?.invoke() },
        colors = CardDefaults.defaultColors(
            color = container,
            contentColor = level.contentColor(),
        ),
        showIndication = onClick != null,
        pressFeedbackType = PressFeedbackType.Sink
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f, fill = false),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    Icon(
                        painter = icon,
                        contentDescription = null,
                        tint = level.contentColor(),
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .size(20.dp),
                    )
                }
                Column {
                    if (title != null) {
                        Text(
                            text = title,
                            fontSize = 16.sp,
                            fontWeight = FontWeight(550)
                        )
                    }
                    Text(
                        text = message,
                        fontSize = 14.sp,
                        color = level.contentColor()
                    )
                }
            }
            action?.invoke()
        }
    }
}

@Composable
private fun WarningLevel.containerColor(): Color = when (this) {
    WarningLevel.Error -> colorScheme.errorContainer
    WarningLevel.Notice -> miuixWarningContainer()
}

@Composable
private fun WarningLevel.contentColor(): Color = when (this) {
    // 错误文案统一用 error 红：onErrorContainer 在浅色主题下偏黑，和普通正文混在一起不醒目。
    WarningLevel.Error -> colorScheme.error
    WarningLevel.Notice -> miuixWarningContent()
}
