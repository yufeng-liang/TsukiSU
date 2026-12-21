package com.sukisu.ultra.ui.screen.upload

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.GlassBarSurface
import com.sukisu.ultra.ui.component.rendered
import com.sukisu.ultra.ui.component.CoolapkUidState
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import com.sukisu.ultra.ui.theme.miuixSuccessColor
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.component.TopBarVeil
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import com.sukisu.ultra.ui.component.miuix.AppCard
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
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

/**
 * 身份页（Miuix）：上传之前先把「你是谁」这件事一次性办完。
 *
 * 这一屏只在**手上没有有效令牌**时出现。它把原先散落在上传表单里的三件事——填 UID、
 * 抄签名口令、勾承诺——一次性收进来，办完就写下一张九十天的令牌，之后每次进来直接是
 * 列表，用户只管填模块信息。
 *
 * 为什么口令要绑一枚具体的包：[ModuleUploadFormState.verifyItem] 的注释 —— 酷安签名是
 * 公开的，口令只绑 UID 的话，任何看见签名的人都能替别人领令牌。
 */
@Composable
fun ModuleUploadIdentityMiuix(
    state: ModuleUploadFormState,
    onExit: () -> Unit,
    onUidChange: (String) -> Unit,
    onRetryUid: () -> Unit,
    onConsentChange: (Boolean) -> Unit,
    onRenewCommit: () -> Unit,
    onVerify: () -> Unit,
    /** 反查没拿到昵称时，用户手填的上传者署名（与网页端同一个兜底）。 */
    onNicknameChange: (String) -> Unit = {},
    /** 用户自称已经升级到能验证的酷安等级时，清掉「等级不足」的拦截再试一次。 */
    onClearLevelBlock: () -> Unit,
    /** 评论区验证模式：文案换到评论区语境，隐藏验证串卡与承诺卡，判据只看 UID。 */
    commentMode: Boolean = false,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur)
    val barColor = if (backdrop != null) Color.Transparent else colorScheme.surface
    val clipboard = LocalClipboard.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val commit = state.identityCommit

    Scaffold(
        topBar = {
            // 悬浮/自定义背景下顶栏自身没有底色，必须套一层与 AppScaffold 相同的 veil；
            // 否则列表会从透明顶栏底下穿出来（标准样式看不出来，悬浮样式一眼穿帮）。
            TopBarVeil(colorScheme.surface) {
                BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
                    TopAppBar(
                        color = barColor,
                        title = stringResource(
                            if (commentMode) R.string.module_verify_title
                            else R.string.module_upload_identity_title,
                        ),
                        scrollBehavior = scrollBehavior,
                        navigationIcon = {
                            IconButton(onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onExit()
                            }) {
                                Icon(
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
        bottomBar = {
            IdentityBarMiuix(
                state = state,
                onVerify = onVerify,
                onClearLevelBlock = onClearLevelBlock,
                commentMode = commentMode,
                backdrop = backdrop,
            )
        },
        popupHost = { },
        contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout)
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
                    // 一进来就把「为什么要这些信息」讲清楚：这一屏是所有用户都要过的第一道门，
                    // 讲不清就会像在收表。视觉借表单顶部汇总卡的语言（圆角图标块 + 加粗标题），
                    // 让它读起来是「这一屏的说明」，而不是又一张待填表。
                    AppCard(modifier = Modifier.padding(top = 12.dp).fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    // 问号而不是「已验证的人」：这一格回答的是「为什么要填这些」，
                                    // 用人形图标会读成「这里要填身份」，而它下面那张卡才是填的地方。
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Help),
                                    contentDescription = null,
                                    tint = colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = stringResource(
                                        if (commentMode) R.string.module_verify_why_title
                                        else R.string.module_upload_identity_why_title,
                                    ),
                                    style = MiuixTheme.textStyles.headline2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(
                                        if (commentMode) R.string.module_verify_why_body
                                        else R.string.module_upload_identity_why_body,
                                    ),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }

                item {
                    AppCard(modifier = Modifier.padding(top = 20.dp).fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SectionLabelMiuix(
                                    // 身份分组用 miuix 的「身份卡」字形：比 Material 的「持证小人」更贴
                                    // 「这是你的身份信息」，也避免 Miuix 皮肤里混进一套外来的图标轮廓。
                                    symbol = MiuixIcons.Symbol.IdCard,
                                    text = stringResource(
                                        if (commentMode) R.string.module_verify_uid_section
                                        else R.string.module_upload_section_identity,
                                    ),
                                    required = true,
                                )
                                // 核实状态挂在标题右侧：这一行高度恒定，输入过程中下面几张卡
                                // 不会因为「正在核实…」冒出来又被收走而上下跳。
                                UidStatusInlineMiuix(
                                    state = state,
                                    onRetry = onRetryUid,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 8.dp),
                                )
                            }
                            // 头像贴在输入框右侧、「✓ 已找到」悬在头像上方：验证成功
                            // 不再往下多长一行，下面几张卡不会因为这一行冒出来而整体上跳。
                            val verified = state.uidState as? CoolapkUidState.Verified
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TextField(
                                    value = state.uid,
                                    onValueChange = onUidChange,
                                    enabled = !state.verifying,
                                    label = stringResource(R.string.module_upload_uid),
                                    useLabelAsPlaceholder = true,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                )
                                if (verified != null) {
                                    UidFoundBadgeMiuix(
                                        avatarUrl = verified.avatar
                                            .ifBlank { state.session?.avatar.orEmpty() },
                                        nickname = verified.nickname,
                                    )
                                }
                            }
                            // 输入框下面只留空态的填写说明；核实状态已经在标题右侧那一格了。
                            if (verified == null && state.uidState is CoolapkUidState.Empty) {
                                UidStatusRowMiuix(
                                    state = state,
                                    onRetry = onRetryUid,
                                    // 身份页没有「退出验证」——这一屏本来就是因为没有令牌才来的。
                                    onSignOut = null,
                                )
                            }
                            // 昵称兜底：反查得出结论但没拿到名字（查无此人 / 接口抖动 / 后端未接入）时放开手填。
                            // 与网页端同一条出路 —— 能被任何人复核的锚点始终是 UID，
                            // 昵称只是索引里给人看的那行字，不该反过来把真人挡在门外。
                            val needNickname = state.uidState.let {
                                it is CoolapkUidState.NotFound ||
                                    it is CoolapkUidState.Unavailable ||
                                    it is CoolapkUidState.SelfReported
                            }
                            if (!commentMode && needNickname) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TextField(
                                        value = state.manualNickname,
                                        onValueChange = onNicknameChange,
                                        enabled = !state.verifying,
                                        label = stringResource(R.string.mo_up_nickname_label),
                                        useLabelAsPlaceholder = true,
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Text(
                                        text = stringResource(R.string.mo_up_nickname_hint),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                            // 评论区验证不涉投稿等级，这句「等级要求」只在上传链路里说。
                            if (!commentMode) {
                                Text(
                                    text = stringResource(R.string.module_upload_identity_level),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }

                if (!commentMode && state.session?.level in 0..1) {
                    item {
                        // 评论级令牌（mode=comment 签发的）：够点赞评论、不够投稿。摆在身份页
                        // 而不是直接放行进列表：提交会被服务端按等级拒，先说清楚比 403 后猜强。
                        AppCard(modifier = Modifier.padding(top = 20.dp).fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colorScheme.secondaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Help),
                                        contentDescription = null,
                                        tint = colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Text(
                                    text = stringResource(
                                        R.string.module_verify_level_hint,
                                        state.session?.level ?: 0,
                                    ),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }

                if (!commentMode) item {
                    // 「你的验证串」：抄进酷安签名的那一行。它由本机随机生成、只算它的哈希，
                    // 所以签名里公开的只是承诺，别人反推不出验证串，也就领不走你的令牌。
                    // 与「要传的包」无关 —— 旧版挑一枚包当锚点那一步正是为了做到这一点，
                    // 哈希承诺本身就把这件事解决了。
                    AppCard(modifier = Modifier.padding(top = 20.dp).fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SectionLabelMiuix(
                                // 「验证串」本质是一把只在本机生成的密钥，抄进签名里当承诺用；
                                // miuix 的 Key 字形正好对上这层语义。
                                symbol = MiuixIcons.Symbol.Key,
                                text = stringResource(R.string.module_upload_identity_commit_title),
                                required = true,
                                // 这一步不是「往框里填字」，是要用户去酷安改签名，所以说「必做」。
                                requiredLabel = stringResource(R.string.module_upload_must_do),
                            )
                            if (commit == null) {
                                Text(
                                    text = stringResource(R.string.module_upload_identity_commit_pending),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            } else {
                                // 复制后把按钮字样换成「已复制」并自己复原：这片界面没有 Snackbar
                                // 宿主，按下去什么都不变的话，用户只能靠回酷安粘贴一次来验证。
                                var copied by remember(commit) { mutableStateOf(false) }
                                LaunchedEffect(copied) {
                                    if (copied) {
                                        delay(1_600L)
                                        copied = false
                                    }
                                }
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        // 换一串的入口是隐藏的长按，不再画成按钮：这一行本身是
                                        // 「拿去贴签名」的承诺串，旁边挂个「换一串」会让人以为
                                        // 它是个可随时重掷的临时值。但承诺串是公开贴出去的，
                                        // 真泄露时必须留一条自救路径，所以把入口藏进长按里。
                                        // 真等满 3 秒才换。系统长按阈值只有约 0.5 秒，误触一次就把验证串
                                        // 换掉，用户得回酷安重新改签名 —— 这个代价不该由一次手滑决定。
                                        .pointerInput(commit) {
                                            awaitEachGesture {
                                                awaitFirstDown(requireUnconsumed = false)
                                                val heldLongEnough = withTimeoutOrNull(3_000L) {
                                                    // 正常抬起（或手势被别处取消）就算「没按满」。
                                                    waitForUpOrCancellation()
                                                    false
                                                } == null
                                                if (heldLongEnough) {
                                                    onRenewCommit()
                                                    // 手指多半还按着：吃掉剩下的事件，免得再触发一次。
                                                    waitForUpOrCancellation()
                                                }
                                            }
                                        },
                                    // 和卡片底色错开一档（surfaceContainer -> surfaceContainerHighest），
                                    // 跟 Material 的 TonalCard + 内嵌 Surface 一样把这串验证码框出来；
                                    // backgroundAwareColor 保证自定义背景时透明度也跟着卡片走。
                                    color = backgroundAwareColor(colorScheme.surfaceContainerHighest),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            modifier = Modifier.weight(1f),
                                            text = commit,
                                            style = MiuixTheme.textStyles.body1,
                                            fontWeight = FontWeight.Medium,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        // 复制不用 Miuix TextButton（它自带按钮底色和最小尺寸），
                                        // 改成纯文本点击样式，跟验证码同在这块底色区域里。
                                        Text(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable(role = Role.Button) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                                    scope.launch {
                                                        clipboard.setClipEntry(
                                                            ClipEntry(ClipData.newPlainText("identity", commit)),
                                                        )
                                                        copied = true
                                                    }
                                                }
                                                .padding(horizontal = 4.dp, vertical = 6.dp),
                                            text = stringResource(
                                                if (copied) R.string.module_upload_identity_commit_copied
                                                else R.string.module_upload_identity_commit_copy,
                                            ),
                                            style = MiuixTheme.textStyles.body1,
                                            fontWeight = FontWeight.Medium,
                                            color = colorScheme.primary,
                                        )
                                    }
                                }
                                Text(
                                    text = stringResource(R.string.module_upload_identity_commit_hint),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }

                if (!commentMode) item {
                    AppCard(modifier = Modifier.padding(top = 20.dp).fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                modifier = Modifier.fillMaxWidth(),
                                text = stringResource(R.string.module_upload_identity_pledge_title),
                                style = MiuixTheme.textStyles.headline2,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                color = colorScheme.onSurface,
                            )
                            Text(
                                modifier = Modifier.padding(top = 6.dp),
                                text = stringResource(R.string.module_upload_identity_pledge_lead),
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                            PledgeLineMiuix(stringResource(R.string.module_upload_identity_pledge_1))
                            PledgeLineMiuix(stringResource(R.string.module_upload_identity_pledge_2))
                            PledgeLineMiuix(stringResource(R.string.module_upload_identity_pledge_3))
                            Spacer(modifier = Modifier.height(6.dp))
                            // 整行可点：勾选框在左侧、文字占两行时，只点那个小方块太窄。
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .toggleable(
                                        value = state.consent,
                                        enabled = !state.verifying,
                                        role = Role.Checkbox,
                                        onValueChange = {
                                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                            onConsentChange(it)
                                        },
                                    )
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    state = if (state.consent) {
                                        androidx.compose.ui.state.ToggleableState.On
                                    } else {
                                        androidx.compose.ui.state.ToggleableState.Off
                                    },
                                    onClick = null,
                                )
                                Text(
                                    modifier = Modifier.padding(start = 10.dp),
                                    text = stringResource(R.string.module_upload_identity_pledge),
                                    style = MiuixTheme.textStyles.body2,
                                    color = colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }
}

/**
 * 底部常驻栏：与表单页的 SubmitBarMiuix 同一副骨架——左侧一行状态 hint，右侧「验证身份」。
 *
 * hint 三态：验证中是中性句；还差步骤时用错误色数出差几步；条件都齐了换主色催一下。
 * 按钮不满足条件时**仍然画着**（只是不可点）而不是藏起来：藏起来的话，用户看不出还差什么，
 * 只会觉得这一屏没有出口。差哪一项由正文里的必填标记与这条 hint 共同承担。
 */
@Composable
private fun IdentityBarMiuix(
    state: ModuleUploadFormState,
    onVerify: () -> Unit,
    onClearLevelBlock: () -> Unit,
    commentMode: Boolean,
    backdrop: Backdrop? = null,
) {
    val haptic = LocalHapticFeedback.current
    // 评论模式只看「UID 形状对 + 酷安查得到」：这两项是同一个填号动作的先后检查，
    // 不能当成两步甩给用户。验证串与承诺是投稿链路的门槛，那里也不数。
    //
    // 投稿模式**不再**把「本地反查成功」数进来：反查只是省一次往返，它抖了不等于这个人
    // 不存在；网页端同一道门只有「形状 + 承诺」，App 跟着对齐，真查不到由服务端回话。
    val missing = listOf(
        state.uid.trim().length in 4..12,
        if (commentMode) state.uidVerified else true,
        if (commentMode) true else state.identityCommit != null,
        if (commentMode) true else state.consent,
    ).count { !it }
    val verifying = state.verifying
    val error = state.verifyError?.rendered()

    // 冷却剩余秒数随时间走：只在真的处于冷却时起一个每秒一次的 ticker，
    // now 越过截止时间就停（不常驻轮询）。key 用截止时间，换号或被清掉时自动重启。
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.verifyCooldownUntil) {
        val deadline = state.verifyCooldownUntil
        if (deadline <= System.currentTimeMillis()) return@LaunchedEffect
        while (true) {
            now = System.currentTimeMillis()
            if (now >= deadline) break
            delay(1_000L)
        }
    }

    // 等级不足只拦「当时被拒的那个号」：用户填了新号之后不该继续被上一号的拦截压着。
    val levelBlocked = state.levelBlockedUid.isNotEmpty() &&
        state.levelBlockedUid == state.uid.trim()
    val cooldownMillis = (state.verifyCooldownUntil - now).coerceAtLeast(0L)
    val coolingDown = !levelBlocked && cooldownMillis > 0L
    // 向上取整：剩 0.4 秒显示「请 1 秒后再试」，不出现「请 0 秒」。
    val cooldownSeconds = ((cooldownMillis + 999L) / 1_000L).toInt()
    // 优先级：等级不足（要用户去升级，是更根本的阻塞）> 冷却 > 既有三态。
    val hint = when {
        levelBlocked -> stringResource(R.string.module_upload_identity_level_blocked)
        coolingDown -> stringResource(R.string.module_upload_identity_cooldown, cooldownSeconds)
        verifying -> stringResource(R.string.module_upload_identity_verifying)
        commentMode && missing > 0 -> stringResource(R.string.module_verify_uid_missing)
        commentMode -> stringResource(R.string.module_verify_uid_ready)
        missing > 0 -> stringResource(R.string.module_upload_identity_missing, missing)
        else -> stringResource(R.string.module_upload_identity_ready)
    }
    val hintColor = when {
        levelBlocked || coolingDown -> colorScheme.error
        verifying -> colorScheme.onSurfaceVariantSummary
        missing > 0 -> colorScheme.error
        else -> colorScheme.primary
    }
    GlassBarSurface(backdrop = backdrop) {
        Column {
            if (error != null) {
                Text(
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp),
                    text = error,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.error,
                    // 不截断：失败原因里带着承诺串与「去哪改签名」，截掉尾巴等于把
                    // 用户唯一能照做的那半句藏起来。宁可让这条栏长高一点。
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // 键盘弹起时这条栏要跟着抬起来，否则「验证身份」会被输入法压住；
                    // 与 navigationBars 取并集，避免两者叠加出两份留白。
                    .padding(
                        start = 12.dp,
                        end = 12.dp,
                        top = 10.dp,
                        bottom = 10.dp + WindowInsets.navigationBars.union(WindowInsets.ime)
                            .asPaddingValues().calculateBottomPadding(),
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = hint,
                    style = MiuixTheme.textStyles.footnote1,
                    // 等级不足那句偏长，2 行会被截在后半句；这里给到 3 行。
                    maxLines = 3,
                    color = hintColor,
                )
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onVerify()
                    },
                    // 等级不足与冷却期间都点不动：前者要用户先去升等级，后者是服务端
                    // 明确要求「过一会儿再来」，让按钮可点只会再吃一次同样的失败。
                    // 评论模式的门里没有承诺与验证串，canVerify 那套（含 consent）用不上。
                    enabled = (if (commentMode) state.uidVerified else state.canVerify) &&
                        !levelBlocked && !coolingDown,
                    modifier = Modifier.height(48.dp),
                    cornerRadius = 12.dp,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    if (verifying) {
                        CircularProgressIndicator(
                            progress = null,
                            size = 18.dp,
                            strokeWidth = 2.dp,
                        )
                    }
                    Text(
                        text = stringResource(
                            if (verifying) R.string.module_upload_identity_verifying
                            else R.string.module_upload_identity_verify,
                        ),
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            // 「我已升级，重新验证」只有在真被等级拦过时才出现：它是用户的自证入口，
            // 平时摆着会让人以为验证失败是因为等级。
            if (levelBlocked) {
                TextButton(
                    modifier = Modifier
                        .align(Alignment.End)
                        .padding(end = 12.dp, bottom = 6.dp),
                    text = stringResource(R.string.module_upload_identity_level_recheck),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onClearLevelBlock()
                    },
                )
            }
        }
    }
}

/**
 * 承诺卡里的一条：圆点 + 一行正文。
 *
 * 用行内圆点而不是 01/02/03 编号：这套文案要出四语言，编号没有语义；
 * 「三条并列」这件事由圆点和行距就能说清，不必借标签。
 */
@Composable
private fun PledgeLineMiuix(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = "·",
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.primary,
        )
        Text(
            modifier = Modifier.padding(start = 8.dp),
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurface,
        )
    }
}

/**
 * 验证通过后落在 UID 输入框右侧的那一小块：头像 + 「✓ 已找到」。
 *
 * 不再画成输入框下面的一整行 —— 那一行一出现就把下面几张卡整体往下推，
 * 用户正在看「签名」那一行时页面会自己跳一下。
 */
@Composable
private fun UidFoundBadgeMiuix(avatarUrl: String, nickname: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // 「✓ 已找到」放头像上方先报状态，头像+昵称压轴：视线从确认到看人是自上而下。
        Row(verticalAlignment = Alignment.CenterVertically) {
            VerifiedMark(tint = miuixSuccessColor(), size = 12.dp)
            Text(
                modifier = Modifier.padding(start = 3.dp),
                text = stringResource(R.string.module_upload_identity_uid_found),
                style = MiuixTheme.textStyles.footnote2,
                color = miuixSuccessColor(),
            )
        }
        VerifiedAvatar(
            modifier = Modifier.padding(top = 2.dp),
            avatarUrl = avatarUrl,
            tint = miuixSuccessColor(),
            placeholder = colorScheme.surfaceContainer,
            avatarSize = 36.dp,
            showMark = false,
        )
        Text(
            modifier = Modifier.padding(top = 2.dp),
            text = nickname,
            style = MiuixTheme.textStyles.footnote2,
            fontWeight = FontWeight.SemiBold,
            color = miuixSuccessColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}


/**
 * 「上传者」标题右侧的核实状态。
 *
 * 只画插曲态（正在核实 / 查不到 / 服务端未开启 / 暂时不可达）；空态是输入框下面的
 * 填写说明，已验证态已经收进密码框右侧的头像角标，都不占这一格。
 */
@Composable
private fun UidStatusInlineMiuix(
    state: ModuleUploadFormState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    when (state.uidState) {
        CoolapkUidState.Checking -> Text(
            modifier = modifier,
            text = stringResource(
                if (state.sessionChecking) {
                    R.string.module_upload_session_checking
                } else {
                    R.string.module_upload_uid_checking
                },
            ),
            style = MiuixTheme.textStyles.footnote1,
            textAlign = TextAlign.End,
            color = colorScheme.onSurfaceVariantSummary,
        )

        CoolapkUidState.NotFound -> Text(
            modifier = modifier,
            text = stringResource(R.string.module_upload_uid_not_found),
            style = MiuixTheme.textStyles.footnote1,
            textAlign = TextAlign.End,
            color = colorScheme.error,
        )

        CoolapkUidState.SelfReported -> Text(
            modifier = modifier,
            text = stringResource(R.string.module_upload_uid_self_reported),
            style = MiuixTheme.textStyles.footnote1,
            textAlign = TextAlign.End,
            color = colorScheme.onSurfaceVariantSummary,
        )

        CoolapkUidState.Unavailable -> Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            Text(
                modifier = Modifier.weight(1f, fill = false),
                text = stringResource(R.string.module_upload_uid_unavailable),
                style = MiuixTheme.textStyles.footnote1,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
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

        CoolapkUidState.Empty, is CoolapkUidState.Verified -> Unit
    }
}
