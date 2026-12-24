@file:Suppress("RETURN_VALUE_NOT_USED", "RETURN_VALUE_NOT_USED_COERCION")

package com.sukisu.ultra.ui.screen.upload

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import android.content.ClipData
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.GlassBarSurface
import com.sukisu.ultra.ui.component.rendered
import com.sukisu.ultra.ui.component.CoolapkUidState
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.miuixSuccessColor
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ai.api.UiSemanticColors
import com.sukisu.ultra.ui.util.BatchItemResult
import com.sukisu.ultra.ui.util.BatchLimits
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.component.TopBarVeil
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import com.sukisu.ultra.ui.component.miuix.appCardGlassRim
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import com.sukisu.ultra.ui.component.miuix.TopAppBar






import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.sukisu.ultra.ui.util.stableNavigationBars
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents

/**
 * Miuix 风格的上传表单：每个 zip 一张卡（包内只读信息 + 可覆盖文案 + 出处）、一个 UID、
 * 一句确认、一串整批共用的口令，最后才是提交。
 *
 * 所有「能不能提交」的判断都在 [ModuleUploadRules.canSubmit]，这里只把它的输入画出来。
 * 提交期间整页只读：上传可能持续几十秒，中途改字段会让屏幕上的表单与实际传上去的
 * 元数据对不上。
 */
@Composable
fun ModuleUploadFormMiuix(
    state: ModuleUploadFormState,
    limits: BatchLimits?,
    onBack: () -> Unit,
    onRemove: (String) -> Unit,
    /** 可覆盖的模块文案（名称 / 版本名 / 作者 / 描述）：改完只影响本次投稿。 */
    onNameChange: (String, String) -> Unit,
    onVersionChange: (String, String) -> Unit,
    onAuthorChange: (String, String) -> Unit,
    onDescriptionChange: (String, String) -> Unit,
    onSourceChange: (String, String) -> Unit,
    onApplySourceToAll: (String) -> Unit,
    onRepoChange: (String, String) -> Unit,
    onApplyRepoToAll: (String) -> Unit,
    onAuthorCoolapkChange: (String, String) -> Unit,
    onAuthorGithubChange: (String, String) -> Unit,
    onUidChange: (String) -> Unit,
    onRetryUid: () -> Unit,
    onSelectItem: (String) -> Unit,
    onPickMore: () -> Unit,
    onSignOut: () -> Unit,
    onSubmit: () -> Unit,
    /** 「取消本次上传」：取消还在飞的那一次提交（见 ViewModel.cancelSubmit）。 */
    onCancelSubmit: () -> Unit,
    /** 收录进度里「打开商店」的去处；由路由层给，表单自己不拼路由。 */
    onOpenStore: () -> Unit = {},
    /** 上传成功且结果弹窗已关闭：底部按钮改成「查看结果」，点了重新打开弹窗。 */
    outcomeDismissed: Boolean = false,
    onOpenOutcome: () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val scrollBehavior = MiuixScrollBehavior()
    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur)
    val barColor = if (backdrop != null) Color.Transparent else colorScheme.surface
    val limitProblem = ModuleUploadRules.limitProblem(
        count = state.items.size,
        sizes = state.items.map { it.sizeBytes },
        limits = limits,
    )
    val canSubmit = state.canSubmit(limits)
    val blockers = state.blockers(limits)
    val ownershipBlock = ModuleUploadRules.ownershipBlockReason(state.items)

    Scaffold(
        topBar = {
            // 悬浮/自定义背景下顶栏自身没有底色，必须套一层与 AppScaffold 相同的 veil；
            // 否则列表会从透明顶栏底下穿出来（标准样式看不出来，悬浮样式一眼穿帮）。
            TopBarVeil(colorScheme.surface) {
                BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
                    TopAppBar(
                        color = barColor,
                        title = stringResource(R.string.module_upload_form_title),
                        scrollBehavior = scrollBehavior,
                        navigationIcon = {
                            IconButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    onBack()
                                },
                            ) {
                                val layoutDirection = LocalLayoutDirection.current
                                Icon(
                                    modifier = Modifier.graphicsLayer {
                                        if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
                                    },
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                    contentDescription = stringResource(R.string.action_back),
                                    tint = colorScheme.onSurface,
                                )
                            }
                        },
                    )
                }
            }
        },
        // 提交按钮钉在底部：这一屏有四张卡，滚到底才能提交的旧做法让人白滚一趟。
        bottomBar = {
            SubmitBarMiuix(
                canSubmit = canSubmit,
                submitting = state.submitting,
                preparing = state.preparingSubmit,
                blockers = blockers,
                ownershipBlock = ownershipBlock,
                onSubmit = onSubmit,
                showResultAction = outcomeDismissed && state.outcome is UploadOutcome.Success,
                onOpenOutcome = onOpenOutcome,
                backdrop = backdrop,
            )
        },
        popupHost = { },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents
            .only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxHeight()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .padding(horizontal = 12.dp),
                contentPadding = innerPadding,
                overscrollEffect = null,
            ) {
                item {
                    BatchSummaryMiuix(
                        state = state,
                        canSubmit = canSubmit,
                    )
                }

                item {
                    // 墙：这一批每一枚一张 zip 图标卡，横向滑、点哪张编辑哪张。
                    // 只占一行高度 —— 十枚包也不会把表单撑成十几屏。
                    Column(modifier = Modifier.padding(top = 12.dp)) {
                        // 墙自身宽度固定，靠外层 Row 贴左摆 —— 与上方汇总卡同一左沿，不居中漂在页面中间。
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Start,
                        ) {
                            UploadZipWallMiuix(
                                items = state.items,
                                selectedPath = state.selectedPath,
                                enabled = !state.submitting,
                                onSelect = onSelectItem,
                                onPickMore = onPickMore,
                            )
                        }
                        val index = state.items.indexOfFirst { it.path == state.selectedPath }
                        if (state.items.size > 1) {
                            Text(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                                text = stringResource(
                                    R.string.module_upload_wall_editing,
                                    if (index >= 0) index + 1 else 1,
                                    state.items.size,
                                ),
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Start,
                            )
                        }
                    }
                }

                // 舞台上只有当前这一枚：改出处只可能改它，所以不给「应用到全部」以外的批处理动作。
                val current = state.items.firstOrNull { it.path == state.selectedPath }
                    ?: state.items.firstOrNull()
                if (current != null) {
                    item(key = "detail-" + current.path) {
                        UploadZipCardMiuix(
                            item = current,
                            itemCount = state.items.size,
                            enabled = !state.submitting,
                            onRemove = { onRemove(current.path) },
                            onNameChange = { onNameChange(current.path, it) },
                            onVersionChange = { onVersionChange(current.path, it) },
                            onAuthorChange = { onAuthorChange(current.path, it) },
                            onDescriptionChange = { onDescriptionChange(current.path, it) },
                            onSourceChange = { onSourceChange(current.path, it) },
                            onApplyToAll = { onApplySourceToAll(current.source) },
                            onRepoChange = { onRepoChange(current.path, it) },
                            onApplyRepoToAll = { onApplyRepoToAll(current.repoUrl) },
                            onAuthorCoolapkChange = { onAuthorCoolapkChange(current.path, it) },
                            onAuthorGithubChange = { onAuthorGithubChange(current.path, it) },
                        )
                    }
                }

                if (limitProblem != ModuleUploadRules.LimitProblem.NONE) {
                    item {
                        // 单枚 / 合计两档要把服务端自报的数字写进话术（§1.3），
                        // 不能只挂一句「超过上限」让用户自己猜差多少。
                        val limitText = when (limitProblem) {
                            ModuleUploadRules.LimitProblem.TOO_MANY -> stringResource(
                                R.string.module_upload_limit_too_many,
                                ModuleUploadRules.maxModules(limits),
                            )

                            ModuleUploadRules.LimitProblem.SINGLE_TOO_BIG -> stringResource(
                                R.string.module_upload_limit_single_too_big,
                                ModuleUploadRules.formatBytes(limits?.maxBytes ?: 0L),
                            )

                            ModuleUploadRules.LimitProblem.TOTAL_TOO_BIG -> stringResource(
                                R.string.module_upload_limit_total_too_big,
                                ModuleUploadRules.formatBytes(limits?.maxTotalBytes ?: 0L),
                            )

                            else -> stringResource(R.string.module_upload_limit_unknown)
                        }
                        Text(
                            modifier = Modifier.padding(top = 10.dp),
                            text = limitText,
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.error,
                        )
                    }
                }

                // 上传中 / 上传结果改为弹窗（见 ModuleUploadOutcomeDialog），不再挂在表单底部。

                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

/** 顶部汇总：几枚、多大 —— 一进屏就知道这一批装了什么，不用滚到底。能不能传由底部提交栏说。 */
@Composable
private fun BatchSummaryMiuix(
    state: ModuleUploadFormState,
    canSubmit: Boolean,
) {
    Card(
        modifier = Modifier
            .padding(top = 16.dp)
            .fillMaxWidth()
            .appCardGlassRim(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 图标块延用列表行卡片那套语言（圆角块 + 淡底色）：两屏之间不换视觉习惯。
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    modifier = Modifier.size(18.dp),
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.File),
                    contentDescription = null,
                    tint = colorScheme.onSecondaryContainer,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                // 数量与总量是同一条带格式的文案（不许新造字符串），整行按 16sp SemiBold 立起来。
                Text(
                    text = stringResource(
                        R.string.module_upload_summary_count,
                        state.items.size,
                        ModuleUploadRules.formatBytes(state.totalBytes),
                    ),
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.SemiBold,
                )
                // 这里原有一行 submitHint(...)，和底部常驻提交栏那行是同一句。提交栏钉在屏底、
                // 从不离开视野，顶部再复读一遍只是噪音 —— 「为什么还不能传」只在按钮旁边说一次。
            }
        }
    }
}

/** 底部常驻提交栏：按钮永远在手边，左边一句说清能不能传。 */
@Composable
private fun SubmitBarMiuix(
    canSubmit: Boolean,
    submitting: Boolean,
    preparing: Boolean,
    blockers: List<ModuleUploadRules.SubmitBlocker>,
    ownershipBlock: String,
    onSubmit: () -> Unit,
    showResultAction: Boolean,
    onOpenOutcome: () -> Unit,
    backdrop: Backdrop? = null,
) {
    val haptic = LocalHapticFeedback.current
    GlassBarSurface(backdrop = backdrop) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 底部导航栏 + 输入法：Scaffold 的 contentWindowInsets 只留了水平方向（内容
                // 要能顶到状态栏/导航栏下面去），所以这条钉底的栏得自己补系统留白。
                // union 而不是 add —— 键盘弹起时 IME 的高度已经把导航栏那截算进去了，
                // 两者相加会多留一条空白。不补 IME 的话，编辑出处那一栏时键盘正好压在
                // 提交按钮上，用户得先收起键盘才能点提交。
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = 10.dp,
                    bottom = 10.dp + WindowInsets.stableNavigationBars.union(WindowInsets.ime)
                        .asPaddingValues().calculateBottomPadding(),
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = submitHint(canSubmit, blockers, ownershipBlock, preparing = preparing),
                style = MiuixTheme.textStyles.footnote1,
                // 两道闸都算「现在不能传」，都用 error 色把原因顶出来：差 N 项与归属判决
                // 对用户是同一件事——按钮是灰的。但不给底色，这两句本来就够长。
                color = when {
                    canSubmit || showResultAction -> colorScheme.primary
                    // 归属判决与「还差 N 项」都是「现在传不了」，同一个观感；
                    // 「已上传 / 正在查 / 正在传」不是错误，走中性色。
                    ownershipBlock.isNotEmpty() ||
                        ModuleUploadRules.hasActionableBlocker(blockers) -> colorScheme.error

                    else -> colorScheme.onSurfaceVariantSummary
                },
                // 长文案最多两行：宁可截断，也不能把提交按钮挤出屏幕。
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Button(
                modifier = Modifier.height(48.dp),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    if (showResultAction) onOpenOutcome() else onSubmit()
                },
                enabled = if (showResultAction) true else canSubmit,
                cornerRadius = 12.dp,
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                when {
                    submitting || preparing -> CircularProgressIndicator(
                        progress = null,
                        size = 18.dp,
                        strokeWidth = 2.dp,
                    )

                    showResultAction -> Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                        contentDescription = null,
                        modifier = Modifier.padding(end = 6.dp),
                    )

                    else -> Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.UploadCloud),
                        contentDescription = null,
                        modifier = Modifier.padding(end = 6.dp),
                    )
                }
                Text(
                    text = stringResource(
                        if (showResultAction) {
                            R.string.module_upload_view_result
                        } else {
                            R.string.module_upload_submit
                        },
                    ),
                )
            }
        }
    }
}

/**
 * 批量提交的逐枚结果明细：汇总「成功 N · 失败 M」，下面逐条列出失败项与本地化原因。
 * 与 Material 版同一套信息，只换 Miuix 控件。
 */
@Composable
internal fun BatchResultItemsMiuix(items: List<BatchItemResult>) {
    if (items.isEmpty()) return
    val successCount = items.count { it.success }
    val failedItems = items.filter { !it.success }
    Column(
        modifier = Modifier.padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(
                R.string.module_upload_partial_summary,
                successCount,
                failedItems.size,
            ),
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            color = colorScheme.onSurface,
        )
        failedItems.forEach { entry ->
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(18.dp),
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Error1),
                    contentDescription = null,
                    tint = colorScheme.error,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = entry.name.ifBlank { entry.id },
                        style = MiuixTheme.textStyles.body2,
                    )
                    if (!entry.reason.isBlank()) {
                        Text(
                            text = entry.reason.rendered(),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UploadZipCardMiuix(
    item: UploadZip,
    itemCount: Int,
    enabled: Boolean,
    onRemove: () -> Unit,
    onNameChange: (String) -> Unit,
    onVersionChange: (String) -> Unit,
    onAuthorChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onSourceChange: (String) -> Unit,
    onRepoChange: (String) -> Unit,
    onApplyToAll: () -> Unit,
    onApplyRepoToAll: () -> Unit,
    onAuthorCoolapkChange: (String) -> Unit,
    onAuthorGithubChange: (String) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val problem = ModuleUploadRules.sourceProblem(item.source)
    val repoProblem = ModuleUploadRules.repoProblem(item.repoUrl)
    val authorCoolapkProblem = ModuleUploadRules.authorCoolapkProblem(item.authorCoolapkUrl)
    val authorGithubProblem = ModuleUploadRules.authorGithubProblem(item.authorGithubUrl)
    Card(
        modifier = Modifier
            .padding(top = 20.dp)
            .fillMaxWidth()
            .appCardGlassRim(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // 包名一行作主（titleSmall），版本与大小降成它下面那行弱信息：
            // 这三件事原来各占一行、字重相同，读起来像三件并列的事，其实只有一件。
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.name,
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            R.string.module_upload_version_line,
                            item.version,
                            item.versionCode,
                            ModuleUploadRules.formatBytes(item.sizeBytes),
                        ),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(
                    text = stringResource(R.string.module_upload_remove),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onRemove()
                    },
                    enabled = enabled,
                    // 移除是破坏性动作：与 Material 侧同一个色（colorScheme.error），
                    // 两套主题在这里不该各红各的。
                    colors = ButtonDefaults.textButtonColors(
                        color = Color.Transparent,
                        textColor = colorScheme.error,
                    ),
                )
            }

            // 真正必须与包内逐字一致的只有 id 与 versionCode（服务端会比对），再加一个包指纹；
            // 这三项永远只读。名称 / 版本名 / 作者 / 描述是**展示文案**，下面单独给输入框：
            // 与网页端同一套字段边界 —— 以前这四项在这里也锁死，包里写错一个名字就只能
            // 换电脑改，同一个包在两端得到不同结论。
            SectionLabelMiuix(
                symbol = MiuixIcons.Symbol.Document,
                text = stringResource(R.string.mo_up_section_readonly),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // 标签列固定 76dp：几个字段的取值从同一条竖线起，不再参差。
                InfoLineMiuix(stringResource(R.string.module_contribution_id), item.id)
                InfoLineMiuix(
                    stringResource(R.string.mo_up_field_version_code),
                    item.versionCode.toString(),
                    mono = true,
                )
                InfoLineMiuix(stringResource(R.string.module_upload_sha), item.sha256, mono = true)
                if (item.checking) {
                    Text(
                        modifier = Modifier.padding(top = 4.dp),
                        text = stringResource(R.string.module_upload_checking),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                } else if (item.status != null) {
                    val copy = ModuleUploadRules.statusCopy(item.status)
                    // 状态是叙述不是报错：「已收录」只说这一版仓库里已经有了，列表屏同一个
                    // 状态也是中立色。真正拦住提交的原因由提交栏那行错误色去说，这里再红
                    // 一次就成了「两处都在喊」，反而分不出哪句才是不能提交的理由。
                    Text(
                        modifier = Modifier.padding(top = 4.dp),
                        text = stringResource(copy.title),
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = stringResource(copy.summary),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }

            // 可覆盖的文案：从包内读出来做初值，改完只影响本次投稿，ZIP 一个字节都不动。
            SectionLabelMiuix(
                symbol = MiuixIcons.Symbol.File,
                text = stringResource(R.string.mo_up_section_meta),
            )
            TextField(
                value = item.name,
                onValueChange = onNameChange,
                enabled = enabled,
                label = stringResource(R.string.mo_up_field_name),
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = item.version,
                onValueChange = onVersionChange,
                enabled = enabled,
                label = stringResource(R.string.mo_up_field_version),
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = item.author,
                onValueChange = onAuthorChange,
                enabled = enabled,
                label = stringResource(R.string.mo_up_field_author),
                useLabelAsPlaceholder = true,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = item.description,
                onValueChange = onDescriptionChange,
                enabled = enabled,
                label = stringResource(R.string.mo_up_field_description),
                useLabelAsPlaceholder = true,
                singleLine = false,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(R.string.mo_up_meta_hint),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )

            SectionLabelMiuix(
                symbol = MiuixIcons.Symbol.Link,
                // 与 Material 侧一致：出处与源码仓库二选一，分组标题不再单独标必填。
                text = stringResource(R.string.module_upload_section_source),
            )
            TextField(
                value = item.source,
                onValueChange = onSourceChange,
                enabled = enabled,
                label = stringResource(R.string.module_upload_source),
                useLabelAsPlaceholder = true,
                singleLine = true,
                // 与 Material 侧一致：URL 键盘 + 关掉自动纠错，别让输入法改坏链接。
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                    autoCorrectEnabled = false,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                // 「必填」已上移到分组标题右边；这一行只留填在哪、填成什么样，
                // 只有真正填错（不是 coolapk 链接）才转成错误色。
                text = stringResource(
                    if (problem == ModuleUploadRules.SourceProblem.NOT_COOLAPK) {
                        R.string.module_upload_source_invalid
                    } else {
                        R.string.module_upload_source_hint
                    }
                ),
                style = MiuixTheme.textStyles.footnote1,
                color = if (problem == ModuleUploadRules.SourceProblem.NOT_COOLAPK) {
                    colorScheme.error
                } else {
                    colorScheme.onSurfaceVariantSummary
                },
            )
            TextField(
                value = item.repoUrl,
                onValueChange = onRepoChange,
                enabled = enabled,
                label = stringResource(R.string.module_upload_repo),
                useLabelAsPlaceholder = true,
                singleLine = true,
                // 仓库也是 URL：与出处同一个键盘策略。
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                    autoCorrectEnabled = false,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(
                    when {
                        repoProblem == ModuleUploadRules.RepoProblem.INVALID ->
                            R.string.module_upload_repo_invalid
                        // 按模块更新地址自动填入的值：提示来源并提醒核对。
                        item.repoAutoFilled -> R.string.module_repo_from_update_hint
                        item.indexRepoUrl.isNotBlank() && item.repoUrl.isBlank() ->
                            R.string.module_upload_repo_inherit_hint
                        else -> R.string.module_upload_repo_hint
                    }
                ),
                style = MiuixTheme.textStyles.footnote1,
                color = if (repoProblem == ModuleUploadRules.RepoProblem.INVALID) {
                    colorScheme.error
                } else {
                    colorScheme.onSurfaceVariantSummary
                },
            )
            // 作者主页是选填的附加信息：不影响来源二选一，空着就沿用索引里的旧值。
            // 与上面的仓库分开，是因为「谁写的包」和「包的源码在哪」在详情页也是两块。
            TextField(
                value = item.authorCoolapkUrl,
                onValueChange = onAuthorCoolapkChange,
                enabled = enabled,
                label = stringResource(R.string.module_upload_author_coolapk),
                useLabelAsPlaceholder = true,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                    autoCorrectEnabled = false,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(
                    when {
                        authorCoolapkProblem == ModuleUploadRules.AuthorProblem.INVALID ->
                            R.string.module_upload_author_coolapk_invalid
                        item.indexAuthorCoolapkUrl.isNotBlank() &&
                            item.authorCoolapkUrl.isBlank() ->
                            R.string.module_upload_author_inherit_hint
                        else -> R.string.module_upload_author_coolapk_hint
                    }
                ),
                style = MiuixTheme.textStyles.footnote1,
                color = if (authorCoolapkProblem == ModuleUploadRules.AuthorProblem.INVALID) {
                    colorScheme.error
                } else {
                    colorScheme.onSurfaceVariantSummary
                },
            )
            TextField(
                value = item.authorGithubUrl,
                onValueChange = onAuthorGithubChange,
                enabled = enabled,
                label = stringResource(R.string.module_upload_author_github),
                useLabelAsPlaceholder = true,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                    autoCorrectEnabled = false,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = stringResource(
                    when {
                        authorGithubProblem == ModuleUploadRules.AuthorProblem.INVALID ->
                            R.string.module_upload_author_github_invalid
                        item.indexAuthorGithubUrl.isNotBlank() &&
                            item.authorGithubUrl.isBlank() ->
                            R.string.module_upload_author_inherit_hint
                        else -> R.string.module_upload_author_github_hint
                    }
                ),
                style = MiuixTheme.textStyles.footnote1,
                color = if (authorGithubProblem == ModuleUploadRules.AuthorProblem.INVALID) {
                    colorScheme.error
                } else {
                    colorScheme.onSurfaceVariantSummary
                },
            )
            // 只有一枚时没有「别的枚」可同步：不摆这两个按钮，免得用户以为是必点步骤。
            // 多枚时才出现，上面的小字说清是「把当前这枚填的哪一栏」复制给其余枚——两栏各管各的。
            if (itemCount > 1) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.module_upload_apply_all_hint, itemCount - 1),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                    // 两个按钮各按各的合法状态放行：半截链接/半截仓库灌进全部条目
                    // 只会让红字留在当前这一枚上。
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            modifier = Modifier.weight(1f),
                            text = stringResource(R.string.module_upload_apply_all),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onApplyToAll()
                            },
                            enabled = enabled &&
                                ModuleUploadRules.sourceProblem(item.source) == ModuleUploadRules.SourceProblem.OK,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                        TextButton(
                            modifier = Modifier.weight(1f),
                            text = stringResource(R.string.module_upload_apply_repo_all),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onApplyRepoToAll()
                            },
                            enabled = enabled &&
                                ModuleUploadRules.repoProblem(item.repoUrl) == ModuleUploadRules.RepoProblem.OK,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun UidStatusRowMiuix(
    state: ModuleUploadFormState,
    onRetry: () -> Unit,
    /** 传 null 表示这一屏没有「退出验证」可给（身份页本来就是因为没有令牌才来的）。 */
    onSignOut: (() -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    when (val uidState = state.uidState) {
        // 已验证：头像（有就画、没有就一个底圈）+ 勾选描边动画 + 昵称，右侧给「退出验证」。
        // 这里不用「一行小字」是因为「这个人是谁」比「这个字段填对了」更重要 ——
        // 用户要一眼认出「现在是我」，而不是读一行灰字。
        is CoolapkUidState.Verified -> Row(verticalAlignment = Alignment.CenterVertically) {
            VerifiedAvatar(
                avatarUrl = uidState.avatar.ifBlank { state.session?.avatar.orEmpty() },
                tint = colorScheme.primary,
                placeholder = colorScheme.surfaceContainer,
                showMark = false,
            )
            // 勾单独画在「已验证」左边（与 Material 同款解释：32dp 头像角上再压勾会糊）。
            VerifiedMark(
                tint = miuixSuccessColor(),
                modifier = Modifier.padding(start = 10.dp),
                size = 16.dp,
            )
            Text(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 6.dp),
                text = stringResource(R.string.module_upload_uid_verified, uidState.nickname),
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Medium,
                color = miuixSuccessColor(),
            )
            // 只有手里真有一张长期令牌时才给「退出验证」：没有令牌的话这个按钮点了
            // 只是把 UID 清空，用户会以为「验证被取消了」，而其实什么都没发生。
            if (state.sessionActive && onSignOut != null) {
                TextButton(
                    text = stringResource(R.string.module_upload_session_signout),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onSignOut()
                    },
                    enabled = !state.submitting,
                )
            }
        }

        CoolapkUidState.Checking -> Text(
            text = stringResource(
                if (state.sessionChecking) {
                    R.string.module_upload_session_checking
                } else {
                    R.string.module_upload_uid_checking
                },
            ),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )

        CoolapkUidState.NotFound -> Text(
            text = stringResource(R.string.module_upload_uid_not_found),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.error,
        )

        CoolapkUidState.Unavailable -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                modifier = Modifier.weight(1f),
                text = stringResource(R.string.module_upload_uid_unavailable),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.error,
            )
            TextButton(
                text = stringResource(R.string.network_retry),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onRetry()
                },
                enabled = !state.submitting,
            )
        }

        CoolapkUidState.SelfReported -> Text(
            text = stringResource(R.string.module_upload_uid_self_reported),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )

        CoolapkUidState.Empty -> Text(
            text = if (state.uid.isNotBlank()) {
                stringResource(R.string.module_upload_uid_invalid)
            } else {
                stringResource(R.string.module_upload_uid_hint)
            },
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
internal fun SectionLabelMiuix(
    /** miuix 原生符号；与 [icon] 二选一，优先符号。 */
    symbol: VariableSymbol? = null,
    /** Material 图标兜底：只留给 miuix 符号集里没有对等字形的例外，调用点要注明原因。 */
    icon: ImageVector? = null,
    text: String,
    /**
     * 必填分组：标题后面紧跟一枚红色星号，再右挂一个「必填」。
     *
     * 原来「必填」是输入框下方那行红字，只有把视线落到框下面才看得见，
     * 而「这个字段必填」是决定要不要填的前提，应该和标题一起被读到。
     */
    required: Boolean = false,
    /**
     * 必填后面那枚小字。默认「必填」；「酷安签名」这类分组要用户去做一件事、
     * 而不是往框里填字，传「必做」语义更贴。
     */
    requiredLabel: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            symbol != null -> Icon(
                modifier = Modifier.size(14.dp),
                painter = rememberSymbolPainter(symbol),
                contentDescription = null,
                tint = colorScheme.onSurfaceVariantSummary,
            )
            icon != null -> Icon(
                modifier = Modifier.size(14.dp),
                imageVector = icon,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariantSummary,
            )
        }
        // 同 Material 侧：星号贴着标题，外侧 6dp 只用来和图标分开。
        Row(
            modifier = Modifier.padding(start = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurfaceVariantSummary,
            )
            if (required) {
                Text(
                    text = "*",
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.error,
                )
                Text(
                    modifier = Modifier.padding(start = 6.dp),
                    text = requiredLabel ?: stringResource(R.string.module_upload_required),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.error,
                )
            }
        }
    }
}

/** 一行 `标签 / 取值`：标签列定宽，取值从同一条竖线起。 */
@Composable
private fun InfoLineMiuix(label: String, value: String, mono: Boolean = false) {
    // 同 Material 侧：76dp 标签列在英文下会被占满，没有间距时标签与取值会糊成一串。
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            modifier = Modifier.width(76.dp),
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            modifier = Modifier.weight(1f),
            text = value,
            style = MiuixTheme.textStyles.footnote1,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            maxLines = if (mono) 1 else 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
