package com.sukisu.ultra.ui.screen.upload

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.component.material.IconTile
import com.sukisu.ultra.ui.component.material.SegmentedColumn
import com.sukisu.ultra.ui.component.material.SegmentedListItem
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.rendered
import com.sukisu.ultra.ui.util.ContributionText
import com.sukisu.ultra.ui.util.ModuleContribution
import com.sukisu.ultra.ui.util.UploadSession
import com.sukisu.ultra.ui.util.formatFileSize
import com.sukisu.ultra.ui.util.text
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator as MiuixCircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator as MiuixLinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/**
 * 「从 GitHub 仓库获取」弹窗（计划 §8.1 / §8.3）。
 *
 * 一条完整的子流程都在这个弹窗里：
 * 输入仓库地址 → prepare 建票 → 轮询 status.json（queued/resolving）→
 * 多资产时 choose 候选 → 继续轮询 → ready 后把 [RemoteZip] 与解析出的 module 字段
 * 交给 [onReady]（父级调 `ViewModel.addRemoteZip` 并关弹窗）；任意阶段失败都在弹窗内
 * 显示可读错误，可改地址重试。
 *
 * 两套主题按项目现有 dispatch 写法组织：[LocalUiMode] 分流到同文件内的
 * Material / Miuix 私有实现，状态与网络编排只写一份（[RepoImportDialogState]）。
 *
 * 身份：repo-import 系列接口只认 90 天会话令牌（[sessionMatchesUid]），没有令牌时直接给
 * 「核实身份」引导，而不是发出一个注定 401 的请求。
 */
@Composable
internal fun ModuleUploadRepoImportDialog(
    show: Boolean = true,
    session: UploadSession?,
    uid: String,
    sessionMatchesUid: Boolean,
    onDismiss: () -> Unit,
    onNeedVerify: () -> Unit,
    onReady: (RemoteZip, ModuleContribution.RepoImportModule) -> Unit,
) {
    if (LocalUiMode.current == UiMode.Miuix) {
        RepoImportDialogMiuix(
            show = show,
            session = session,
            uid = uid,
            sessionMatchesUid = sessionMatchesUid,
            onDismiss = onDismiss,
            onNeedVerify = onNeedVerify,
            onReady = onReady,
        )
    } else if (show) {
        RepoImportDialogMaterial(
            session = session,
            uid = uid,
            sessionMatchesUid = sessionMatchesUid,
            onDismiss = onDismiss,
            onNeedVerify = onNeedVerify,
            onReady = onReady,
        )
    }
}

/** 弹窗阶段：输入 / 等待（prepare、resolve、choose 请求）/ 选候选 / 错误 / 缺身份。 */
private enum class RepoImportPhase { INPUT, WORKING, CHOOSE, ERROR, NEED_SESSION }

/** 弹窗内唯一状态源：输入框、阶段、错误、票据与候选。 */
private class RepoImportDialogState {
    var repoUrl by mutableStateOf("")
    var phase by mutableStateOf(RepoImportPhase.INPUT)
    var error by mutableStateOf<ContributionText?>(null)
    var ticket by mutableStateOf<String?>(null)
    var candidates by mutableStateOf<List<ModuleContribution.RepoImportCandidate>>(emptyList())

    val isWorking: Boolean get() = phase == RepoImportPhase.WORKING

    fun reset() {
        repoUrl = ""
        phase = RepoImportPhase.INPUT
        error = null
        ticket = null
        candidates = emptyList()
    }
}

/**
 * 弹窗的网络编排：prepare / choose / 轮询 status.json。
 *
 * 用 [rememberCoroutineScope] 绑弹窗组合：弹窗关闭即取消轮询；ready 后由父级关弹窗，
 * 不存在「弹窗关了还在写弹窗状态」的问题。提交后的归档轮询在 ViewModel 里，不在这里。
 */
@Composable
private fun rememberRepoImportController(
    state: RepoImportDialogState,
    session: UploadSession?,
    uid: String,
    sessionMatchesUid: Boolean,
    onReady: (RemoteZip, ModuleContribution.RepoImportModule) -> Unit,
): RepoImportController {
    val scope = rememberCoroutineScope()
    // 回调可能随重组变化（父级 lambda 每次新建），用 updatedState 让协程里始终调到最新的。
    val latestOnReady = rememberUpdatedState(onReady)
    val latestSession = rememberUpdatedState(session)
    val latestUid = rememberUpdatedState(uid)
    val latestSessionMatches = rememberUpdatedState(sessionMatchesUid)
    return remember(scope) {
        RepoImportController(
            scope = scope,
            state = state,
            sessionProvider = { latestSession.value },
            uidProvider = { latestUid.value },
            sessionMatchesProvider = { latestSessionMatches.value },
            onReadyProvider = { latestOnReady.value },
        )
    }
}

private class RepoImportController(
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val state: RepoImportDialogState,
    private val sessionProvider: () -> UploadSession?,
    private val uidProvider: () -> String,
    private val sessionMatchesProvider: () -> Boolean,
    private val onReadyProvider: () -> (RemoteZip, ModuleContribution.RepoImportModule) -> Unit,
) {
    private var job: kotlinx.coroutines.Job? = null

    fun cancel() {
        job?.cancel()
        job = null
    }

    /** 点「获取仓库包」/ 错误后重试：重新 prepare 建一张新票。 */
    fun start() {
        val url = state.repoUrl.trim()
        if (url.isEmpty()) {
            state.error = text(R.string.module_upload_repo_import_bad_url)
            state.phase = RepoImportPhase.ERROR
            return
        }
        if (!sessionMatchesProvider() || sessionProvider() == null) {
            state.phase = RepoImportPhase.NEED_SESSION
            return
        }
        state.error = null
        state.candidates = emptyList()
        state.phase = RepoImportPhase.WORKING
        job = scope.launch {
            val result = ModuleContribution.repoImportPrepare(
                repoUrl = url,
                session = sessionProvider()!!.token,
                coolapkUid = uidProvider(),
            )
            if (!result.ok) {
                state.error = result.message
                state.phase = RepoImportPhase.ERROR
                return@launch
            }
            val ticket = result.ticket?.takeIf { it.isNotBlank() } ?: run {
                state.error = text(R.string.module_upload_repo_import_ticket_missing)
                state.phase = RepoImportPhase.ERROR
                return@launch
            }
            state.ticket = ticket
            poll(ticket, allowChoose = true)
        }
    }

    /** 多资产候选里选定一枚：choose 后继续轮询。 */
    fun choose(candidate: ModuleContribution.RepoImportCandidate) {
        val ticket = state.ticket
        val session = sessionProvider()
        if (ticket == null || session == null) {
            state.phase = RepoImportPhase.NEED_SESSION
            return
        }
        state.error = null
        state.phase = RepoImportPhase.WORKING
        job = scope.launch {
            val result = ModuleContribution.repoImportChoose(
                ticket = ticket,
                session = session.token,
                coolapkUid = uidProvider(),
                candidate = candidate,
            )
            if (!result.ok) {
                state.error = result.message
                state.phase = RepoImportPhase.ERROR
                return@launch
            }
            poll(ticket, allowChoose = false)
        }
    }

    /** 从候选页返回改地址：清掉票据，回到输入态（旧票服务端会自行过期）。 */
    fun editUrl() {
        state.ticket = null
        state.candidates = emptyList()
        state.error = null
        state.phase = RepoImportPhase.INPUT
    }

    /**
     * 轮询 status.json，直到 choose / ready / error 终态。
     *
     * null（404 分支未推、镜像未缓存、网络抖动、脏 JSON）一律继续等；
     * 客户端总预算 [PREPARE_POLL_TIMEOUT_MS] 到点后给可重试的超时错误。
     */
    private suspend fun poll(ticket: String, allowChoose: Boolean) {
        val deadline = System.currentTimeMillis() + PREPARE_POLL_TIMEOUT_MS
        while (scope.isActive) {
            delay(POLL_INTERVAL_MS)
            val status = ModuleContribution.repoImportStatus(ticket)
            // 状态判定全部在纯函数 decideRepoImportPoll（有 JVM 单测钉着）；这里只把结果
            // 写回弹窗状态 / 触发 onReady。超时是时间策略，留在协程编排层。
            when (val step = decideRepoImportPoll(
                status = status,
                allowChoose = allowChoose,
                ticket = ticket,
                fallbackRepoUrl = state.repoUrl.trim(),
            )) {
                RepoImportPollStep.Wait -> Unit

                is RepoImportPollStep.ShowCandidates -> {
                    state.candidates = step.candidates
                    state.phase = RepoImportPhase.CHOOSE
                    return
                }

                is RepoImportPollStep.ChooseRequired -> {
                    state.error = step.error
                    state.phase = RepoImportPhase.ERROR
                    return
                }

                is RepoImportPollStep.Ready -> {
                    onReadyProvider()(step.remoteZip, step.module)
                    return
                }

                is RepoImportPollStep.NotReady -> {
                    state.error = step.error
                    state.phase = RepoImportPhase.ERROR
                    return
                }

                is RepoImportPollStep.Failed -> {
                    state.error = step.error
                    state.phase = RepoImportPhase.ERROR
                    return
                }
            }
            if (System.currentTimeMillis() >= deadline) {
                // 超时前只做一次 GitHub API contents 权威确认（不参与高频轮询）：
                // 避免极端情况下仍被 raw CDN 旧副本/抖动误判超时，同时不浪费未认证 API 额度。
                val fallback = ModuleContribution.repoImportStatusViaApi(ticket)
                val finalStep = decideRepoImportPoll(
                    status = fallback,
                    allowChoose = allowChoose,
                    ticket = ticket,
                    fallbackRepoUrl = state.repoUrl.trim(),
                )
                when (finalStep) {
                    RepoImportPollStep.Wait -> {
                        state.error = text(R.string.module_upload_repo_import_timeout)
                        state.phase = RepoImportPhase.ERROR
                    }

                    is RepoImportPollStep.ShowCandidates -> {
                        state.candidates = finalStep.candidates
                        state.phase = RepoImportPhase.CHOOSE
                    }

                    is RepoImportPollStep.ChooseRequired -> {
                        state.error = finalStep.error
                        state.phase = RepoImportPhase.ERROR
                    }

                    is RepoImportPollStep.Ready -> {
                        onReadyProvider()(finalStep.remoteZip, finalStep.module)
                    }

                    is RepoImportPollStep.NotReady -> {
                        state.error = finalStep.error
                        state.phase = RepoImportPhase.ERROR
                    }

                    is RepoImportPollStep.Failed -> {
                        state.error = finalStep.error
                        state.phase = RepoImportPhase.ERROR
                    }
                }
                return
            }
        }
    }

    private companion object {
        const val POLL_INTERVAL_MS = 3_000L
        const val PREPARE_POLL_TIMEOUT_MS = 240_000L
    }
}

// ---------------------------------------------------------------------------
// 共用小部件
// ---------------------------------------------------------------------------

@Composable
private fun RepoImportUrlField(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
) {
    // 链环 icon 与「仓库地址」标题同一行靠左，不再占用输入文字左侧；多行自适应 + 最多 4 行内滚。
    AppFloatingTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        label = stringResource(R.string.module_upload_repo_import_url_label),
        singleLine = false,
        maxLines = 4,
        minLines = 1,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        labelLeadingIcon = {
            when (LocalUiMode.current) {
                UiMode.Material -> Icon(
                    imageVector = Icons.Outlined.Link,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                UiMode.Miuix -> MiuixIcon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Link),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = colorScheme.onSurfaceVariantSummary,
                )
            }
        },
    )
}

@Composable
private fun RepoImportErrorBox(message: String, material: Boolean) {
    if (material) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    } else {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.defaultColors(color = colorScheme.errorContainer),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MiuixIcon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.ErrorBold),
                    contentDescription = null,
                    tint = colorScheme.onErrorContainer,
                    modifier = Modifier.size(20.dp),
                )
                MiuixText(
                    text = message,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onErrorContainer,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Material 3
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RepoImportDialogMaterial(
    session: UploadSession?,
    uid: String,
    sessionMatchesUid: Boolean,
    onDismiss: () -> Unit,
    onNeedVerify: () -> Unit,
    onReady: (RemoteZip, ModuleContribution.RepoImportModule) -> Unit,
) {
    val state = remember { RepoImportDialogState() }
    val controller = rememberRepoImportController(
        state = state,
        session = session,
        uid = uid,
        sessionMatchesUid = sessionMatchesUid,
        onReady = onReady,
    )
    LaunchedEffect(Unit) { state.reset() }
    val haptic = LocalHapticFeedback.current
    val maxHeight = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height * 0.82f
    val errorText = state.error?.rendered().orEmpty()

    BasicAlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true),
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .padding(vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.Outlined.Link, stringResource(R.string.module_upload_repo_import))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.module_upload_repo_import_dialog_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = stringResource(R.string.module_upload_repo_import_intro),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    RepoImportUrlField(
                        value = state.repoUrl,
                        onValueChange = {
                            state.repoUrl = it
                            // 改地址后清掉上一轮错误，避免红字挂在新输入上。
                            if (state.phase == RepoImportPhase.ERROR) state.phase = RepoImportPhase.INPUT
                        },
                        enabled = !state.isWorking,
                    )

                    when (state.phase) {
                        RepoImportPhase.INPUT -> {
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    controller.start()
                                },
                                enabled = state.repoUrl.isNotBlank(),
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                            ) {
                                Text(stringResource(R.string.module_upload_repo_import_fetch))
                            }
                        }

                        RepoImportPhase.WORKING -> {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.5.dp,
                                    )
                                    Text(
                                        text = stringResource(R.string.module_upload_repo_import_waiting),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }

                        RepoImportPhase.CHOOSE -> {
                            Text(
                                text = stringResource(R.string.module_upload_repo_import_choose_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.module_upload_repo_import_choose_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SegmentedColumn(
                                modifier = Modifier.fillMaxWidth(),
                                content = state.candidates.map { candidate ->
                                    {
                                        SegmentedListItem(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                                controller.choose(candidate)
                                            },
                                            headlineContent = {
                                                Text(candidate.tag.ifBlank { candidate.assetName })
                                            },
                                            supportingContent = {
                                                Text(
                                                    stringResource(
                                                        R.string.module_upload_repo_import_asset_summary,
                                                        candidate.assetName,
                                                        formatFileSize(candidate.size),
                                                    ),
                                                )
                                            },
                                            leadingContent = {
                                                IconTile(
                                                    Icons.Outlined.Link,
                                                    candidate.tag.ifBlank { candidate.assetName },
                                                )
                                            },
                                        )
                                    }
                                },
                            )
                            TextButton(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    controller.editUrl()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.module_upload_repo_import_edit_url))
                            }
                        }

                        RepoImportPhase.ERROR -> {
                            RepoImportErrorBox(errorText, material = true)
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    controller.start()
                                },
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.module_upload_repo_import_retry))
                            }
                        }

                        RepoImportPhase.NEED_SESSION -> {
                            RepoImportErrorBox(
                                stringResource(R.string.module_upload_repo_import_need_session),
                                material = true,
                            )
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    onNeedVerify()
                                },
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                            ) {
                                Text(stringResource(R.string.module_upload_repo_import_verify))
                            }
                        }
                    }
                }

                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                ) {
                    Text(stringResource(R.string.close))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Miuix
// ---------------------------------------------------------------------------

@Composable
private fun RepoImportDialogMiuix(
    show: Boolean,
    session: UploadSession?,
    uid: String,
    sessionMatchesUid: Boolean,
    onDismiss: () -> Unit,
    onNeedVerify: () -> Unit,
    onReady: (RemoteZip, ModuleContribution.RepoImportModule) -> Unit,
) {
    val state = remember { RepoImportDialogState() }
    val controller = rememberRepoImportController(
        state = state,
        session = session,
        uid = uid,
        sessionMatchesUid = sessionMatchesUid,
        onReady = onReady,
    )
    LaunchedEffect(show) {
        if (show) state.reset() else controller.cancel()
    }
    val haptic = LocalHapticFeedback.current
    val maxHeight = androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height * 0.82f
    val errorText = state.error?.rendered().orEmpty()

    MiuixAnimatedOverlayDialog(
        show = show,
        surface = miuixGlassDialogSurface(),
        motion = miuixGlassDialogMotion(),
        title = stringResource(R.string.module_upload_repo_import_dialog_title),
        onDismissRequest = onDismiss,
        insideMargin = DpSize(0.dp, 24.dp),
        content = { dismiss, dismissAfter ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MiuixText(
                    text = stringResource(R.string.module_upload_repo_import_intro),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )

                RepoImportUrlField(
                    value = state.repoUrl,
                    onValueChange = {
                        state.repoUrl = it
                        if (state.phase == RepoImportPhase.ERROR) state.phase = RepoImportPhase.INPUT
                    },
                    enabled = !state.isWorking,
                )

                when (state.phase) {
                    RepoImportPhase.INPUT -> {
                        MiuixButton(
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                controller.start()
                            },
                            enabled = state.repoUrl.isNotBlank(),
                            cornerRadius = 12.dp,
                            colors = MiuixButtonDefaults.buttonColorsPrimary(),
                        ) {
                            MiuixText(stringResource(R.string.module_upload_repo_import_fetch))
                        }
                    }

                    RepoImportPhase.WORKING -> {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.defaultColors(color = colorScheme.surfaceContainer),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    MiuixCircularProgressIndicator(
                                        progress = null,
                                        size = 20.dp,
                                        strokeWidth = 2.5.dp,
                                    )
                                    MiuixText(
                                        text = stringResource(R.string.module_upload_repo_import_waiting),
                                        style = MiuixTheme.textStyles.body2,
                                        color = colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                MiuixLinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    progress = null,
                                )
                            }
                        }
                    }

                    RepoImportPhase.CHOOSE -> {
                        MiuixText(
                            text = stringResource(R.string.module_upload_repo_import_choose_title),
                            style = MiuixTheme.textStyles.title4,
                            fontWeight = FontWeight.Medium,
                        )
                        MiuixText(
                            text = stringResource(R.string.module_upload_repo_import_choose_hint),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                        state.candidates.forEach { candidate ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                ArrowPreference(
                                    title = candidate.tag.ifBlank { candidate.assetName },
                                    summary = stringResource(
                                        R.string.module_upload_repo_import_asset_summary,
                                        candidate.assetName,
                                        formatFileSize(candidate.size),
                                    ),
                                    startAction = {
                                        MiuixIcon(
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Link),
                                            contentDescription = null,
                                            modifier = Modifier.padding(end = 6.dp),
                                            tint = colorScheme.onBackground,
                                        )
                                    },
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                        controller.choose(candidate)
                                    },
                                )
                            }
                        }
                        MiuixTextButton(
                            text = stringResource(R.string.module_upload_repo_import_edit_url),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                controller.editUrl()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    RepoImportPhase.ERROR -> {
                        RepoImportErrorBox(errorText, material = false)
                        MiuixButton(
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                controller.start()
                            },
                            cornerRadius = 12.dp,
                            colors = MiuixButtonDefaults.buttonColorsPrimary(),
                        ) {
                            MiuixIcon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            MiuixText(stringResource(R.string.module_upload_repo_import_retry))
                        }
                    }

                    RepoImportPhase.NEED_SESSION -> {
                        RepoImportErrorBox(
                            stringResource(R.string.module_upload_repo_import_need_session),
                            material = false,
                        )
                        MiuixButton(
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onNeedVerify()
                            },
                            cornerRadius = 12.dp,
                            colors = MiuixButtonDefaults.buttonColorsPrimary(),
                        ) {
                            MiuixText(stringResource(R.string.module_upload_repo_import_verify))
                        }
                    }
                }

                MiuixTextButton(
                    text = stringResource(R.string.close),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        dismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = MiuixButtonDefaults.textButtonColorsPrimary(),
                )
            }
        },
    )
}
