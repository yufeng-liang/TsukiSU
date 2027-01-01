package com.sukisu.ultra.ui.component

import top.yukonga.miuix.kmp.squircle.squircleClip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.theme.isInDarkTheme

/**
 * 「模块生态版」徽标：小圆角标签，标识此定制构建带自定义模块仓库源与备份能力。
 *
 * Material 下取主题的 onPrimary 底 + primary 字，和主页状态卡里的 LKM 徽标（工作模式标签）同色；
 * Miuix 没有对应语义槽，固定成功绿 #36D167 底：浅色模式配白字（与主页 LKM 徽标一致），
 * 深色模式保留墨绿字 #04240D，深浅主题下都清晰可辨。
 * BasicText 而非主题 Text：这个组件要同时活在两套主题里；文字样式不依赖主题。
 * 关掉 includeFontPadding 并显式给 lineHeight，否则字体内建的上半留白会让
 * 圆角胶囊里文字偏下、上下留白不对称。
 */
@Composable
fun ModuleEcoBadge(modifier: Modifier = Modifier) {
    val material = LocalUiMode.current == UiMode.Material
    val containerColor = if (material) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        Color(0xFF36D167)
    }
    val contentColor = when {
        material -> MaterialTheme.colorScheme.primary
        isInDarkTheme() -> Color(0xFF04240D)
        else -> Color.White
    }
    BasicText(
        text = stringResource(R.string.module_eco_badge),
        modifier = modifier
            .squircleClip(8.dp)
            .background(containerColor)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        style = TextStyle(
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Medium,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            color = contentColor,
        ),
    )
}
