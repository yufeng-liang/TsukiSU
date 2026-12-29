package com.sukisu.ultra.ui.component.restoremode

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.data.backup.RestoreMode
import com.sukisu.ultra.ui.component.miuix.GlassDialogButtonOrFallback
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.RadioButtonLocation
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun RestoreModeDialogMiuix(
    show: Boolean,
    hasPartition: Boolean,
    onDismissRequest: () -> Unit,
    onConfirm: (RestoreMode) -> Unit,
) {
    // 默认兼容：它是「只加不删」的那一边，手滑点确认也不会删掉本机独有内容。
    // 用 remember 而不是 rememberSaveable：这张单每次都要重新问一遍，上次选了覆盖不等于这次也要。
    var selected by remember { mutableStateOf(RestoreMode.MERGE) }
    LaunchedEffect(show) {
        if (show) selected = RestoreMode.MERGE
    }
    val destructive = selected == RestoreMode.OVERWRITE

    MiuixAnimatedOverlayDialog(
        surface = miuixGlassDialogSurface(),
        motion = miuixGlassDialogMotion(),
        show = show,
        title = stringResource(R.string.backup_restore_mode_title),
        summary = stringResource(R.string.backup_restore_mode_intro),
        onDismissRequest = onDismissRequest,
        insideMargin = DpSize(0.dp, 24.dp),
        content = { onDismissRequest, dismissAfter ->
            Column(modifier = Modifier.heightIn(max = 520.dp)) {
                RestoreMode.entries.forEach { mode ->
                    RadioButtonPreference(
                        title = stringResource(mode.titleRes()),
                        summary = stringResource(mode.descRes()),
                        insideMargin = PaddingValues(horizontal = 30.dp, vertical = 14.dp),
                        radioButtonLocation = RadioButtonLocation.End,
                        selected = selected == mode,
                        onClick = { selected = mode },
                    )
                }
                if (hasPartition) {
                    // 混选时这句必须在：否则用户会以为选了覆盖连分区也要「先删再刷」。
                    Text(
                        text = stringResource(R.string.backup_restore_mode_partition_note),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 30.dp, vertical = 8.dp),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    GlassDialogButtonOrFallback(
                        onClick = onDismissRequest,
                        text = stringResource(android.R.string.cancel),
                        modifier = Modifier.weight(1f),
                        role = GlassDialogButtonRole.Normal,
                    )
                    Spacer(Modifier.width(20.dp))
                    GlassDialogButtonOrFallback(
                        onClick = { dismissAfter { onConfirm(selected) } },
                        text = stringResource(R.string.backup_restore),
                        modifier = Modifier.weight(1f),
                        // 覆盖会删本机独有的东西：按钮变红，和取消拉开距离。
                        role = if (destructive) {
                            GlassDialogButtonRole.Destructive
                        } else {
                            GlassDialogButtonRole.Primary
                        },
                    )
                }
            }
        },
    )
}
