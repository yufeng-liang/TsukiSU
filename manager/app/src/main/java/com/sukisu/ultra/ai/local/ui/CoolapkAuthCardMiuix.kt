package com.sukisu.ultra.ai.local.ui

import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import com.sukisu.ultra.ai.aiSuccessColor
import com.sukisu.ultra.ai.rememberAiHaptics
import com.sukisu.ultra.ai.local.crypto.BlobSource
import com.sukisu.ultra.ai.local.CoolapkCredentials
import com.sukisu.ultra.ai.local.CoolapkCredentialsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import top.yukonga.miuix.kmp.basic.Icon

// 状态点配色与小字字号改用 CoolapkThemeTokens.kt 里的共用常量，两套皮肤不再各写一份

/**
 * Miuix 设置页的「酷安登录态」子块。
 *
 * 与 Material 版 CoolapkAuthCard 同数据同结构：状态点加一句人话、一个「立即就绪」按钮、
 * 一个默认折叠的手动档。控件换成 Miuix，因为 Material3 的 Surface 与 OutlinedTextField
 * 在 Miuix 外壳里拿不到主题配色，整段会发灰。
 *
 * 这里刻意不自己包卡片——外层 AiSettingsSectionMiuix 已经是一张卡，再套一层就看不出分组，
 * 所以只用一条分隔线加小标题当子块。真正干活的是 CoolapkAuthActions 与 CoolapkReady。
 */
@Composable
internal fun CoolapkAuthCardMiuix(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = rememberAiHaptics()

    // 手动档要用的技术信息：凭据、设备码、签名材料来源
    var credentials by remember { mutableStateOf<CoolapkCredentials?>(null) }
    var deviceCode by remember { mutableStateOf<String?>(null) }
    var blobCached by remember { mutableStateOf(false) }
    // 签名材料来自随包内置还是从酷安 APK 提取：前者不需要 root，文案要说清楚
    var blobSource by remember { mutableStateOf(BlobSource.NONE) }
    // 状态点与第一行文案只看这一份
    var state by remember { mutableStateOf(CoolapkReadyCache.peek() ?: CoolapkReadyState(loaded = false)) }
    // 有耗时操作在跑：按钮统一置灰，避免连点重复写盘或重复解包
    var busy by remember { mutableStateOf(false) }
    // 一键就绪的结果：成功一句话；失败一句话加一个可展开的技术原因
    var readyOk by remember { mutableStateOf(false) }
    var failReason by remember { mutableStateOf<String?>(null) }
    // 原始失败标识 + 诊断，只给「技术详情」；failReason 存的是翻好的用户文案
    var failTech by remember { mutableStateOf<String?>(null) }
    var failStep by remember { mutableStateOf<CoolapkReadyStep?>(null) }
    var techExpanded by remember { mutableStateOf(false) }
    var manualExpanded by remember { mutableStateOf(false) }
    // 手动档里各操作的结果：只存资源 id，文案留到组合阶段取
    var notice by remember { mutableStateOf<CoolapkNotice?>(null) }
    // 手写 Cookie 的草稿（用户输入）走 rememberSaveable：进程重建后已填一半的内容不丢；
    // 设备码/签名材料/展开态/诊断文案都是瞬态，由 reloadSnapshot 从存储重读，保留 remember 即可
    var cookieDraft by rememberSaveable { mutableStateOf("") }

    // 手动档的技术信息统一从这里重读；读失败只影响提示，不影响卡片其余部分
    suspend fun reloadSnapshot() {
        coolapkAttempt { CoolapkAuthActions.loadSnapshot(context) }
            .onSuccess {
                credentials = it.credentials
                deviceCode = it.deviceCode
                blobCached = it.blobCached
                blobSource = it.blobSource
            }
            .onFailure {
                notice = CoolapkNotice(
                    R.string.ai_coolapk_auth_load_failed,
                    coolapkReasonText(context, it.coolapkKind(), it.message),
                    isError = true,
                )
            }
    }

    // 进页面只做只读检测：不自动 ensure，避免刚进设置页就弹 root 授权。
    // probe 只读 prefs、秒回，先给首屏一个结论；probeDeep 才走 su，放在后面异步补，不挡首帧。
    // 用 ON_RESUME 而不是 LaunchedEffect：去系统设置授权 root、回酷安登录完再切回来都要重探一次，
    // 只跑一次的组合副作用会一直停在进页面那一刻的旧结论上。
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch {
            reloadSnapshot()
            val probed = coolapkAttempt { CoolapkReady.probe(context) }.getOrNull() ?: return@launch
            state = probed
            if (!probed.loggedIn || CoolapkReadyCache.deepStale()) {
                val deep = coolapkAttempt { CoolapkReady.probeDeep(context) }.getOrNull()
                if (deep != null) state = deep
            }
        }
    }

    // 一键就绪：按 登录 → 设备标识 → 签名材料 的顺序补齐，任一步失败就停在那里
    fun ensureReady() {
        if (busy) return
        busy = true
        readyOk = false
        failReason = null
        failTech = null
        failStep = null
        scope.launch {
            coolapkAttempt { CoolapkReady.ensure(context) }
                .onSuccess { done ->
                    state = done.state
                    if (done.ok) {
                        readyOk = true
                    } else {
                        failStep = done.failedStep
                        // 界面只显示翻成当前语言的一句人话；原始 kind 与诊断留给技术详情
                        failReason = coolapkReasonText(context, done.reasonKind, done.message)
                        failTech = listOfNotNull(
                            done.reasonKind ?: done.failedStep?.name,
                            done.state.diagnostic,
                        ).joinToString(" | ").ifEmpty { "-" }
                    }
                }
                .onFailure {
                    val kind = it.coolapkKind()
                    failReason = coolapkReasonText(context, kind, it.message)
                    failTech = listOfNotNull(kind, CoolapkCredentialsStore.readDiag())
                        .joinToString(" | ").ifEmpty { "-" }
                }
            // 状态以 probe 为准：ensure 之后本机可能又被别处改过
            state = CoolapkReady.probe(context)
            reloadSnapshot()
            busy = false
        }
    }

    // 从已安装的酷安 App 里读登录态（需要 root）。成功就把 uid 报给用户，失败报 kind。
    fun readFromApp() {
        if (busy) return
        busy = true
        notice = null
        // 用户主动读取必须跳过 60 秒深读缓存，并且先丢掉旧的「已登录」结论：
        // 否则在酷安里退出后再点读取，下面 probe 的只升不降策略会把旧结论又捞回来。
        CoolapkReadyCache.clear()
        scope.launch {
            coolapkAttempt { CoolapkAuthActions.readFromApp(context, force = true) }
                .onSuccess { resolved ->
                    credentials = resolved
                    // 深读结果只活在这次调用里、不落手动配置：不并入缓存的话，
                    // 下面的 probe 只看 prefs，会立刻把刚读到的登录态抹掉
                    val loggedIn = CoolapkCredentialsStore.isLoggedIn(resolved)
                    state = state.copy(
                        loggedIn = loggedIn,
                        identity = if (loggedIn) {
                            resolved.identityTextOrNull() ?: state.identity
                        } else {
                            null
                        },
                        diagnostic = CoolapkCredentialsStore.readDiag(),
                        credentialSource = resolved.source,
                    )
                    // 成功和失败都要落这份结论，避免旧的已登录状态在 probe 时复活
                    CoolapkReadyCache.put(state)
                    val uid = resolved.uid.textOrNull()
                    notice = if (uid == null) {
                        CoolapkNotice(R.string.ai_coolapk_auth_read_ok_unknown_uid)
                    } else {
                        CoolapkNotice(R.string.ai_coolapk_auth_read_ok, uid)
                    }
                }
                .onFailure {
                    notice = CoolapkNotice(
                        R.string.ai_coolapk_auth_read_failed,
                        coolapkReasonText(context, it.coolapkKind(), it.message),
                        isError = true,
                    )
            }
            // 用户主动深读过一次，记下时间，避免紧接着的 ON_RESUME 又走一次 su
            CoolapkReadyCache.markDeepChecked()
            state = CoolapkReady.probe(context)
            busy = false
        }
    }

    // 手写 Cookie 的保存与清除：清除等于写空串，具体语义由凭据层决定。
    fun saveCookie(raw: String, okRes: Int) {
        if (busy) return
        busy = true
        scope.launch {
            coolapkAttempt { CoolapkAuthActions.saveCookie(context, raw) }
                .onSuccess { updated ->
                    // 手动凭据被改写（含清空）后，「已确认登录」的旧结论不再作数：
                    // 丢掉缓存，让下面的 probe 重新判定，必要时再靠 probeDeep 补读本机酷安
                    CoolapkReadyCache.clear()
                    credentials = updated
                    cookieDraft = ""
                    notice = CoolapkNotice(okRes)
                }
                .onFailure {
                    notice = CoolapkNotice(
                        R.string.ai_coolapk_auth_save_failed,
                        coolapkReasonText(context, it.coolapkKind(), it.message),
                        isError = true,
                    )
                }
            state = CoolapkReady.probe(context)
            busy = false
        }
    }

    // 一键按本机信息生成设备码：生成后立刻落盘，否则重启后又回到旧值。
    fun generateDeviceCode() {
        if (busy) return
        busy = true
        scope.launch {
            coolapkAttempt { CoolapkAuthActions.generateDeviceCode(context) }
                .onSuccess { code ->
                    deviceCode = code
                    notice = CoolapkNotice(
                        res = R.string.ai_coolapk_auth_device_generated,
                        group = CoolapkNoticeGroup.DEVICE,
                    )
                }
                .onFailure {
                    notice = CoolapkNotice(
                        res = R.string.ai_coolapk_auth_device_failed,
                        arg = coolapkReasonText(context, it.coolapkKind(), it.message),
                        isError = true,
                        group = CoolapkNoticeGroup.DEVICE,
                    )
                }
            state = CoolapkReady.probe(context)
            busy = false
        }
    }

    // 立即提取签名材料：已缓存时先失效再重取，这样按钮同时充当「重新提取」。
    fun extractBlob() {
        if (busy) return
        busy = true
        scope.launch {
            coolapkAttempt {
                CoolapkAuthActions.extractBlob(context, invalidateFirst = blobCached)
            }
                .onSuccess { status ->
                    blobCached = status.ready
                    blobSource = status.source
                    // 提取失败时 load 会降级用内置数据，这里不能报「提取成功」
                    notice = if (status.source == BlobSource.BUNDLED) {
                        CoolapkNotice(
                            res = R.string.ai_coolapk_auth_blob_bundled_notice,
                            group = CoolapkNoticeGroup.BLOB,
                        )
                    } else {
                        CoolapkNotice(
                            res = R.string.ai_coolapk_auth_blob_ok,
                            arg = status.size.toString(),
                            group = CoolapkNoticeGroup.BLOB,
                        )
                    }
                }
                .onFailure {
                    notice = CoolapkNotice(
                        res = R.string.ai_coolapk_auth_blob_failed,
                        arg = coolapkReasonText(context, it.coolapkKind(), it.message),
                        isError = true,
                        group = CoolapkNoticeGroup.BLOB,
                    )
                }
            state = CoolapkReady.probe(context)
            busy = false
        }
    }

    val creds = credentials
    // 就绪后右侧淡化显示登录身份：优先昵称，没有昵称退到 uid。
    // 深读拿到的身份存在就绪状态里（本机酷安读取路径），手动档的凭据里也有一份，谁先有值用谁
    val identity = state.identity ?: creds?.identityTextOrNull()
    val statusText = when {
        !state.loaded -> stringResource(R.string.ai_coolapk_auth_state_loading)
        state.ready -> stringResource(R.string.ai_coolapk_auth_state_ready)
        // 未安装优先于「缺哪一步」：DEVICE/BLOB 缺失时也不能说成需要 root 授权
        !state.appInstalled -> stringResource(R.string.ai_coolapk_auth_state_not_installed)
        state.missing == CoolapkReadyStep.COOKIE -> stringResource(R.string.ai_coolapk_auth_state_no_login)
        state.missing == CoolapkReadyStep.DEVICE -> stringResource(R.string.ai_coolapk_auth_state_no_device)
        else -> stringResource(R.string.ai_coolapk_auth_state_no_blob)
    }
    val successColor = aiSuccessColor(colorScheme.surface)
    val dotColor = when {
        !state.loaded -> colorScheme.onSurfaceVariantSummary
        state.ready -> successColor
        failReason != null -> colorScheme.error
        // 等待态与 Material 版对齐：共用主题里的琥珀色，不再各自取灰色（P3-33）
        else -> CoolapkDotWaiting
    }
    val sourceText = when {
        creds == null -> stringResource(R.string.ai_coolapk_auth_source_unknown)
        coolapkSourceFromApp(creds.source) -> stringResource(R.string.ai_coolapk_auth_source_app)
        // 手动配置为空（source=none）时不能说成「手动填写」：登录态若来自深读本机酷安，
        // 真实来源就是酷安 App；连登录态都没有，就如实显示未知，别给出误导性的来源
        creds.source == CoolapkCredentialsStore.SOURCE_NONE -> if (state.loggedIn) {
            stringResource(R.string.ai_coolapk_auth_source_app)
        } else {
            stringResource(R.string.ai_coolapk_auth_source_unknown)
        }
        else -> stringResource(R.string.ai_coolapk_auth_source_manual)
    }

    val ready = state.ready
    val readyButtonText = when {
        busy -> stringResource(R.string.ai_coolapk_auth_ready_running)
        ready -> stringResource(R.string.ai_coolapk_auth_ready_done)
        else -> stringResource(R.string.ai_coolapk_auth_ready_now)
    }
    val subIsError = failReason != null
    val subText = when {
        !state.loaded -> ""
        failReason != null -> stringResource(R.string.ai_coolapk_auth_ready_failed, failReason.orEmpty())
        readyOk -> stringResource(R.string.ai_coolapk_auth_ready_ok)
        ready -> stringResource(R.string.ai_coolapk_auth_source, sourceText)
        !state.appInstalled -> stringResource(R.string.ai_coolapk_auth_offline_hint_not_installed)
        else -> stringResource(R.string.ai_coolapk_auth_offline_hint)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // 固定行统一用 spacedBy(8dp) 排版；展开区放到这个 Column 外面，
        // 否则收起后 AnimatedVisibility 仍占一个 0 高度子项，底部会残留 8dp 间距，
        // 看起来像没完全收起（与「查看 N 个步骤」同一处修法）。
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 2.dp),
            thickness = 0.5.dp,
            color = colorScheme.outline.copy(alpha = 0.5f),
        )

        // 抬头行：标题、就绪后的身份、一键就绪挤在同一行右侧。
        // 入口是纯文字，就绪后只换颜色不让位，卡片高度不随状态变化。
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.ai_coolapk_auth_title),
                style = MiuixTheme.textStyles.title4,
                color = colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            RevealAnimatedVisibility(
                visible = ready && identity != null,
                enter = fadeIn(animationSpec = tween(200)),
                exit = fadeOut(animationSpec = tween(120)),
                label = "authIdentityMiuix",
            ) {
                Text(
                    text = identity.orEmpty(),
                    style = MiuixTheme.textStyles.footnote1,
                    // 就绪态的身份用统一成功绿小胶囊：它是卡片里最先被看到的那块
                    color = successColor,
                    maxLines = 1,
                    modifier = Modifier
                        .squircleSurface(color = successColor.copy(alpha = 0.14f), cornerRadius = 10.dp)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            // 就绪时内容区已经写了「已就绪」，右上角不再重复，只留未就绪时的入口
            if (!ready) {
                CoolapkTextActionMiuix(
                    text = readyButtonText,
                    enabled = !busy && state.loaded,
                    onClick = { ensureReady() },
                )
            }
        }

        // 状态行固定 56dp：徽标与两行文案在就绪/未就绪之间只换颜色与图标，
        // 高度恒定，状态一变不会把下面的手动设置整块顶动。
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CoolapkStateBadgeMiuix(ready = ready, color = dotColor)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                AnimatedContent(
                    targetState = statusText,
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
                    label = "authStatusMiuix",
                ) { text ->
                    Text(
                        text = text,
                        style = MiuixTheme.textStyles.body2,
                        color = if (ready) successColor else colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                AnimatedContent(
                    targetState = subText,
                    transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
                    label = "authSubMiuix",
                ) { text ->
                    Text(
                        text = text,
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (subIsError) colorScheme.error else colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 手动设置：整行可点，右侧给展开/收起；展开后横向用满，操作都靠右排进组标题那一行
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .squircleClip(cornerRadius = 10.dp)
                .clickable {
                    haptics.tap()
                    manualExpanded = !manualExpanded
                }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.ai_coolapk_auth_manual_title),
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(
                    if (manualExpanded) {
                        R.string.ai_coolapk_auth_manual_collapse
                    } else {
                        R.string.ai_coolapk_auth_manual_expand
                    },
                ),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.primary,
            )
        }
        }

        // 展开收起带纵向伸缩与淡入淡出；三组材料各自独立，操作结果只挂在对应组下面。
        // 展开时顶部留 8dp，和上面的手动设置行保持原来 spacedBy(8dp) 的间距。
        RevealAnimatedVisibility(
            visible = manualExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 失败原因与原始值都收进这里：主卡片只留一行结论，诊断细节不挤占固定高度
                failReason?.let { reason ->
                    // 「技术详情」折叠区同样不能留在 spacedBy(2dp) 的 Column 里：
                    // 否则技术详情收起后，失败原因块底部仍会多出 2dp 空白。
                    Column {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.ai_coolapk_auth_ready_failed, reason),
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.error,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Spacer(Modifier.weight(1f))
                                CoolapkTextActionMiuix(
                                    text = stringResource(
                                        if (techExpanded) {
                                            R.string.ai_coolapk_auth_manual_collapse
                                        } else {
                                            R.string.ai_coolapk_auth_tech
                                        },
                                    ),
                                    onClick = { techExpanded = !techExpanded },
                                )
                            }
                        }
                        // 技术原因只放原始值：失败 kind、诊断与卡住的那一步，不加新词；
                        // 展开/收起同样走纵向伸缩，和上面的手动设置区一致。
                        RevealAnimatedVisibility(
                            visible = techExpanded,
                            modifier = Modifier.padding(top = 2.dp),
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            Text(
                                text = (failTech ?: reason) + " · " + (failStep?.name ?: "-"),
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }

                CoolapkHintTextMiuix(stringResource(R.string.ai_coolapk_auth_manual_intro))

                CoolapkManualGroupMiuix(
                    title = stringResource(R.string.ai_coolapk_auth_credential_title),
                    usage = stringResource(R.string.ai_coolapk_auth_credential_usage),
                    source = stringResource(R.string.ai_coolapk_auth_credential_source),
                    actions = {
                        CoolapkTextActionMiuix(
                            text = stringResource(R.string.ai_coolapk_auth_credential_read),
                            enabled = !busy,
                            onClick = { readFromApp() },
                        )
                        CoolapkTextActionMiuix(
                            text = stringResource(R.string.ai_coolapk_auth_cookie_clear),
                            enabled = !busy,
                            onClick = { saveCookie("", R.string.ai_coolapk_auth_cookie_cleared) },
                        )
                        CoolapkTextActionMiuix(
                            text = stringResource(R.string.ai_coolapk_auth_cookie_save),
                            enabled = !busy && cookieDraft.isNotBlank(),
                            onClick = {
                                saveCookie(cookieDraft.trim(), R.string.ai_coolapk_auth_cookie_saved)
                            },
                        )
                    },
                ) {
                    CoolapkHintTextMiuix(stringResource(R.string.ai_coolapk_auth_source, sourceText))
                    AppFloatingTextField(
                        value = cookieDraft,
                        onValueChange = { cookieDraft = it },
                        label = stringResource(R.string.ai_coolapk_auth_cookie_placeholder),
                        singleLine = false,
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    CoolapkManualNoticeMiuix(notice, CoolapkNoticeGroup.CREDENTIAL)
                }

                CoolapkManualGroupMiuix(
                    title = stringResource(R.string.ai_coolapk_auth_device_title),
                    usage = stringResource(R.string.ai_coolapk_auth_device_usage),
                    source = stringResource(R.string.ai_coolapk_auth_device_source),
                    actions = {
                        CoolapkTextActionMiuix(
                            text = stringResource(R.string.ai_coolapk_auth_device_regenerate),
                            enabled = !busy,
                            onClick = { generateDeviceCode() },
                        )
                    },
                ) {
                    Text(
                        text = deviceCode.textOrNull()?.let {
                            stringResource(R.string.ai_coolapk_auth_device_current, middleEllipsis(it))
                        } ?: stringResource(R.string.ai_coolapk_auth_device_empty),
                        style = MiuixTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                    CoolapkManualNoticeMiuix(notice, CoolapkNoticeGroup.DEVICE)
                }

                CoolapkManualGroupMiuix(
                    title = stringResource(R.string.ai_coolapk_auth_blob_title),
                    usage = stringResource(R.string.ai_coolapk_auth_blob_usage),
                    source = stringResource(R.string.ai_coolapk_auth_blob_source),
                    actions = {
                        CoolapkTextActionMiuix(
                            text = stringResource(R.string.ai_coolapk_auth_blob_extract),
                            enabled = !busy,
                            onClick = { extractBlob() },
                        )
                    },
                ) {
                    Text(
                        text = stringResource(
                            when {
                                // 内置数据不需要 root，别让用户以为还得去提取一遍
                                blobSource == BlobSource.BUNDLED ->
                                    R.string.ai_coolapk_auth_blob_bundled
                                blobCached -> R.string.ai_coolapk_auth_blob_ready
                                else -> R.string.ai_coolapk_auth_blob_missing
                            },
                        ),
                        style = MiuixTheme.textStyles.footnote1.copy(fontSize = CoolapkHintSp),
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                    CoolapkManualNoticeMiuix(notice, CoolapkNoticeGroup.BLOB)
                }
            }
        }
    }
}

/** 手动设置的说明小字：统一 12sp 与次要色，三组说明不抢正文。 */
@Composable
private fun CoolapkHintTextMiuix(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote1.copy(fontSize = CoolapkHintSp),
        color = colorScheme.onSurfaceVariantSummary,
    )
}

/** 一组材料：标题与右侧操作同一行，下面是用途、获取方式与该组自己的状态内容。 */
@Composable
private fun CoolapkManualGroupMiuix(
    title: String,
    usage: String,
    source: String,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.Bold),
                color = colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            actions()
        }
        CoolapkHintTextMiuix(usage)
        CoolapkHintTextMiuix(source)
        content()
    }
}

/**
 * 纯文字操作入口：没有按钮底色与最小宽度，宽度随文字走。
 *
 * 手动设置里每组的操作都排在组标题右侧，一行放两三个也不会把内容挤到下一行。
 */
@Composable
private fun CoolapkTextActionMiuix(
    text: String,
    enabled: Boolean = true,
    color: Color = colorScheme.primary,
    onClick: () -> Unit,
) {
    val haptics = rememberAiHaptics()
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote1,
        color = if (enabled) color else colorScheme.onSurfaceVariantSummary.copy(alpha = 0.4f),
        modifier = Modifier
            .squircleClip(cornerRadius = 8.dp)
            .clickable(enabled = enabled, onClick = {
                haptics.tap()
                onClick()
            })
            .padding(horizontal = 6.dp, vertical = 3.dp),
    )
}

/**
 * 状态徽标：未就绪是描边圆点，就绪变成实心圆加对勾。
 *
 * 对勾颜色取卡片容器底色，与酷安 MCP 详情页的 CheckCircle 镂空对勾一致：
 * 暗色模式下呈深色对勾，浅色模式下仍是浅色对勾。
 *
 * 尺寸固定 24dp，切换只做颜色过渡与图标淡入淡出：卡片高度不随状态抖动，就绪后也更显眼。
 */
@Composable
private fun CoolapkStateBadgeMiuix(ready: Boolean, color: Color) {
    val fill by animateColorAsState(
        targetValue = if (ready) color else Color.Transparent,
        animationSpec = tween(220),
        label = "authBadgeFillMiuix",
    )
    val ring by animateColorAsState(targetValue = color, animationSpec = tween(220), label = "authBadgeRingMiuix")
    // AiAppCard 默认底色就是 surfaceContainer，取同色即可还原「对勾镂空露出卡片底色」的效果
    val checkTint = MiuixTheme.colorScheme.surfaceContainer
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(fill)
            .then(if (ready) Modifier else Modifier.border(1.5.dp, ring, CircleShape)),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = ready,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(180)) },
            label = "authBadgeIconMiuix",
        ) { isReady ->
            if (isReady) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = checkTint,
                    modifier = Modifier.size(15.dp),
                )
            } else {
                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(ring))
            }
        }
    }
}
/** 只把属于本组的提示挂在组下面，三组各看各的结果。 */
@Composable
private fun CoolapkManualNoticeMiuix(notice: CoolapkNotice?, group: CoolapkNoticeGroup) {
    if (notice != null && notice.group == group) CoolapkNoticeRowMiuix(notice)
}

/** 操作结果一行字：出错用 error 色，成功用主色，和设置页其它提示一致。 */
@Composable
private fun CoolapkNoticeRowMiuix(notice: CoolapkNotice) {
    Text(
        text = notice.arg?.let { stringResource(notice.res, it) } ?: stringResource(notice.res),
        style = MiuixTheme.textStyles.footnote1,
        color = if (notice.isError) colorScheme.error else colorScheme.primary,
    )
}

/** 把异常收成 Result：取消要原样抛出，否则协程作用域会被当成普通失败吞掉。 */
private suspend fun <T> coolapkAttempt(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Throwable) {
    Result.failure(error)
}
