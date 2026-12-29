package com.sukisu.ultra.ai.local.ui

import top.yukonga.miuix.kmp.squircle.squircleClip
import android.content.Context
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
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
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.sukisu.ultra.R
import com.sukisu.ultra.ai.rememberAiHaptics
import com.sukisu.ultra.ai.local.crypto.BlobSource
import com.sukisu.ultra.ai.local.crypto.BlobStatus
import com.sukisu.ultra.ai.local.crypto.CoolapkAuthException
import com.sukisu.ultra.ai.local.CoolapkCredentials
import com.sukisu.ultra.ai.local.CoolapkCredentialsStore
import com.sukisu.ultra.ai.local.CoolapkException
import com.sukisu.ultra.ai.local.CoolapkRuntime
import com.sukisu.ultra.ai.local.crypto.DeviceCode
import com.sukisu.ultra.ai.local.crypto.LibauthBlob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.style.TextOverflow

// 状态点配色与手动档小字字号统一放在 CoolapkThemeTokens.kt，两套皮肤共用同一份

/**
 * 内置本地 MCP 服务要用酷安登录态：uid 与 token 组成的登录凭据、设备标识、V3 签名材料。
 *
 * 这一层只保留三块，任何技术词都不出现在主界面：
 * 第一块是状态点加一行状态描述，第二块是一个「一键就绪」按钮，第三块是默认折叠的手动设置。
 * 真正的解析与落盘仍在 [CoolapkCredentialsStore] / [LibauthBlob] / [DeviceCode] 里，
 * 补齐顺序与每一步的失败原因由 [CoolapkReady] 负责。
 *
 * 进入页面只跑 [CoolapkReady.probe]（只读、不跑 su、不弹授权），随后用 [CoolapkReady.probeDeep] 异步补一次本机登录态；
 * 会写 SharedPreferences、解包 APK 的动作全部收敛到 [CoolapkReady.ensure] 与手动档按钮上。
 */
@Composable
internal fun CoolapkAuthCard(modifier: Modifier = Modifier) {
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
    // 手动档里各操作的结果：只存资源 id，文案留到组合阶段取，切系统语言能立刻跟着变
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
            try {
                val done = CoolapkReady.ensure(context)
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
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                val kind = error.coolapkKind()
                failReason = coolapkReasonText(context, kind, error.message)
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

    // 设备码是只读展示：手动覆盖的入口已去掉，热路径只剩自动生成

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
            coolapkAttempt { CoolapkAuthActions.extractBlob(context, invalidateFirst = blobCached) }
                .onSuccess { status ->
                    blobCached = status.ready
                    blobSource = status.source
                    // 提取失败时 load 会降级用内置数据，这里不能报「提取成功」：用户会以为 root 那一步过了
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
    val dotColor = when {
        !state.loaded -> MaterialTheme.colorScheme.outline
        state.ready -> CoolapkDotReady
        failReason != null -> MaterialTheme.colorScheme.error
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

    // 容器不再描边：改用高一档的容器色 + 与分组卡片一致的 20dp 圆角，让它在「MCP 服务器」大卡片里读起来是一块分组，
    // 而不是又套一个同样粗细的边框盒子（描边在动态取色下还会发灰）。
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            // 固定行统一用 spacedBy(10dp) 排版；展开区放到这个 Column 外面，
            // 否则收起后 AnimatedVisibility 仍占一个 0 高度子项，底部会残留 10dp 间距，
            // 看起来像没完全收起（与「查看 N 个步骤」同一处修法）。
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
            // 抬头行：标题、就绪后的身份、一键就绪挤在同一行右侧。
            // 入口是纯文字，就绪后只换颜色不让位，卡片高度不随状态变化。
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.ai_coolapk_auth_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                RevealAnimatedVisibility(
                    visible = ready && identity != null,
                    enter = fadeIn(animationSpec = tween(200)),
                    exit = fadeOut(animationSpec = tween(120)),
                    label = "authIdentity",
                ) {
                    // 昵称做成绿色小胶囊：就绪态一出现，身份信息是卡片里最先被看到的那块
                    Text(
                        text = identity.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = CoolapkDotReady,
                        maxLines = 1,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(CoolapkDotReady.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                // 就绪时内容区已经写了「已就绪」，右上角不再重复，只留未就绪时的入口
                if (!ready) {
                    CoolapkTextAction(
                        text = readyButtonText,
                        enabled = !busy && state.loaded,
                        onClick = { ensureReady() },
                    )
                }
            }

            // 状态面板：就绪时铺一层很淡的绿底，未就绪铺一层暖黄底，失败原因另有红字，
            // 高度最少 56dp，状态一变不会把下面的手动设置整块顶动。
            val panelColor = when {
                !state.loaded -> MaterialTheme.colorScheme.surfaceContainerLow
                ready -> CoolapkDotReady.copy(alpha = 0.12f)
                else -> CoolapkDotWaiting.copy(alpha = 0.14f)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .squircleClip(20.dp)
                    .background(panelColor)
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CoolapkStateBadge(ready = ready, color = dotColor)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    AnimatedContent(
                        targetState = statusText,
                        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
                        label = "authStatus",
                    ) { text ->
                        Text(
                            text = text,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (ready) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (ready) CoolapkDotReady else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    AnimatedContent(
                        targetState = subText,
                        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
                        label = "authSub",
                    ) { text ->
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (subIsError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

            // 手动设置：整行可点，右侧给展开/收起；展开后横向用满，操作都靠右排进组标题那一行
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .squircleClip(10.dp)
                    .clickable {
                        haptics.tap()
                        manualExpanded = !manualExpanded
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.ai_coolapk_auth_manual_title),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            }

            // 展开时顶部留 10dp，和上面的手动设置行保持原来 spacedBy(10dp) 的间距。
            RevealAnimatedVisibility(
                visible = manualExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier.padding(top = 10.dp),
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
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Spacer(Modifier.weight(1f))
                                    CoolapkTextAction(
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
                            // 展开/收起同样走纵向伸缩，和上面的手动设置区一致
                            RevealAnimatedVisibility(
                                visible = techExpanded,
                                modifier = Modifier.padding(top = 2.dp),
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut(),
                            ) {
                                Text(
                                    text = (failTech ?: reason) + " · " + (failStep?.name ?: "-"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    CoolapkHintText(stringResource(R.string.ai_coolapk_auth_manual_intro))

                    CoolapkManualGroup(
                        title = stringResource(R.string.ai_coolapk_auth_credential_title),
                        usage = stringResource(R.string.ai_coolapk_auth_credential_usage),
                        source = stringResource(R.string.ai_coolapk_auth_credential_source),
                        actions = {
                            CoolapkTextAction(
                                text = stringResource(R.string.ai_coolapk_auth_credential_read),
                                enabled = !busy,
                                onClick = { readFromApp() },
                            )
                            CoolapkTextAction(
                                text = stringResource(R.string.ai_coolapk_auth_cookie_clear),
                                enabled = !busy,
                                onClick = { saveCookie("", R.string.ai_coolapk_auth_cookie_cleared) },
                            )
                            CoolapkTextAction(
                                text = stringResource(R.string.ai_coolapk_auth_cookie_save),
                                enabled = !busy && cookieDraft.isNotBlank(),
                                onClick = {
                                    saveCookie(cookieDraft.trim(), R.string.ai_coolapk_auth_cookie_saved)
                                },
                            )
                        },
                    ) {
                        CoolapkHintText(stringResource(R.string.ai_coolapk_auth_source, sourceText))
                        AppFloatingTextField(
                            value = cookieDraft,
                            onValueChange = { cookieDraft = it },
                            label = stringResource(R.string.ai_coolapk_auth_cookie_placeholder),
                            singleLine = false,
                            minLines = 2,
                            maxLines = 4,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        CoolapkManualNotice(notice, CoolapkNoticeGroup.CREDENTIAL)
                    }

                    CoolapkManualGroup(
                        title = stringResource(R.string.ai_coolapk_auth_device_title),
                        usage = stringResource(R.string.ai_coolapk_auth_device_usage),
                        source = stringResource(R.string.ai_coolapk_auth_device_source),
                        actions = {
                            CoolapkTextAction(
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
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        CoolapkManualNotice(notice, CoolapkNoticeGroup.DEVICE)
                    }

                    CoolapkManualGroup(
                        title = stringResource(R.string.ai_coolapk_auth_blob_title),
                        usage = stringResource(R.string.ai_coolapk_auth_blob_usage),
                        source = stringResource(R.string.ai_coolapk_auth_blob_source),
                        actions = {
                            CoolapkTextAction(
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
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = CoolapkHintSp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        CoolapkManualNotice(notice, CoolapkNoticeGroup.BLOB)
                    }
                }
            }
        }
    }
}

/** 首次进入时读到的三份状态，一起回主线程再落进 Compose state。 */
internal data class CoolapkAuthSnapshot(
    val credentials: CoolapkCredentials,
    val deviceCode: String?,
    val blobCached: Boolean,
    /** 签名材料来源：随包内置还是从酷安 APK 提取；界面据此说明要不要 root */
    val blobSource: BlobSource = BlobSource.NONE,
)

/**
 * 异步操作结果：只存资源 id 与参数，文案留到组合阶段再本地化。
 *
 * group 直接记下这条提示属于手动档的哪一组：以前靠资源 id 反查分组，新增一条文案忘了登记
 * 就会串到凭据组下面，现在构造的地方写清楚，谁也漏不了。
 */
internal data class CoolapkNotice(
    val res: Int,
    val arg: String? = null,
    val isError: Boolean = false,
    val group: CoolapkNoticeGroup = CoolapkNoticeGroup.CREDENTIAL,
)

/**
 * 两套设置页（Material3 与 Miuix）共用的凭据操作。
 *
 * 每个函数自己切到 [Dispatchers.IO]，调用方只要在协程里 await 就行，
 * 不用各写一遍 withContext——两边分头写最容易一边漏掉，主线程被 root 握手卡住。
 * 失败一律抛出（不吞），由各自的界面翻成一行可读提示。
 */
internal object CoolapkAuthActions {
    /** 读本地凭据 + 设备码 + 签名材料状态；设备码与 blob 各自兜底，互不拖累。 */
    suspend fun loadSnapshot(context: Context): CoolapkAuthSnapshot = withContext(Dispatchers.IO) {
        // probe 要求不跑 su，所以这里只读手动配置；本机酷安的登录态由卡片在后台补读
        val creds = CoolapkCredentialsStore.load(context)
        val code = runCatching { CoolapkRuntime.deviceCodeOrThrow(context) }.getOrNull()
        // 只看状态、不触发提取：内置数据直接算就绪，因此没有 root 的新装也能显示「已就绪」
        val blob = runCatching { LibauthBlob.status(context) }.getOrNull()
            ?: BlobStatus(BlobSource.NONE, 0)
        CoolapkAuthSnapshot(creds, code, blob.ready, blob.source)
    }

    /**
     * 从已安装的酷安 App 读登录态（需要 root）。
     *
     * [forProbe] 是静默深读：未装酷安时不允许 spawn su；[force] 是用户主动点「读取」：
     * 必须跳过缓存重新读，否则退出酷安后 60 秒内还会显示旧登录态。
     */
    suspend fun readFromApp(
        context: Context,
        forProbe: Boolean = false,
        force: Boolean = false,
    ): CoolapkCredentials = withContext(Dispatchers.IO) {
        CoolapkCredentialsStore.resolve(
            context,
            allowRootWhenNotInstalled = !forProbe,
            force = force,
        )
    }

    /** 保存或清除手写 Cookie（空串表示清除），返回落盘后的最新凭据。 */
    suspend fun saveCookie(context: Context, raw: String): CoolapkCredentials = withContext(Dispatchers.IO) {
        CoolapkCredentialsStore.saveManualCookie(context, raw)
        CoolapkCredentialsStore.load(context)
    }

    /** 按本机信息生成设备码并立即落盘，返回新值。 */
    suspend fun generateDeviceCode(context: Context): String = withContext(Dispatchers.IO) {
        val code = DeviceCode.fromDevice()
        CoolapkCredentialsStore.saveManualDeviceCode(context, code)
        code
    }

    /** 提取 libauth blob；invalidateFirst 为真时先失效再重取，按钮顺便兼作「重新提取」。 */
    suspend fun extractBlob(context: Context, invalidateFirst: Boolean): BlobStatus =
        withContext(Dispatchers.IO) {
            if (invalidateFirst) LibauthBlob.invalidate(context)
            // load 成功后内存里就有数据，status 会带回真实来源（内置 / 从 APK 提取）
            LibauthBlob.load(context)
            LibauthBlob.status(context)
        }
}

/** 凭据来源是否来自酷安 App：字段可能是枚举也可能是字符串，统一转小写按关键词判断。 */
internal fun coolapkSourceFromApp(source: Any?): Boolean {
    val raw = source.textOrNull()?.lowercase().orEmpty()
    return raw.contains("app") || raw.contains("apk") ||
        raw.contains("device") || raw.contains("extract")
}

@Composable
private fun CoolapkNoticeRow(notice: CoolapkNotice) {
    Text(
        text = notice.arg?.let { stringResource(notice.res, it) } ?: stringResource(notice.res),
        style = MaterialTheme.typography.labelSmall,
        color = if (notice.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
    )
}

/** 手动设置里的说明小字：统一 12sp 与次要色，避免整段说明和正文抢视觉。 */
@Composable
private fun CoolapkHintText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(fontSize = CoolapkHintSp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 一组材料：标题与右侧操作同一行，下面是用途、获取方式与该组自己的状态内容。 */
@Composable
private fun CoolapkManualGroup(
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
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            actions()
        }
        CoolapkHintText(usage)
        CoolapkHintText(source)
        content()
    }
}

/**
 * 纯文字操作入口：没有按钮底色与最小宽度，宽度随文字走。
 *
 * 手动设置里每组的操作都排在组标题右侧，一行放两三个也不会把内容挤到下一行。
 */
@Composable
private fun CoolapkTextAction(
    text: String,
    enabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    val haptics = rememberAiHaptics()
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = if (enabled) color else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
        modifier = Modifier
            .squircleClip(8.dp)
            .clickable(enabled = enabled, onClick = {
                haptics.tap()
                onClick()
            })
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/**
 * 状态徽标：未就绪是描边圆点，就绪变成实心圆加对勾。
 *
 * 对勾颜色取就绪状态面板的底色（绿色半透明层叠在卡片表面上的合成色），与酷安 MCP 详情页
 * 的 CheckCircle 镂空对勾一致：暗色模式下呈深色对勾，浅色模式下仍是浅色对勾。
 *
 * 尺寸固定 24dp，切换只做颜色过渡与图标淡入淡出：卡片高度不随状态抖动，就绪后也更显眼。
 */
@Composable
private fun CoolapkStateBadge(ready: Boolean, color: Color) {
    val fill by animateColorAsState(
        targetValue = if (ready) CoolapkDotReady else Color.Transparent,
        animationSpec = tween(220),
        label = "authBadgeFill",
    )
    val ring by animateColorAsState(targetValue = color, animationSpec = tween(220), label = "authBadgeRing")
    val checkTint = CoolapkDotReady.copy(alpha = 0.12f)
        .compositeOver(MaterialTheme.colorScheme.surfaceContainerHigh)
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
            label = "authBadgeIcon",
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
private fun CoolapkManualNotice(notice: CoolapkNotice?, group: CoolapkNoticeGroup) {
    if (notice != null && notice.group == group) CoolapkNoticeRow(notice)
}

/** 手动设置的三组材料，用来把操作结果提示挂到对应的那一组下面。 */
internal enum class CoolapkNoticeGroup { CREDENTIAL, DEVICE, BLOB }

/** 任意类型的可读文本：null、空白、字符串 null 一律当作没有值。 */
internal fun Any?.textOrNull(): String? =
    this?.toString()?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

/** 失败原因：优先用凭据层定义的 kind，没有就退到异常类名，方便对着日志查。 */
internal fun Throwable.coolapkKind(): String = when (this) {
    is CoolapkAuthException -> kind
    is CoolapkException -> kind
    else -> textOrNull() ?: javaClass.simpleName
}

/** 设备码太长，列表里只留头尾各 8 位，中间省略。 */
internal fun middleEllipsis(raw: String, head: Int = 8, tail: Int = 8): String =
    if (raw.length <= head + tail + 1) raw else raw.take(head) + "…" + raw.takeLast(tail)

/** 把异常收成 Result：取消要原样抛出，runCatching 会连取消一起吞，把协程退出当成操作失败。 */
private suspend fun <T> coolapkAttempt(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Throwable) {
    Result.failure(error)
}
