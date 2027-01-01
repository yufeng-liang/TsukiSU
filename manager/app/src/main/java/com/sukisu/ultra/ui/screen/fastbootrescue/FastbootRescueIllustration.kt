package com.sukisu.ultra.ui.screen.fastbootrescue

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.screen.rescue.RescueHighlightKey
import com.sukisu.ultra.ui.screen.rescue.RescueIllustrationPalette
import com.sukisu.ultra.ui.screen.rescue.RescuePhoneIllustration
import com.sukisu.ultra.ui.screen.rescue.RescueScreenEmblem

/**
 * fastbootd 救援说明页的顶部示意图。
 *
 * 复用共享的手机+侧键构图，高亮音量上键、屏幕展示 fastbootd 标签，
 * 绘制逻辑与安全模式说明页共用，避免两页各自维护一份后出现视觉漂移。
 */
@Composable
internal fun FastbootRescueIllustration(
    palette: RescueIllustrationPalette,
    modifier: Modifier = Modifier,
) {
    RescuePhoneIllustration(
        palette = palette,
        highlight = RescueHighlightKey.VolumeUp,
        emblem = RescueScreenEmblem.Power,
        pressLabel = stringResource(R.string.fastboot_rescue_diagram_press),
        resultLabel = stringResource(R.string.fastboot_rescue_diagram_result),
        screenLabel = stringResource(R.string.fastboot_rescue_diagram_screen),
        otherVolumeLabel = stringResource(R.string.fastboot_rescue_diagram_volume_down),
        powerLabel = stringResource(R.string.fastboot_rescue_diagram_power),
        description = stringResource(R.string.fastboot_rescue_illustration_desc),
        modifier = modifier,
    )
}
