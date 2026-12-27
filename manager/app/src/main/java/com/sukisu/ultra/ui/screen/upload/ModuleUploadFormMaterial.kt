@file:Suppress("RETURN_VALUE_NOT_USED", "RETURN_VALUE_NOT_USED_COERCION")

package com.sukisu.ultra.ui.screen.upload

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.rendered
import com.sukisu.ultra.ui.component.CoolapkUidState
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.TonalCard
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import com.sukisu.ultra.ui.component.material.TopBarBackButton
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import com.sukisu.ultra.ui.util.BatchItemResult
import com.sukisu.ultra.ui.util.BatchLimits
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.sukisu.ultra.ui.util.stableNavigationBars
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents

/**
 * Material 风格的上传表单。与 [ModuleUploadFormMiuix] 同一份状态、同一套判据，
 * 只换控件。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModuleUploadFormMaterial(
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
    // 这一屏是钉住的小标题，与列表页/记录页的「随滚动收起」刻意不同：
    // 底部已经钉了一条提交栏，可滚区域本来就窄；标题再收一次，填到一半的人会突然
    // 失去「我在哪、怎么返回」这两个参照，而这两个参照在填表时比多出的 40dp 更重要。
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState())
    val limitProblem = ModuleUploadRules.limitProblem(
        count = state.items.size,
        sizes = state.items.map { it.sizeBytes },
        limits = limits,
    )
    val canSubmit = state.canSubmit(limits)
    val blockers = state.blockers(limits)
    val ownershipBlock = ModuleUploadRules.ownershipBlockReason(state.items)
    val currentItem = state.items.firstOrNull { it.path == state.selectedPath }
        ?: state.items.firstOrNull()
    val completeness = currentItem?.let { ModuleUploadRules.completenessOf(it) }

    ExpressiveScaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.module_upload_form_title)) },
                navigationIcon = {
                    TopBarBackButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onBack()
                        },
                        contentDescription = stringResource(R.string.action_back),
                    )
                },
                scrollBehavior = scrollBehavior,
                colors = expressiveTopAppBarColors(),
            )
        },
        // 提交按钮钉在底部：这一屏有四张卡，滚到底才能提交的旧做法让人白滚一趟。
        bottomBar = {
            SubmitBarMaterial(
                canSubmit = canSubmit,
                submitting = state.submitting,
                preparing = state.preparingSubmit,
                blockers = blockers,
                ownershipBlock = ownershipBlock,
                suggestedMissing = completeness?.missingSuggested?.size ?: 0,
                onSubmit = onSubmit,
                showResultAction = outcomeDismissed && state.outcome is UploadOutcome.Success,
                onOpenOutcome = onOpenOutcome,
            )
        },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents
            .only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxHeight()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            // 与上游模块页同一方案：水平 16dp 走 contentPadding 而不是 modifier，
            // 内容可以滚动到屏幕边缘之外，视觉上不留「截断」的硬边。
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding(),
                bottom = innerPadding.calculateBottomPadding(),
            ),
        ) {
            item {
                BatchSummaryMaterial(
                    state = state,
                    canSubmit = canSubmit,
                )
            }

            item {
                // 墙：这一批每一枚一张 zip 图标卡，横向滑、点哪张编辑哪张。
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    // 墙自身宽度固定，靠外层 Row 贴左摆 —— 与上方汇总卡同一左沿，不居中漂在页面中间。
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        UploadZipWallMaterial(
                            items = state.items,
                            selectedPath = state.selectedPath,
                            enabled = !state.submitting,
                            onSelect = onSelectItem,
                            onPickMore = onPickMore,
                        )
                    }
                    val index = state.items.indexOfFirst { it.path == state.selectedPath }
                    if (state.items.size > 1) {
                        // 「现在编辑的是第几枚」做成一行状态条：单独一条、压成小字，
                        // 不与墙里的包名挤在一起，也不抢标题的位置。
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.Start,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.module_upload_wall_editing,
                                    if (index >= 0) index + 1 else 1,
                                    state.items.size,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Start,
                            )
                        }
                    }
                }
            }

            val current = currentItem
            if (current != null) {
                item(key = "detail-" + current.path) {
                    UploadZipCardMaterial(
                        item = current,
                        itemCount = state.items.size,
                        enabled = !state.submitting,
                        completeness = completeness ?: ModuleUploadRules.completenessOf(current),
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
                        modifier = Modifier.padding(top = 12.dp),
                        text = limitText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            // 上传中 / 上传结果改为弹窗（见 ModuleUploadOutcomeDialog），不再挂在表单底部。

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

/** 顶部汇总：几枚、多大 —— 一进屏就知道这一批装了什么，不用滚到底。能不能传由底部提交栏说。 */
@Composable
private fun BatchSummaryMaterial(
    state: ModuleUploadFormState,
    canSubmit: Boolean,
) {
    val accent = if (canSubmit) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    TonalCard(
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                modifier = Modifier.size(20.dp),
                imageVector = Icons.Outlined.FolderZip,
                contentDescription = null,
                tint = accent,
            )
            Column(modifier = Modifier.weight(1f)) {
                // 数量与总量拆成两级字重：数量是「这一批有几枚」，一进屏就要看到；总量只是附带。
                // 资源串里两段用「 · 」连接（四套语言都是这个分隔符），拆不开就整句按一个重量
                // 输出——不为了排版去猜别的语言用什么分隔符。
                val summary = stringResource(
                    R.string.module_upload_summary_count,
                    state.items.size,
                    ModuleUploadRules.formatBytes(state.totalBytes),
                )
                Text(
                    text = stringResource(R.string.module_upload_summary_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val parts = summary.split(" · ", limit = 2)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = parts[0],
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (parts.size == 2) {
                        Text(
                            modifier = Modifier.padding(start = 6.dp, bottom = 2.dp),
                            text = parts[1],
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                // 这里原有一行 submitHint(...)，和底部常驻提交栏那行是同一句。提交栏钉在屏底、
                // 从不离开视野，顶部再复读一遍只是噪音 —— 「为什么还不能传」只在按钮旁边说一次。
            }
        }
    }
}

/** 底部常驻提交栏：按钮永远在手边，左边一句说清能不能传。 */
@Composable
private fun SubmitBarMaterial(
    canSubmit: Boolean,
    submitting: Boolean,
    preparing: Boolean,
    blockers: List<ModuleUploadRules.SubmitBlocker>,
    ownershipBlock: String,
    suggestedMissing: Int,
    onSubmit: () -> Unit,
    showResultAction: Boolean,
    onOpenOutcome: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val hintText = when {
        // 资料完整度只做提醒：必填项都齐了仍然可以上传，只是顺带告诉用户还有哪些建议补充。
        canSubmit && !submitting && !preparing && !showResultAction && suggestedMissing > 0 ->
            stringResource(R.string.module_upload_ready_with_suggestions, suggestedMissing)

        else -> submitHint(canSubmit, blockers, ownershipBlock, preparing = preparing)
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 底部导航栏 + 输入法：Scaffold 的 contentWindowInsets 只留了水平方向（内容
                // 要能顶到状态栏/导航栏下面去），所以这条钉底的栏得自己补系统留白。
                // union 而不是 add —— 键盘弹起时 IME 的高度已经把导航栏那截算进去了，
                // 两者相加会多留一条空白。不补 IME 的话，编辑出处那一栏时键盘正好压在
                // 提交按钮上，用户得先收起键盘才能点提交。
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 10.dp,
                    bottom = 10.dp + WindowInsets.stableNavigationBars.union(WindowInsets.ime)
                        .asPaddingValues().calculateBottomPadding(),
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = hintText,
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    ownershipBlock.isNotEmpty() -> MaterialTheme.colorScheme.error
                    // 「还差 N 项」也是「现在传不了」，与归属被拦同一个观感：
                    // 一律错误色，但不加红底块——这两句话本身已经够长，再垫一块红就成了警告横幅。
                    // 「已上传 / 正在查 / 正在传」不是错误，交给下面的中性色。
                    ModuleUploadRules.hasActionableBlocker(blockers) -> MaterialTheme.colorScheme.error
                    canSubmit || showResultAction -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                // 提示最多两行：长文案再往下长，就会把提交按钮挤出屏幕。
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
            ) {
                when {
                    submitting || preparing -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        // 准备阶段按钮本来就是灰的（提交判据没过），onPrimary 在灰底上
                        // 几乎看不见，所以那一段换中性色。
                        color = if (submitting) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )

                    showResultAction -> Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                    )

                    else -> Icon(
                        imageVector = Icons.Outlined.CloudUpload,
                        contentDescription = null,
                    )
                }
                Text(
                    modifier = Modifier.padding(start = 6.dp),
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
 *
 * 明细只列失败项；成功项已经由卡片标题 / 进度条交代。items 为空（旧协议 / 整批失败
 * 没有逐枚回显）时整段不画。
 */
@Composable
internal fun BatchResultItemsMaterial(items: List<BatchItemResult>) {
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
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        failedItems.forEach { entry ->
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    modifier = Modifier.size(18.dp),
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = entry.name.ifBlank { entry.id },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (!entry.reason.isBlank()) {
                        Text(
                            text = entry.reason.rendered(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UploadZipCardMaterial(
    item: UploadZip,
    itemCount: Int,
    enabled: Boolean,
    completeness: ModuleUploadRules.Completeness,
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

    // 完整度标签点一下要能跳到对应输入框：每个字段各自持有一个“滚到这里”和“聚焦到这里”的把手。
    val scope = rememberCoroutineScope()
    val nameAnchor = remember { BringIntoViewRequester() }
    val authorAnchor = remember { BringIntoViewRequester() }
    val descriptionAnchor = remember { BringIntoViewRequester() }
    val sourceAnchor = remember { BringIntoViewRequester() }
    val repoAnchor = remember { BringIntoViewRequester() }
    val authorCoolapkAnchor = remember { BringIntoViewRequester() }
    val authorGithubAnchor = remember { BringIntoViewRequester() }
    val nameFocus = remember { FocusRequester() }
    val authorFocus = remember { FocusRequester() }
    val descriptionFocus = remember { FocusRequester() }
    val sourceFocus = remember { FocusRequester() }
    val repoFocus = remember { FocusRequester() }
    val authorCoolapkFocus = remember { FocusRequester() }
    val authorGithubFocus = remember { FocusRequester() }
    // 滚动区画在折叠后的顶栏下面：把目标上方多要出一截顶栏高度，
    // bringIntoView 才会把输入框停在顶栏下方，而不是正好藏到顶栏后面。
    val topBarInsetPx = with(LocalDensity.current) { 96.dp.toPx() }
    val jumpTo: (ModuleUploadRules.CompletenessField) -> Unit = { field ->
        val (anchor, focus) = when (field) {
            ModuleUploadRules.CompletenessField.NAME -> nameAnchor to nameFocus
            ModuleUploadRules.CompletenessField.AUTHOR -> authorAnchor to authorFocus
            ModuleUploadRules.CompletenessField.DESCRIPTION -> descriptionAnchor to descriptionFocus
            ModuleUploadRules.CompletenessField.SOURCE -> sourceAnchor to sourceFocus
            ModuleUploadRules.CompletenessField.REPO -> repoAnchor to repoFocus
            ModuleUploadRules.CompletenessField.AUTHOR_COOLAPK -> authorCoolapkAnchor to authorCoolapkFocus
            ModuleUploadRules.CompletenessField.AUTHOR_GITHUB -> authorGithubAnchor to authorGithubFocus
        }
        scope.launch {
            // 先聚焦让输入法弹出来；等视口被键盘压缩稳定后再滚动，
            // 否则会按键盘弹出前的高度计算位置，输入框刚滚到就被键盘顶出屏幕外。
            runCatching { focus.requestFocus() }
            delay(350)
            runCatching { anchor.bringIntoView(Rect(0f, -topBarInsetPx, 1f, 1f)) }
        }
    }

    // ① 模块信息卡：包图标 + 名称/版本/大小 + 只读校验信息 + 展示文案。
    TonalCard(
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        modifier = Modifier.size(20.dp),
                        imageVector = Icons.Outlined.FolderZip,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall,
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
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // 「移除」是破坏性动作，用 error 色，别跟主题主色混在一起。
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onRemove()
                    },
                    enabled = enabled,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text(stringResource(R.string.module_upload_remove))
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // 真正必须与包内逐字一致的只有 id、versionCode 与包指纹，永远只读；
                // 名称 / 版本名 / 作者 / 描述是展示文案，下面单独给输入框。
                InfoLineMaterial(stringResource(R.string.module_contribution_id), item.id)
                InfoLineMaterial(
                    stringResource(R.string.mo_up_field_version_code),
                    item.versionCode.toString(),
                    compact = true,
                )
                InfoLineMaterial(
                    stringResource(R.string.module_upload_sha),
                    item.sha256,
                    mono = true,
                    compact = true,
                )
                if (item.checking) {
                    Text(
                        modifier = Modifier.padding(top = 4.dp),
                        text = stringResource(R.string.module_upload_checking),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (item.status != null) {
                    val copy = ModuleUploadRules.statusCopy(item.status)
                    val title = stringResource(copy.title)
                    val summary = stringResource(copy.summary)
                    // 所有收录状态（已收录 / 未收录 / 有新版本 / 未知…）都让状态名与解释从同一行开始：
                    // 短解释直接一行放下，长解释在右侧自然换行，不再多占一行高度。
                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            modifier = Modifier.weight(1f),
                            text = summary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            SectionLabelMaterial(
                icon = Icons.Outlined.Description,
                text = stringResource(R.string.mo_up_section_meta),
            )
            AppFloatingTextField(
                value = item.name,
                onValueChange = onNameChange,
                enabled = enabled,
                label = stringResource(R.string.mo_up_field_name),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(nameAnchor)
                    .focusRequester(nameFocus),
            )
            AppFloatingTextField(
                value = item.version,
                onValueChange = onVersionChange,
                enabled = enabled,
                label = stringResource(R.string.mo_up_field_version),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            AppFloatingTextField(
                value = item.author,
                onValueChange = onAuthorChange,
                enabled = enabled,
                label = stringResource(R.string.mo_up_field_author),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(authorAnchor)
                    .focusRequester(authorFocus),
            )
            AppFloatingTextField(
                value = item.description,
                onValueChange = onDescriptionChange,
                enabled = enabled,
                label = stringResource(R.string.mo_up_field_description),
                singleLine = false,
                maxLines = 5,
                minLines = 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(descriptionAnchor)
                    .focusRequester(descriptionFocus),
            )
            Text(
                text = stringResource(R.string.module_upload_description_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    // ② 来源与作者卡：模块出处/源码仓库，以及写包人的主页。两项出处二选一，作者主页选填。
    TonalCard(
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SectionLabelMaterial(
                icon = Icons.Outlined.Link,
                text = stringResource(R.string.module_upload_section_source),
            )
            AppFloatingTextField(
                value = item.source,
                onValueChange = onSourceChange,
                enabled = enabled,
                label = stringResource(R.string.module_upload_source),
                singleLine = false,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                    autoCorrectEnabled = false,
                ),
                isError = problem == ModuleUploadRules.SourceProblem.NOT_COOLAPK,
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(sourceAnchor)
                    .focusRequester(sourceFocus),
                supportingText = {
                    Text(
                        stringResource(
                            if (problem == ModuleUploadRules.SourceProblem.NOT_COOLAPK) {
                                R.string.module_upload_source_invalid
                            } else {
                                R.string.module_upload_source_hint
                            }
                        )
                    )
                },
            )
            AppFloatingTextField(
                value = item.repoUrl,
                onValueChange = onRepoChange,
                enabled = enabled,
                label = stringResource(R.string.module_upload_repo),
                singleLine = false,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                    autoCorrectEnabled = false,
                ),
                isError = repoProblem == ModuleUploadRules.RepoProblem.INVALID,
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(repoAnchor)
                    .focusRequester(repoFocus),
                supportingText = {
                    Text(
                        stringResource(
                            when {
                                repoProblem == ModuleUploadRules.RepoProblem.INVALID ->
                                    R.string.module_upload_repo_invalid

                                item.repoAutoFilled -> R.string.module_repo_from_update_hint
                                item.indexRepoUrl.isNotBlank() && item.repoUrl.isBlank() ->
                                    R.string.module_upload_repo_inherit_hint

                                else -> R.string.module_upload_repo_hint
                            }
                        )
                    )
                },
            )
            if (itemCount > 1) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.module_upload_apply_all_hint, itemCount - 1),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onApplyToAll()
                            },
                            enabled = enabled &&
                                ModuleUploadRules.sourceProblem(item.source) == ModuleUploadRules.SourceProblem.OK,
                        ) {
                            Text(stringResource(R.string.module_upload_apply_all), maxLines = 1)
                        }
                        TextButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onApplyRepoToAll()
                            },
                            enabled = enabled &&
                                ModuleUploadRules.repoProblem(item.repoUrl) == ModuleUploadRules.RepoProblem.OK,
                        ) {
                            Text(stringResource(R.string.module_upload_apply_repo_all), maxLines = 1)
                        }
                    }
                }
            }

            // 分隔线：上面是「模块出处」，下面是「写包的人」，两块信息别糊成同一组。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            )

            SectionLabelMaterial(
                icon = Icons.Outlined.Person,
                text = stringResource(R.string.module_upload_section_author_links),
            )
            AppFloatingTextField(
                value = item.authorCoolapkUrl,
                onValueChange = onAuthorCoolapkChange,
                enabled = enabled,
                label = stringResource(R.string.module_upload_author_coolapk),
                singleLine = false,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                    autoCorrectEnabled = false,
                ),
                isError = authorCoolapkProblem == ModuleUploadRules.AuthorProblem.INVALID,
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(authorCoolapkAnchor)
                    .focusRequester(authorCoolapkFocus),
                supportingText = {
                    Text(
                        stringResource(
                            when {
                                authorCoolapkProblem == ModuleUploadRules.AuthorProblem.INVALID ->
                                    R.string.module_upload_author_coolapk_invalid

                                item.indexAuthorCoolapkUrl.isNotBlank() &&
                                    item.authorCoolapkUrl.isBlank() ->
                                    R.string.module_upload_author_inherit_hint

                                else -> R.string.module_upload_author_coolapk_hint
                            }
                        )
                    )
                },
            )
            AppFloatingTextField(
                value = item.authorGithubUrl,
                onValueChange = onAuthorGithubChange,
                enabled = enabled,
                label = stringResource(R.string.module_upload_author_github),
                singleLine = false,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Done,
                    autoCorrectEnabled = false,
                ),
                isError = authorGithubProblem == ModuleUploadRules.AuthorProblem.INVALID,
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(authorGithubAnchor)
                    .focusRequester(authorGithubFocus),
                supportingText = {
                    Text(
                        stringResource(
                            when {
                                authorGithubProblem == ModuleUploadRules.AuthorProblem.INVALID ->
                                    R.string.module_upload_author_github_invalid

                                item.indexAuthorGithubUrl.isNotBlank() &&
                                    item.authorGithubUrl.isBlank() ->
                                    R.string.module_upload_author_inherit_hint

                                else -> R.string.module_upload_author_github_hint
                            }
                        )
                    )
                },
            )
        }
    }

    // ③ 资料完整度卡片：只鼓励、不拦提交；放在承诺卡片上方，提交前能一眼看到还差什么。
    CompletenessCardMaterial(completeness = completeness, onJump = jumpTo)

    // ④ 上传前确认（承诺区）：账号验证时已接受三项承诺，这里在提交前再简短重申一次。
    PledgeCardMaterial()
}

@Composable
private fun CompletenessCardMaterial(
    completeness: ModuleUploadRules.Completeness,
    onJump: (ModuleUploadRules.CompletenessField) -> Unit,
) {
    val doneColor = MaterialTheme.colorScheme.primary
    val progressColor = if (completeness.allOk) doneColor else MaterialTheme.colorScheme.primary
    TonalCard(
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (completeness.allOk) {
                                doneColor.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            }
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        modifier = Modifier.size(18.dp),
                        imageVector = Icons.Outlined.Description,
                        contentDescription = null,
                        tint = if (completeness.allOk) {
                            doneColor
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.module_upload_completeness_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.module_upload_completeness_subtitle),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (completeness.allOk) {
                        doneColor.copy(alpha = 0.15f)
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                ) {
                    Text(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        text = "${completeness.filled} / ${completeness.total}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (completeness.allOk) {
                            doneColor
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                    )
                }
            }
            LinearProgressIndicator(
                progress = { completeness.fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = progressColor,
                trackColor = MaterialTheme.colorScheme.secondaryContainer,
            )
            Text(
                modifier = Modifier.padding(start = 2.dp),
                text = when {
                    completeness.allOk -> stringResource(R.string.module_upload_completeness_done)
                    completeness.badCount > 0 -> stringResource(
                        R.string.module_upload_completeness_bad,
                        completeness.badCount,
                    )

                    else -> stringResource(
                        R.string.module_upload_completeness_todo,
                        completeness.pendingCount,
                    )
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = when {
                    completeness.allOk -> doneColor
                    completeness.badCount > 0 -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                completeness.items.forEach { item ->
                    CompletenessChipMaterial(item = item, onClick = { onJump(item.field) })
                }
            }
            Text(
                modifier = Modifier.padding(start = 2.dp),
                text = stringResource(R.string.module_upload_completeness_tip),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CompletenessChipMaterial(
    item: ModuleUploadRules.CompletenessItem,
    onClick: () -> Unit,
) {
    val doneColor = MaterialTheme.colorScheme.primary
    val label = stringResource(item.field.labelRes)
    val why = stringResource(item.field.whyRes)
    val badgeSuffix = if (item.bad) {
        stringResource(R.string.module_upload_completeness_bad_suffix)
    } else {
        ""
    }
    val background = when {
        item.ok -> doneColor.copy(alpha = 0.12f)
        item.bad || item.field.required -> MaterialTheme.colorScheme.error.copy(alpha = 0.10f)
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val foreground = when {
        item.ok -> doneColor
        item.bad || item.field.required -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(background)
            .border(1.dp, foreground.copy(alpha = 0.26f), shape)
            .clickable(role = Role.Button) { onClick() }
            .semantics { contentDescription = "$label$badgeSuffix：$why" }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        when {
            item.ok -> Icon(
                modifier = Modifier.size(12.dp),
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = foreground,
            )

            item.bad -> Icon(
                modifier = Modifier.size(12.dp),
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                tint = foreground,
            )

            else -> Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(foreground.copy(alpha = 0.55f)),
            )
        }
        Text(
            text = label + badgeSuffix,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (item.ok) FontWeight.Medium else FontWeight.Normal,
            color = foreground,
            maxLines = 1,
        )
    }
}

@Composable
private fun PledgeCardMaterial() {
    TonalCard(
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        modifier = Modifier.size(17.dp),
                        imageVector = Icons.Filled.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Text(
                    text = stringResource(R.string.module_upload_pledge_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = stringResource(R.string.module_upload_pledge_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.module_upload_pledge_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun UidStatusRowMaterial(
    state: ModuleUploadFormState,
    onRetry: () -> Unit,
    /** 传 null 表示这一屏没有「退出验证」可给。 */
    onSignOut: (() -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    when (val uidState = state.uidState) {
        // 已验证：头像 + 勾选描边动画 + 昵称，右侧给「退出验证」（只有真握着令牌时才给）。
        is CoolapkUidState.Verified -> Row(verticalAlignment = Alignment.CenterVertically) {
            VerifiedAvatar(
                avatarUrl = uidState.avatar.ifBlank { state.session?.avatar.orEmpty() },
                tint = MaterialTheme.colorScheme.primary,
                placeholder = MaterialTheme.colorScheme.surfaceContainerHighest,
                showMark = false,
            )
            // 勾从「压在头像右下角」挪到「就在『已验证』左边」：头像只有 32dp，
            // 角上再压一枚勾会糊成一团；单独画一枚 16dp 的标记，视线顺序变成
            // 「头像 → ✓ → 已验证：昵称」，扫一眼就认得出来。
            VerifiedMark(
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 10.dp),
                size = 16.dp,
            )
            Text(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 6.dp),
                text = stringResource(R.string.module_upload_uid_verified, uidState.nickname),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
            )
            if (state.sessionActive && onSignOut != null) {
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onSignOut()
                    },
                    enabled = !state.submitting,
                ) {
                    Text(stringResource(R.string.module_upload_session_signout))
                }
            }
        }

        // 进行中也有自己的形态（转圈 + 次级色），三态才不只是「同一行字换了颜色」。
        CoolapkUidState.Checking -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            Text(
                text = stringResource(
                    if (state.sessionChecking) {
                        R.string.module_upload_session_checking
                    } else {
                        R.string.module_upload_uid_checking
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        CoolapkUidState.NotFound -> Text(
            text = stringResource(R.string.module_upload_uid_not_found),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )

        CoolapkUidState.Unavailable -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                modifier = Modifier.weight(1f),
                text = stringResource(R.string.module_upload_uid_unavailable),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            TextButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onRetry()
                },
                enabled = !state.submitting,
            ) {
                Icon(
                    modifier = Modifier.height(16.dp),
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = null,
                )
                Text(
                    modifier = Modifier.padding(start = 4.dp),
                    text = stringResource(R.string.network_retry),
                )
            }
        }

        CoolapkUidState.SelfReported -> Text(
            text = stringResource(R.string.module_upload_uid_self_reported),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // 空态：没填给「在哪找 UID」，填了但形状不对给「Must be 4–12 digits」。
        // 与 Miuix 侧 [UidStatusRowMiuix] 同一条分支，两套皮肤看到的提示一致。
        CoolapkUidState.Empty -> Text(
            text = if (state.uid.isNotBlank()) {
                stringResource(R.string.module_upload_uid_invalid)
            } else {
                stringResource(R.string.module_upload_uid_hint)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun SectionLabelMaterial(
    icon: ImageVector,
    text: String,
    /**
     * 必填分组：标题后面紧跟一枚红色星号，再右挂一个「必填」。
     *
     * 原来「必填」是输入框下方 supportingText 里的红字，只有把视线落到框下面才看得见，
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
        Icon(
            modifier = Modifier.size(14.dp),
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // 标题与星号放在内层 Row 里、彼此不留间距：星号要贴着字，隔开一道缝
        // 看上去就像「出处」和「*」是两个词。外侧的 6dp 只用来和图标分开。
        Row(
            modifier = Modifier.padding(start = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (required) {
                Text(
                    text = "*",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Text(
                    modifier = Modifier.padding(start = 6.dp),
                    text = requiredLabel ?: stringResource(R.string.module_upload_required),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/**
 * 一行 `标签 / 取值`：标签列定宽，取值从同一条竖线起。
 *
 * [compact] 给「版本 / 大小 / SHA」这类附带信息用：压到 labelSmall 并转成次级色，
 * 与包名、来源这些要看的信息拉开一档 —— 七个字段同重时，谁都不是重点。
 */
@Composable
private fun InfoLineMaterial(
    label: String,
    value: String,
    mono: Boolean = false,
    compact: Boolean = false,
) {
    // 标签与取值之间必须留一道缝：76dp 的标签列在英文下会被 "Module name" 占满，
    // 没有间距时渲染成 "Module nameQA Demo Module"，两个字段糊成一串。
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            modifier = Modifier.width(76.dp),
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            modifier = Modifier.weight(1f),
            text = value,
            style = if (compact) {
                MaterialTheme.typography.labelSmall
            } else {
                MaterialTheme.typography.bodySmall
            },
            color = if (compact) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
            maxLines = if (mono) 1 else 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
