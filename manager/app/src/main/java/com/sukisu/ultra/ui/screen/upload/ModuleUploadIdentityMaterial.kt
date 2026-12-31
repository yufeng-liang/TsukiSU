package com.sukisu.ultra.ui.screen.upload

import com.sukisu.ultra.ui.component.material.TopBarActionIcon
import com.sukisu.ultra.ui.component.material.TopBarBackButton
import android.content.ClipData
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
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
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.rendered
import com.sukisu.ultra.ui.component.CoolapkUidState
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.TonalCard
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.sukisu.ultra.ui.util.stableNavigationBars
import com.sukisu.ultra.ui.util.stableSafeDrawing

/**
 * 身份页（Material）：与 [ModuleUploadIdentityMiuix] 同一份状态、同一套判据，只换控件。
 *
 * 这一屏只在**手上没有有效令牌**时出现；核验通过就写下九十天的令牌并回列表，
 * 之后每次进来都看不到它（用户只管填模块信息）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModuleUploadIdentityMaterial(
    state: ModuleUploadFormState,
    onExit: () -> Unit,
    onUidChange: (String) -> Unit,
    onRetryUid: () -> Unit,
    onConsentChange: (Boolean) -> Unit,
    onRenewCommit: () -> Unit,
    onClearLevelBlock: () -> Unit,
    onVerify: () -> Unit,
    /** 反查没拿到昵称时，用户手填的上传者署名（与网页端同一个兜底）。 */
    onNicknameChange: (String) -> Unit = {},
    /** 评论区验证模式：文案换到评论区语境，隐藏验证串卡与承诺卡，判据只看 UID。 */
    commentMode: Boolean = false,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val clipboard = LocalClipboard.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val commit = state.identityCommit

    ExpressiveScaffold(
        topBar = {
            // 与「模块与扩展」页同一套大标题顶栏：标题随滚动收起，返回键沿用
            // TopBarBackButton 的统一触控区，不再单独手写 IconButton。
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        stringResource(
                            if (commentMode) R.string.module_verify_title
                            else R.string.module_upload_identity_title,
                        ),
                    )
                },
                navigationIcon = {
                    TopBarBackButton(onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onExit()
                    })
                },
                colors = expressiveTopAppBarColors(),
                windowInsets = WindowInsets.stableSafeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                ),
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            IdentityBarMaterial(
                state = state,
                onVerify = onVerify,
                onClearLevelBlock = onClearLevelBlock,
                commentMode = commentMode,
            )
        },
        contentWindowInsets = WindowInsets.stableSafeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        ),
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .fillMaxHeight()
                .padding(horizontal = 12.dp),
            contentPadding = innerPadding,
        ) {
            item {
                // 这是所有用户都要过的第一道门，进来就先说清楚为什么要这些信息。
                // 视觉借表单顶部汇总卡的语言（强调色图标 + 加粗标题），让它读起来
                // 是「这一屏的说明」，而不是又一张待填表。
                TonalCard(modifier = Modifier.padding(top = 12.dp).fillMaxWidth()) {
                    val accent = if (state.canVerify) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Row(
                        modifier = Modifier.padding(16.dp, 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            modifier = Modifier.size(20.dp),
                            // 问号而不是「已验证的人」：这一格回答的是「为什么要填这些」，
                            // 用人形图标会读成「这里要填身份」，而它上面那张卡才是填的地方。
                            imageVector = Icons.Outlined.HelpOutline,
                            contentDescription = null,
                            tint = accent,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(
                                    if (commentMode) R.string.module_verify_why_title
                                    else R.string.module_upload_identity_why_title,
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(
                                    if (commentMode) R.string.module_verify_why_body
                                    else R.string.module_upload_identity_why_body,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item {
                TonalCard(modifier = Modifier.padding(top = 20.dp).fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SectionLabelMaterial(
                                icon = Icons.Filled.VerifiedUser,
                                text = stringResource(
                                    if (commentMode) R.string.module_verify_uid_section
                                    else R.string.module_upload_section_identity,
                                ),
                                required = true,
                            )
                            // 核实状态挂在标题右侧：这一行高度恒定，输入过程中下面几张卡
                            // 不会因为「正在核实…」冒出来又被收走而上下跳。
                            UidStatusInlineMaterial(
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
                            AppFloatingTextField(
                                value = state.uid,
                                onValueChange = onUidChange,
                                enabled = !state.verifying,
                                label = stringResource(R.string.module_upload_uid),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                // 空态说明挂在输入框下面：没填给「在哪找 UID」，填了形状
                                // 不对给「Must be 4–12 digits」，与 Miuix 侧同一条文案。
                                supportingText = {
                                    if (state.uidState is CoolapkUidState.Empty) {
                                        Text(
                                            stringResource(
                                                if (state.uid.isNotBlank()) {
                                                    R.string.module_upload_uid_invalid
                                                } else {
                                                    R.string.module_upload_uid_hint
                                                },
                                            ),
                                        )
                                    }
                                },
                            )
                            if (verified != null) {
                                UidFoundBadgeMaterial(
                                    avatarUrl = verified.avatar
                                        .ifBlank { state.session?.avatar.orEmpty() },
                                    nickname = verified.nickname,
                                )
                            }
                        }
                        // 评论区验证不涉投稿等级，这句「等级要求」只在上传链路里说。
                        if (!commentMode) {
                            Text(
                                text = stringResource(R.string.module_upload_identity_level),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                            AppFloatingTextField(
                                value = state.manualNickname,
                                onValueChange = onNicknameChange,
                                enabled = !state.verifying,
                                label = stringResource(R.string.mo_up_nickname_label),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                supportingText = {
                                    Text(stringResource(R.string.mo_up_nickname_hint))
                                },
                            )
                        }
                    }
                }
            }

            if (!commentMode && state.session?.level in 0..1) {
                item {
                    // 评论级令牌（mode=comment 签发的）：够点赞评论、不够投稿。摆在身份页
                    // 而不是直接放行进列表：提交会被服务端按等级拒，先说清楚比 403 后猜强。
                    TonalCard(modifier = Modifier.padding(top = 20.dp).fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(16.dp, 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.HelpOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = stringResource(
                                    R.string.module_verify_level_hint,
                                    state.session?.level ?: 0,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                TonalCard(modifier = Modifier.padding(top = 20.dp).fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SectionLabelMaterial(
                            icon = Icons.Filled.VerifiedUser,
                            text = stringResource(R.string.module_upload_identity_commit_title),
                            required = true,
                            // 这一步不是「往框里填字」，是要用户去酷安改签名，所以说「必做」。
                            requiredLabel = stringResource(R.string.module_upload_must_do),
                        )
                        if (commit == null) {
                            Text(
                                text = stringResource(R.string.module_upload_identity_commit_pending),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                        // 长按这串字 = 换一串。界面上不留按钮（那一行本来就挤，
                                        // 而且换串是极少数时刻才需要的事），但也不能没有：这串是
                                        // 公开抄在酷安签名里的，万一被谁抄走抢先换了令牌，用户得有
                                        // 一条自救路径 —— 换一串，旧的承诺立刻作废。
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
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        modifier = Modifier.weight(1f),
                                        text = commit,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    TextButton(onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                        scope.launch {
                                            clipboard.setClipEntry(
                                                ClipEntry(ClipData.newPlainText("identity", commit)),
                                            )
                                            copied = true
                                        }
                                    }) {
                                        Text(
                                            stringResource(
                                                if (copied) R.string.module_upload_identity_commit_copied
                                                else R.string.module_upload_identity_commit_copy,
                                            ),
                                        )
                                    }
                                }
                            }
                            Text(
                                text = stringResource(R.string.module_upload_identity_commit_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (!commentMode) item {
                TonalCard(modifier = Modifier.padding(top = 20.dp).fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp, 12.dp)) {
                        Text(
                            modifier = Modifier.fillMaxWidth(),
                            text = stringResource(R.string.module_upload_identity_pledge_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            modifier = Modifier.padding(top = 6.dp),
                            text = stringResource(R.string.module_upload_identity_pledge_lead),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        PledgeLine(stringResource(R.string.module_upload_identity_pledge_1))
                        PledgeLine(stringResource(R.string.module_upload_identity_pledge_2))
                        PledgeLine(stringResource(R.string.module_upload_identity_pledge_3))
                        Spacer(modifier = Modifier.height(6.dp))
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
                            Checkbox(checked = state.consent, onCheckedChange = null)
                            Text(
                                modifier = Modifier.padding(start = 10.dp),
                                text = stringResource(R.string.module_upload_identity_pledge),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

/**
 * 底部常驻栏：与表单页的 SubmitBarMaterial 同一副骨架——左侧一行状态 hint，右侧「验证身份」。
 *
 * hint 三态：验证中是中性句；还差步骤时用错误色数出差几步；条件都齐了换主色催一下。
 * 按钮不满足条件时仍然画着（只是不可点），否则用户看不出还差什么。
 */
@Composable
private fun IdentityBarMaterial(
    state: ModuleUploadFormState,
    onVerify: () -> Unit,
    onClearLevelBlock: () -> Unit,
    commentMode: Boolean,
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
    // 「等级不够」和「刚失败过」都不是用户的错，但都是「这一枪现在打不出去」的原因。
    // 按钮灰着而不说为什么，用户只会一直点；所以把它们做成 hint 的最高优先级，
    // 并且冷却要给秒数 —— 秒数在走，才看得懂「等一会儿」不是搪塞。
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.verifyCooldownUntil) {
        while (state.verifyCooldownUntil > System.currentTimeMillis()) {
            now = System.currentTimeMillis()
            delay(1_000L)
        }
        now = System.currentTimeMillis()
    }
    val cooldownLeft = ((state.verifyCooldownUntil - now).coerceAtLeast(0L) + 999L) / 1_000L
    val levelBlocked = state.levelBlockedUid.isNotEmpty() && state.levelBlockedUid == state.uid.trim()
    val blocked = levelBlocked || cooldownLeft > 0L
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
        Column {
            if (error != null) {
                Text(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp),
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    // 不截断：失败原因里带着承诺串与「去哪改签名」，截掉尾巴等于把
                    // 用户唯一能照做的那半句藏起来。宁可让这条栏长高一点。
                )
            }
            // 等级不足是用户能自己解决的事（发帖、评论会涨等级），所以必须给一条手动解除的路，
            // 否则这个人就永远停在这一屏 —— 除了卸载重装没有别的出口。解除后不预支判断，
            // 点了还是走一次真实核验。
            if (levelBlocked) {
                TextButton(
                    modifier = Modifier.padding(start = 8.dp),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onClearLevelBlock()
                    },
                ) {
                    Text(stringResource(R.string.module_upload_identity_level_recheck))
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // 键盘弹起时这条栏跟着抬起来，否则「验证身份」会被输入法压住。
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
                    text = when {
                        levelBlocked ->
                            stringResource(R.string.module_upload_identity_level_blocked)
                        cooldownLeft > 0L ->
                            stringResource(R.string.module_upload_identity_cooldown, cooldownLeft)
                        verifying -> stringResource(R.string.module_upload_identity_verifying)
                        commentMode && missing > 0 -> stringResource(R.string.module_verify_uid_missing)
                        commentMode -> stringResource(R.string.module_verify_uid_ready)
                        missing > 0 -> stringResource(R.string.module_upload_identity_missing, missing)
                        else -> stringResource(R.string.module_upload_identity_ready)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    // 等级不足那句偏长，2 行会被截在后半句；这里给到 3 行。
                    maxLines = 3,
                    color = when {
                        blocked -> MaterialTheme.colorScheme.error
                        verifying -> MaterialTheme.colorScheme.onSurfaceVariant
                        missing > 0 -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    },
                )
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onVerify()
                    },
                    // 评论模式的门里没有承诺与验证串，canVerify 那套（含 consent）用不上。
                    enabled = (if (commentMode) state.uidVerified else state.canVerify) && !blocked,
                    modifier = Modifier.height(48.dp),
                ) {
                    if (verifying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                    Text(
                        text = stringResource(
                            if (verifying) R.string.module_upload_identity_verifying
                            else R.string.module_upload_identity_verify,
                        ),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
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
private fun PledgeLine(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = "·",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            modifier = Modifier.padding(start = 8.dp),
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * 验证通过后落在 UID 输入框右侧的那一小块：头像 + 「✓ 已找到」。
 *
 * 不再画成输入框下面的一整行 —— 那一行一出现就把下面几张卡整体往下推。
 */
@Composable
private fun UidFoundBadgeMaterial(avatarUrl: String, nickname: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // 「✓ 已找到」放头像上方先报状态，头像+昵称压轴：视线从确认到看人是自上而下。
        Row(verticalAlignment = Alignment.CenterVertically) {
            VerifiedMark(tint = MaterialTheme.colorScheme.primary, size = 12.dp)
            Text(
                modifier = Modifier.padding(start = 3.dp),
                text = stringResource(R.string.module_upload_identity_uid_found),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        VerifiedAvatar(
            modifier = Modifier.padding(top = 2.dp),
            avatarUrl = avatarUrl,
            tint = MaterialTheme.colorScheme.primary,
            placeholder = MaterialTheme.colorScheme.surfaceContainerHighest,
            avatarSize = 36.dp,
            showMark = false,
        )
        Text(
            modifier = Modifier.padding(top = 2.dp),
            text = nickname,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}


/**
 * 「上传者」标题右侧的核实状态（Material 皮肤）。
 *
 * 只画插曲态；空态与已验证态不占这一格，理由同 Miuix 侧。
 */
@Composable
private fun UidStatusInlineMaterial(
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
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.End,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        CoolapkUidState.NotFound -> Text(
            modifier = modifier,
            text = stringResource(R.string.module_upload_uid_not_found),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.End,
            color = MaterialTheme.colorScheme.error,
        )

        CoolapkUidState.SelfReported -> Text(
            modifier = modifier,
            text = stringResource(R.string.module_upload_uid_self_reported),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.End,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        CoolapkUidState.Unavailable -> Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
        ) {
            Text(
                modifier = Modifier.weight(1f, fill = false),
                text = stringResource(R.string.module_upload_uid_unavailable),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.error,
            )
            TextButton(onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                onRetry()
            }, enabled = !state.submitting) {
                Text(stringResource(R.string.network_retry))
            }
        }

        CoolapkUidState.Empty, is CoolapkUidState.Verified -> Unit
    }
}

