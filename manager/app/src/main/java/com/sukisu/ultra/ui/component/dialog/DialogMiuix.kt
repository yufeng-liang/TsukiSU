package com.sukisu.ultra.ui.component.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.sukisu.ultra.R
import com.sukisu.ultra.data.registry.RegistryUrls
import com.sukisu.ultra.ui.component.markdown.MarkdownContent
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.LocalDismissState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.sukisu.ultra.ui.component.miuix.LocalGlassBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.glassDialogSurface
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import com.sukisu.ultra.ui.component.miuix.GlassDialogButtonOrFallback
import com.sukisu.ultra.ui.util.stableSystemBars

/**
 * Miuix 弹窗的水平留白约定（改弹窗时先看这里，别再多加一层）：
 *
 * 1. [OverlayDialog] 自带 `insideMargin = DpSize(24.dp, 24.dp)`，标题、正文、按钮都已经
 *    被它往里推了 24dp；加上外面的 12dp 悬浮外边距，内容离屏幕边缘就是 36dp。
 * 2. 所以**内容里不要再写 `padding(horizontal = 24.dp)`**，否则 12+24+24 = 60dp，
 *    弹窗会比其他弹窗窄一圈（NyaZygisk 推荐弹窗、SuSFS 配置弹窗都踩过这个坑）。
 * 3. 需要「整行可点」的列表弹窗（复选框/单选框/开关行）反过来用
 *    `insideMargin = DpSize(0.dp, 24.dp)`，让行贴到弹窗内边缘，行自己带 16dp 内边距；
 *    这时标题由 [OverlayDialog] 居中绘制，不受影响。
 */
@Composable
fun LoadingDialogMiuix(
    showDialog: MutableState<Boolean>,
) {
    OverlayDialog(
        show = showDialog.value,
        surface = miuixGlassDialogSurface(),
        motion = miuixGlassDialogMotion(),
        content = {
            // Consume the back gesture before the dialog's own handler
            val navEventState = rememberNavigationEventState(NavigationEventInfo.None)
            NavigationBackHandler(
                state = navEventState,
                isBackEnabled = true,
                onBackCompleted = { },
            )
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Start,
                ) {
                    InfiniteProgressIndicator(
                        color = MiuixTheme.colorScheme.onBackground
                    )
                    Text(
                        modifier = Modifier.padding(start = 12.dp),
                        text = stringResource(R.string.processing),
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    )
}

@Composable
fun ConfirmDialogMiuix(
    visuals: ConfirmDialogVisuals,
    confirm: () -> Unit,
    dismiss: () -> Unit,
    showDialog: MutableState<Boolean>
) {
    // 手机竖屏下 OverlayDialog 只给底部留了 outsideMargin，长内容会把整个弹窗顶到状态栏。
    // 这里给弹窗一个最大高度（窗口高度的 80%），超出部分由正文自己滚动，顶部始终留出余量。
    val maxDialogHeight = LocalWindowInfo.current.containerDpSize.height * 0.8f
    OverlayDialog(
        show = showDialog.value,
        modifier = Modifier
            .windowInsetsPadding(WindowInsets.stableSystemBars.only(WindowInsetsSides.Top))
            .heightIn(max = maxDialogHeight),
        title = visuals.title,
        surface = miuixGlassDialogSurface(),
        motion = miuixGlassDialogMotion(),
        onDismissRequest = {
            dismiss()
            showDialog.value = false
        },
        content = {
            if (visuals.isLoading) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    InfiniteProgressIndicator(color = MiuixTheme.colorScheme.onBackground)
                }
            } else {
                Layout(
                    content = {
                        val dismissState = LocalDismissState.current
                        visuals.content?.let { content ->
                            when {
                                // Registry content (and any HTML, which only comes from the registry) is rendered locked down.
                            visuals.isRestricted || visuals.isHtml -> MarkdownContent(
                                content = content,
                                isMarkdown = !visuals.isHtml,
                                restrictedBaseUrl = if (visuals.isRestricted) RegistryUrls.DEFAULT_BASE_URL else null,
                            )
                            visuals.isMarkdown -> MarkdownContent(content = content, isMarkdown = true)
                            else -> Text(text = content)
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.padding(top = 12.dp)
                        ) {
                            GlassDialogButtonOrFallback(
                                text = visuals.dismiss ?: stringResource(id = android.R.string.cancel),
                                onClick = {
                                    dismiss()
                                    // 玻璃对话框可能没有关闭动画状态，兜底直接收起
                                    if (dismissState != null) dismissState.invoke() else showDialog.value = false
                                },
                                modifier = Modifier.weight(1f),
                                role = GlassDialogButtonRole.Normal,
                            )
                            Spacer(Modifier.width(20.dp))
                            GlassDialogButtonOrFallback(
                                text = visuals.confirm ?: stringResource(id = android.R.string.ok),
                                onClick = {
                                    confirm()
                                    if (dismissState != null) dismissState.invoke() else showDialog.value = false
                                },
                                modifier = Modifier.weight(1f),
                                role = if (visuals.isDestructive) {
                                    // 删除 / 卸载 / 清空类确认：危险动作使用 Destructive 配色
                                    GlassDialogButtonRole.Destructive
                                } else {
                                    GlassDialogButtonRole.Primary
                                },
                            )
                        }
                    }
                ) { measurables, constraints ->
                    if (measurables.size != 2) {
                        val button = measurables[0].measure(constraints)
                        layout(constraints.maxWidth, button.height) {
                            button.place(0, 0)
                        }
                    } else {
                        val button = measurables[1].measure(constraints)
                        val lazyList = measurables[0].measure(constraints.copy(maxHeight = constraints.maxHeight - button.height))
                        layout(constraints.maxWidth, lazyList.height + button.height) {
                            lazyList.place(0, 0)
                            button.place(0, lazyList.height)
                        }
                    }
                }
            }
        }
    )
}
