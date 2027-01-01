package com.sukisu.ultra.ui.screen.safemoderescue

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.screen.rescue.RescueHighlightKey
import com.sukisu.ultra.ui.screen.rescue.RescueIllustrationPalette
import com.sukisu.ultra.ui.screen.rescue.RescuePhoneIllustration
import com.sukisu.ultra.ui.screen.rescue.RescueScreenEmblem

/**
 * 安全模式（救砖）说明页的顶部示意图。
 *
 * 与 fastbootd 救援说明页共用同一套手机+侧键构图：这次高亮音量减键，
 * 屏幕中央换成带对勾的盾牌和“安全模式”胶囊标签。
 */
@Composable
internal fun SafeModeRescueIllustration(
    palette: RescueIllustrationPalette,
    modifier: Modifier = Modifier,
) {
    RescuePhoneIllustration(
        palette = palette,
        highlight = RescueHighlightKey.VolumeDown,
        emblem = RescueScreenEmblem.Shield,
        pressLabel = stringResource(R.string.safe_mode_rescue_diagram_press),
        resultLabel = stringResource(R.string.safe_mode_rescue_diagram_result),
        screenLabel = stringResource(R.string.safe_mode_rescue_diagram_screen),
        otherVolumeLabel = stringResource(R.string.safe_mode_rescue_diagram_volume_up),
        powerLabel = stringResource(R.string.safe_mode_rescue_diagram_power),
        description = stringResource(R.string.safe_mode_rescue_illustration_desc),
        modifier = modifier,
    )
}
