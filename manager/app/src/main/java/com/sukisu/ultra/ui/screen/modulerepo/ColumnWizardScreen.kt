@file:Suppress("RETURN_VALUE_NOT_USED", "RETURN_VALUE_NOT_USED_COERCION")

package com.sukisu.ultra.ui.screen.modulerepo

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import nl.dionsegijn.konfetti.compose.KonfettiView
import nl.dionsegijn.konfetti.compose.rememberKonfettiState
import nl.dionsegijn.konfetti.core.Angle
import nl.dionsegijn.konfetti.core.Party
import nl.dionsegijn.konfetti.core.Position
import nl.dionsegijn.konfetti.core.emitter.Emitter
import nl.dionsegijn.konfetti.core.models.Shape
import nl.dionsegijn.konfetti.core.models.Size
import java.util.concurrent.TimeUnit
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.dangerButtonColorsMiuix
import com.sukisu.ultra.ui.component.material.DangerOutlinedButton
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.theme.AiAssistantMaterialTheme
import com.sukisu.ultra.ui.util.findActivity
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.Spacer
import com.sukisu.ultra.data.column.ColumnPreflight
import com.sukisu.ultra.data.column.ColumnHealthCheck
import com.sukisu.ultra.data.column.ColumnHealthReport
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator

import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sukisu.ultra.R
import com.sukisu.ultra.data.column.ColumnCheckIds
import com.sukisu.ultra.data.column.ColumnCheckResult
import com.sukisu.ultra.data.column.ColumnStepStatus
import com.sukisu.ultra.data.column.ColumnStepUiState
import com.sukisu.ultra.data.column.ColumnWizardUiState
import com.sukisu.ultra.data.model.RepoColumnStep
import com.sukisu.ultra.data.model.needsKeybox
import com.sukisu.ultra.data.model.externalAppPackage
import com.sukisu.ultra.data.model.RepoColumnTopic
import com.sukisu.ultra.ui.component.dialog.DestructiveTextButton
import com.sukisu.ultra.ui.component.material.ExpressiveConfirmDialog
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.TonalCard
import com.sukisu.ultra.ui.component.material.TopBarBackButton
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.CodeBlockBackgroundDark
import com.sukisu.ultra.ui.theme.CodeBlockBackgroundLight
import com.sukisu.ultra.ui.theme.CodeBlockBorderLight
import com.sukisu.ultra.ui.theme.CommandHighlightColors
import com.sukisu.ultra.ui.theme.CommandHighlightColorsDark
import com.sukisu.ultra.ui.theme.CommandHighlightColorsLight
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.miuixSuccessColor
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ai.api.UiSemanticColors
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.expandTopBar
import com.sukisu.ultra.ui.util.isUsableTopBarLimit
import com.sukisu.ultra.ui.util.syncAfterListScroll
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator as MiuixCircularProgressIndicator
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MiuixHorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator as MiuixLinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Surface as MiuixSurface
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import com.sukisu.ultra.ui.component.miuix.GlassBarSurface
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.miuix.rememberPageGlassBackdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import com.sukisu.ultra.ui.component.miuix.TopBarIconButton
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop


import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.sukisu.ultra.ui.util.stableSystemBars
import com.sukisu.ultra.ui.util.stableNavigationBarsPadding
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import com.sukisu.ultra.ui.component.miuix.MiuixBackButton

/** 日志默认折叠时露出的行数。够看到「正在做什么 / 为什么失败」，又不至于把步骤列表挤到屏幕外。 */
private const val LOG_COLLAPSED_LINES = 5

/** 步骤 link 写成这个协议时表示「进 AI 助手」，不跳浏览器。 */
private const val COLUMN_LINK_AI = "sukisu://ai"

/** 本地选择 keybox.xml 的大小上限：完整证书链私钥通常在 KiB 级，1 MiB 已留足余量。 */
private const val KEYBOX_MAX_BYTES = 1024 * 1024

/**
 * 读取输入流，最多 [KEYBOX_MAX_BYTES] 字节；返回 null 表示文件超过上限。
 * 不一次性 `readBytes()` 全量读入，避免误选超大文件把内存顶爆。
 */
private fun java.io.InputStream.readKeyboxLimited(): ByteArray? {
    val limit = KEYBOX_MAX_BYTES
    val buffer = ByteArray(limit + 1)
    var read = 0
    while (read <= limit) {
        val n = read(buffer, read, buffer.size - read)
        if (n <= 0) break
        read += n
    }
    return if (read > limit) null else buffer.copyOf(read)
}

/** 过银行 / 金融 App 专题的 id，与索引 json/columns.json 保持一致。 */
private const val COLUMN_TOPIC_PASS_BANK = "pass-bank"

/** 谷歌三绿 / Play Integrity 专题的 id，与索引 json/columns.json 保持一致。 */
private const val COLUMN_TOPIC_PASS_INTEGRITY = "pass-integrity"

/** 步骤说明默认折叠时露出的行数：note 常是一整段，全展开会把卡片撑得比标题高好几倍。 */
private const val NOTE_COLLAPSED_LINES = 3
// Miuix 的文本没有 onTextLayout，只能按字数粗截：13sp 下约 24 字一行，三行约 72 字。
private const val NOTE_COLLAPSED_CHARS = 72

/** 与 `RepoColumnStep.kind` 的取值一致；只有这个类型要在卡片里原文展示命令。 */
private const val STEP_KIND_RUN_COMMAND = "runCommand"

/**
 * 成功的绿。
 *
 * 主题方案里没有语义化的 success token（primary 会跟着用户选的种子色走，选红色时「成功」和「失败」
 * 会撞色），而这一屏的对勾/叉号是用户判断「做没做成」的唯一依据，所以这里固定一档绿，按底色明暗
 * 取深/浅两种，保证两套主题下都有足够对比。
 */
private val SuccessGreenLight = UiSemanticColors.SuccessLight
private val SuccessGreenDark = UiSemanticColors.SuccessDark

/**
 * 专栏专题的执行向导。
 *
 * 与只读的 [ModuleColumnScreen] 只差一件事：这里的每一步都会被真正执行。所以界面守三条规矩：
 * 1. 动手之前先把「要做什么」摆出来（命令原文、说明、风险文案），不当黑盒；
 * 2. 高风险步骤（[RepoColumnStep.confirm] 非空）必须先过一次确认弹窗，确认是用户点的，不是默认值；
 * 3. 失败不自动重试、不自动跳过；执行入口只有底部「一键执行」，步骤卡上不再挂单步按钮。
 */
@Composable
fun ColumnWizardScreen(
    topic: RepoColumnTopic,
    state: ColumnWizardUiState,
    onRollback: () -> Unit,
    onBack: () -> Unit,
    onProvideKeybox: (String) -> String? = { null },
    /** 用户点「升级」：带 force 重跑这一步，覆盖已装的旧版本。 */
    onUpgradeStep: (RepoColumnStep) -> Unit = {},
    /** 一键执行：把不需要人看着的步骤按顺序跑完，遇到需要人工的就停下。 */
    onRunAll: () -> Unit = {},
    /** 一键执行进行中点「停止执行」：只停止后续步骤，已经跑完的保留。 */
    onCancelRunAll: () -> Unit = {},
    /** 勾选 / 取消勾选一个「可选安装」的步骤。 */
    onToggleOptIn: (RepoColumnStep) -> Unit = {},
    /** 用户按提示自己做完了（重启回来 / 装好 APK / 自己确认过），把这一步标成完成。 */
    onMarkDone: (RepoColumnStep) -> Unit = {},
    /** 步骤里挂了「进入 AI 助手」入口时点它：把用户送到助手页发截图排查红项。 */
    onOpenAi: () -> Unit = {},
    /** 预检确认框上点「继续」。 */
    onConfirmPreflight: () -> Unit = {},
    /** 预检确认框上点「取消」。 */
    onDismissPreflight: () -> Unit = {},
    /** 步骤确认框上点「确认执行」。 */
    onConfirmStep: () -> Unit = {},
    /** 步骤确认框上点「不执行」。 */
    onCancelStepConfirm: () -> Unit = {},
    /** 庆祝 overlay 上点「去自检」：跳到自检专题，那里有「进入 AI 助手」可以发截图排查红项。 */
    onOpenSelfCheck: () -> Unit = {},
    /** 关掉庆祝 overlay。 */
    onDismissCelebration: () -> Unit = {},
    /** 重启倒计时卡片上点「立即重启」。 */
    onRebootNow: () -> Unit = {},
    /** 重启倒计时卡片上点「稍后我自己重启」。 */
    onRebootLater: () -> Unit = {},
    /** 主页「接着进行」带过来的步骤 id；命中时给对应步骤卡加深色描边提示。 */
    highlightStepId: String = "",
    /** 体检明细里点「更新密钥」：重新拉取并写入 keybox.xml。 */
    onUpdateKeybox: () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    // 测试专用：长按顶栏标题打开预览菜单。庆祝动画和重启倒计时都要跑完整个专题才会出现，
    // 而验收时不能真的执行隐藏步骤（会改设备、会重启），所以留一个只播 UI、不碰设备的入口。
    var showTestMenu by remember { mutableStateOf(false) }
    var previewCelebrate by remember { mutableStateOf(false) }
    var previewCountdown by remember { mutableStateOf(-1) }
    LaunchedEffect(previewCountdown) {
        if (previewCountdown > 0) {
            kotlinx.coroutines.delay(1_000)
            previewCountdown -= 1
        } else if (previewCountdown == 0) {
            previewCountdown = -1
        }
    }

    // 两套皮肤各自实现：这里不是换皮那么简单，卡片的构造、按钮的语义在两种设计语言里不一样，
    // 与其在一个函数里层层 if，不如两份实现共用同一批回调（升级 / 标记完成 / 回滚 / 一键执行）。
    Box(modifier = Modifier.fillMaxSize()) {
        when (LocalUiMode.current) {
            UiMode.Miuix -> ColumnWizardScreenMiuix(
            topic = topic,
            state = state,
            onRollback = onRollback,
            onBack = onBack,
            onProvideKeybox = onProvideKeybox,
            onUpgradeStep = onUpgradeStep,
            onRunAll = onRunAll,
            onCancelRunAll = onCancelRunAll,
            onToggleOptIn = onToggleOptIn,
            onMarkDone = onMarkDone,
            onOpenAi = onOpenAi,
            highlightStepId = highlightStepId,
            onUpdateKeybox = onUpdateKeybox,
            onLongPressTitle = { showTestMenu = true },
        )

        UiMode.Material -> ColumnWizardScreenMaterial(
            topic = topic,
            state = state,
            onRollback = onRollback,
            onBack = onBack,
            onProvideKeybox = onProvideKeybox,
            onUpgradeStep = onUpgradeStep,
            onRunAll = onRunAll,
            onCancelRunAll = onCancelRunAll,
            onToggleOptIn = onToggleOptIn,
            onMarkDone = onMarkDone,
            onOpenAi = onOpenAi,
            highlightStepId = highlightStepId,
            onUpdateKeybox = onUpdateKeybox,
            onLongPressTitle = { showTestMenu = true },
        )
    }
        // 环境自检跑完的轻提示：不弹庆祝（这个专题不改设备），但要让用户知道结束了。
        RevealAnimatedVisibility(
            visible = state.selfCheckHint,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 96.dp),
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
        ) {
            // Miuix 模式下整棵树里没有 MaterialTheme，这里直接写 Material 组件会落回框架默认色板
            // （就是那个紫底），所以和预检框一样套一层 AiAssistantMaterialTheme：Material 下直通，Miuix 下生成同源色板。
            AiAssistantMaterialTheme {
                Surface(
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shape = RoundedCornerShape(24.dp),
                    shadowElevation = 6.dp,
                ) {
                    Text(
                        text = stringResource(R.string.column_self_check_done),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
    // 预检框两套皮肤共用同一份文案，但组件分开：Miuix 走 OverlayDialog + 玻璃表面，
    // Material 走 AlertDialog。主题包装放进各自分支里，避免 Miuix 内容被多套一层 MD3 主题。
    var lastPreflight by remember { mutableStateOf(state.preflight) }
    if (state.preflight != null) lastPreflight = state.preflight
    lastPreflight?.let { plan ->
        ColumnPreflightDialog(
            show = state.preflight != null,
            plan = plan,
            onConfirm = onConfirmPreflight,
            onDismiss = onDismissPreflight,
        )
    }
    // 一键执行跑到带 confirm 的高危步骤时，只弹一次确认；确认后继续跑剩下的步骤。
    var lastStepConfirm by remember { mutableStateOf(state.stepConfirm) }
    if (state.stepConfirm != null) lastStepConfirm = state.stepConfirm
    lastStepConfirm?.let { request ->
        WizardConfirmDialog(
            show = state.stepConfirm != null,
            title = request.title,
            message = request.message,
            confirmText = stringResource(R.string.column_step_confirm_run),
            dismissText = stringResource(R.string.column_step_confirm_cancel),
            onConfirm = {
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                onConfirmStep()
            },
            onDismiss = onCancelStepConfirm,
        )
    }
    // 跑完整个专题的庆祝：这是全流程唯一值得打断一次的地方，所以做成全屏而不是内联卡片。
    // 和重启倒计时一样套 AiAssistantMaterialTheme：它在 Miuix 模式下生成同源调色板。
    if (state.celebrate || previewCelebrate) {
        AiAssistantMaterialTheme {
            ColumnCelebrationOverlay(
                // 两个会庆祝的专题各用各的说法：日光说「日用环境」，三绿说「谷歌三绿」，
                // 用户一眼能对上自己刚跑完的是哪个专题。
                title = when (state.topicId) {
                    COLUMN_TOPIC_PASS_BANK -> stringResource(R.string.column_celebrate_title_day)
                    COLUMN_TOPIC_PASS_INTEGRITY -> stringResource(R.string.column_celebrate_title_integrity)
                    else -> stringResource(R.string.column_celebrate_title)
                },
                onOpenSelfCheck = {
                    // 预览态只关预览：既不能跳走，也不能碰真实的庆祝状态。
                    if (previewCelebrate) {
                        previewCelebrate = false
                    } else {
                        onOpenSelfCheck()
                    }
                },
                onDismiss = {
                    if (previewCelebrate) {
                        previewCelebrate = false
                    } else {
                        onDismissCelebration()
                    }
                },
            )
        }
    }
    // 重启前倒计时：手机突然黑屏会让人以为死机了，所以先明说「X 秒后重启」并给两个出口。
    val countdownSeconds = if (previewCountdown >= 0) previewCountdown else state.rebootCountdown
    if (countdownSeconds >= 0) {
        AiAssistantMaterialTheme {
            RebootCountdownOverlay(
                seconds = countdownSeconds,
                // 预览模式下这两个按钮只关预览，绝不能落到真实回调（那里会真的让设备重启）。
                onRebootNow = {
                    if (previewCountdown >= 0) previewCountdown = -1 else onRebootNow()
                },
                onRebootLater = {
                    if (previewCountdown >= 0) previewCountdown = -1 else onRebootLater()
                },
            )
        }
    }
    // 测试菜单：长按顶栏标题才会出现，正式流程永远碰不到。
    run {
        WizardConfirmDialog(
            show = showTestMenu,
            title = stringResource(R.string.column_wizard_test_title),
            message = stringResource(R.string.column_wizard_test_body),
            confirmText = stringResource(R.string.column_wizard_test_celebrate),
            dismissText = stringResource(R.string.column_wizard_test_countdown),
            onConfirm = {
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                showTestMenu = false
                previewCelebrate = true
            },
            onDismiss = {
                showTestMenu = false
                previewCountdown = 10
            },
        )
    }
}

/**
 * 向导里的通用二次确认框（步骤确认、测试菜单共用）。
 *
 * Miuix 皮肤走 OverlayDialog + 玻璃表面：玻璃档自动变成玻璃弹窗，标准档退回 library 的
 * 实底，与全 App 其余 80 处弹窗同一套口径；Material 皮肤保持原来的 AlertDialog。
 */
@Composable
private fun WizardConfirmDialog(
    show: Boolean = true,
    title: String,
    message: String,
    confirmText: String,
    dismissText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    // 回滚这类不可撤销的操作要把确认键标红，否则「回滚」和「继续」长得一样安全。
    destructive: Boolean = false,
) {
    if (LocalUiMode.current == UiMode.Miuix) {
        MiuixAnimatedOverlayDialog(
            show = show,
            title = title,
            surface = miuixGlassDialogSurface(),
            motion = miuixGlassDialogMotion(),
            onDismissRequest = onDismiss,
        ) { onDismiss, dismissAfter ->
            MiuixText(message, style = MiuixTheme.textStyles.body2)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MiuixTextButton(
                    dismissText,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                if (destructive) {
                    DestructiveTextButton(
                        text = confirmText,
                        onClick = { dismissAfter { onConfirm() } },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    MiuixTextButton(
                        confirmText,
                        onClick = { dismissAfter { onConfirm() } },
                        modifier = Modifier.weight(1f),
                        colors = MiuixButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    } else if (show) {
        AiAssistantMaterialTheme {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(text = title) },
                text = { Text(text = message) },
                confirmButton = {
                    if (destructive) {
                        TextButton(
                            onClick = onConfirm,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                        ) { Text(text = confirmText) }
                    } else {
                        TextButton(onClick = onConfirm) { Text(text = confirmText) }
                    }
                },
                dismissButton = { TextButton(onClick = onDismiss) { Text(text = dismissText) } },
            )
        }
    }
}

/**
 * 全屏自绘浮层（庆祝、重启倒计时）里的卡片底板。
 *
 * 玻璃档走官方 `glassPanel`，采样当前页面的录制层，卡片会像其他玻璃弹窗一样透出下层的
 * 模糊内容；不满足玻璃条件（标准档、关模糊、设备不支持、没有采样源）时，`fallback`
 * 直接铺原来的实底颜色，观感与改动前一致。
 *
 * 这里不用 `miuixGlassDialogSurface()`：那个返回的是 OverlayDialog 的 surface 槽位，
 * 而这两个浮层是自带黑色全屏遮罩的自绘 `Dialog`，只需要一个「玻璃卡片」修饰符。
 */
@Composable
private fun Modifier.glassOverlayCard(corner: Dp, shape: RoundedCornerShape, fallbackColor: Color): Modifier {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val backdrop = rememberPageGlassBackdrop()
    return this
        .clip(shape)
        .glassPanel(
            backdrop = backdrop,
            shape = GlassShape(corner),
            style = GlassDefaults.style(isDark),
            material = GlassMaterials.puredThinGlass(isDark),
            stroke = GlassEdgeStrokes.forTheme(isDark),
            shading = false,
            fallback = Modifier.background(fallbackColor),
        )
}

/**
 * 重启前的倒计时提示。
 *
 * 只说三件事：几秒后重启、为什么要重启（让隐藏配置生效）、重启完回来自动接着跑。
 * 两个按钮给用户掌控感：「立即重启」和「稍后我自己重启」（后者之后打开 App 会自动续跑）。
 */
@Composable
private fun RebootCountdownOverlay(
    seconds: Int,
    onRebootNow: () -> Unit,
    onRebootLater: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .wrapContentHeight()
                .glassOverlayCard(
                    corner = 24.dp,
                    shape = RoundedCornerShape(24.dp),
                    fallbackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = seconds.toString(),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.reboot_countdown_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.reboot_countdown_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onRebootNow()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = RoundedCornerShape(23.dp),
                ) {
                    Text(stringResource(R.string.reboot_countdown_now), style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onRebootLater()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.reboot_countdown_later),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * 专题跑完后的全屏庆祝。
 *
 * 只讲两件用户关心的事：①这套配置已经装好了；②去自检看实际效果，报红就发截图给 AI 助手。
 * 不写「全部成功」「100% 通过」这类我们没法保证的话——红不红要跑完自检才知道。
 */
@Composable
private fun ColumnCelebrationOverlay(
    title: String,
    onOpenSelfCheck: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val konfetti = rememberKonfettiState()
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    var shown by remember { mutableStateOf(false) }

    // 彩带配色跟主题走，再补三枚固定亮色。不用纯绿 / 纯红：这两个色在本 App 里已经有
    // 「通过 / 失败」的语义，撒进庆祝画面会被读错。
    val partyColors = remember(colors.primary, colors.tertiary) {
        listOf(
            colors.primary.toArgb(),
            colors.tertiary.toArgb(),
            0xFFFCE18A.toInt(),
            0xFFFF726D.toInt(),
            0xFFB48DEF.toInt(),
        )
    }
    // 第一波：从卡片背后向上炸开，星形 + 方形 + 圆形混着撒，铺满整屏。
    val burst = remember(partyColors) {
        Party(
            speed = 12f,
            maxSpeed = 34f,
            damping = 0.88f,
            spread = 360,
            colors = partyColors,
            position = Position.Relative(0.5, 0.34),
            size = listOf(Size.SMALL, Size.MEDIUM, Size.LARGE),
            shapes = listOf(Shape.Square, Shape.Circle, Shape.Polygon.STAR),
            timeToLive = 2800L,
            emitter = Emitter(duration = 140, TimeUnit.MILLISECONDS).max(140),
        )
    }
    // 第二波：延迟一点从屏幕顶端往下飘，卡片出现之后画面里还有东西在动，不会一下子静掉。
    val rain = remember(partyColors) {
        Party(
            speed = 0f,
            maxSpeed = 16f,
            damping = 0.94f,
            angle = Angle.BOTTOM,
            spread = 70,
            colors = partyColors,
            position = Position.Relative(0.5, -0.08),
            size = listOf(Size.SMALL, Size.MEDIUM),
            shapes = listOf(Shape.Square, Shape.Circle),
            timeToLive = 3400L,
            delay = 320,
            emitter = Emitter(duration = 1100, TimeUnit.MILLISECONDS).perSecond(85),
        )
    }
    // 系统里关了「动画时长缩放」（无障碍设置）就不撒彩带，只留一次静态呈现。
    val reduceMotion = remember(context) {
        runCatching {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }

    LaunchedEffect(Unit) {
        shown = true
        if (reduceMotion) return@LaunchedEffect
        konfetti.start(burst)
        kotlinx.coroutines.delay(120)
        konfetti.start(rain)
    }

    val cardScale by animateFloatAsState(
        targetValue = if (shown) 1f else 0.72f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 360f),
        label = "celebration-card",
    )
    val emojiScale by animateFloatAsState(
        targetValue = if (shown) 1f else 0.2f,
        animationSpec = spring(dampingRatio = 0.38f, stiffness = 240f),
        label = "celebration-emoji",
    )
    val emojiTilt by animateFloatAsState(
        targetValue = if (shown) 0f else -22f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 150f),
        label = "celebration-tilt",
    )
    // 卡片背后一圈呼吸光晕：给「这一刻」一点重量，透明度压得很低，不抢文字对比度。
    val glow = rememberInfiniteTransition(label = "celebration-glow")
    val glowAlpha by glow.animateFloat(
        initialValue = 0.14f,
        targetValue = 0.32f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "celebration-glow-alpha",
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f))) {
            // 彩带画在卡片下面：粒子从卡片背后飞出来，不会糊住文字。
            KonfettiView(state = konfetti, modifier = Modifier.fillMaxSize())
            Box(
                modifier = Modifier.fillMaxSize().clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onDismiss()
                },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = 32.dp)
                        .graphicsLayer {
                            scaleX = cardScale
                            scaleY = cardScale
                        }
                        .clickable(enabled = false) {}
                        .glassOverlayCard(
                            corner = 28.dp,
                            shape = RoundedCornerShape(28.dp),
                            fallbackColor = colors.surface,
                        ),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 30.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Box(
                                modifier = Modifier
                                    .size(104.dp)
                                    .background(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                colors.primary.copy(alpha = glowAlpha),
                                                Color.Transparent,
                                            ),
                                        ),
                                        shape = CircleShape,
                                    ),
                            )
                            Text(
                                text = "\uD83C\uDF89",
                                modifier = Modifier.graphicsLayer {
                                    scaleX = emojiScale
                                    scaleY = emojiScale
                                    rotationZ = emojiTilt
                                },
                                fontSize = 60.sp,
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.column_celebrate_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        Spacer(Modifier.height(22.dp))
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onOpenSelfCheck()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            shape = RoundedCornerShape(23.dp),
                        ) {
                            Text(stringResource(R.string.column_celebrate_self_check))
                        }
                        Spacer(Modifier.height(6.dp))
                        TextButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.column_celebrate_done))
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Miuix 皮肤
//
// 下面这一组和上面对应位置的 Material 版一一对应（命名带 Miuix 后缀），行为、文案、状态机完全一样，
// 只把外壳换成 Miuix 的语言：AppScaffold / TopAppBar 做骨架，AppCard 做卡片，
// MiuixButton / TextButton 做动作，颜色全部取自 MiuixTheme.colorScheme。
// ---------------------------------------------------------------------------------------------

// 顶栏同步工具（程序化滚动后对齐玻璃带）统一放在 ui/util/MiuixTopBarSync.kt，
// 设置页、配色页、助手设置页走的是同一套逻辑。

/**
 * Miuix 皮肤下的执行向导。
 *
 * 与 Material 版共用同一套状态、同一批回调，只换外壳。两个对话框（高风险步骤确认、一键执行预检）
 * 由 [WizardConfirmDialog] / [ColumnPreflightDialog] 按皮肤内部分发：Miuix 侧走 OverlayDialog +
 * 玻璃表面，玻璃档下自动变玻璃，标准档退回实底；Material 侧仍是 AlertDialog。
 */
@Composable
private fun ColumnWizardScreenMiuix(
    topic: RepoColumnTopic,
    state: ColumnWizardUiState,
    onRollback: () -> Unit,
    onBack: () -> Unit,
    onProvideKeybox: (String) -> String?,
    onUpgradeStep: (RepoColumnStep) -> Unit,
    onRunAll: () -> Unit,
    onCancelRunAll: () -> Unit,
    onToggleOptIn: (RepoColumnStep) -> Unit,
    onMarkDone: (RepoColumnStep) -> Unit,
    onOpenAi: () -> Unit,
    highlightStepId: String = "",
    onUpdateKeybox: () -> Unit = {},
    onLongPressTitle: () -> Unit = {},
) {
    val colorScheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scrollBehavior = MiuixScrollBehavior()
    // 自定义背景图开着时，顶栏要透明、列表要挂上 backdrop，底图才透得上来。
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val backdrop = rememberBlurBackdrop(LocalEnableBlur.current)
    val barColor = if (backdrop != null || hasCustomBackground) {
        Color.Transparent
    } else {
        colorScheme.surface
    }
    val layoutDirection = LocalLayoutDirection.current

    // 以 topic.steps 的顺序为准，state 只提供状态：ViewModel 还没把状态铺开时（刚进页面、状态被重建），
    // 列表照样完整，「开始第一步」也能点；否则会出现「专题有 8 步、界面一片空白」的假死。
    // hidden 步骤是备选方案（例如 TEESimulator 装不上时才用的 OhMyKeymint），不占界面位置。
    val orderedStates = topic.steps.filter { !it.hidden }.map { step ->
        state.stepStates.firstOrNull { it.step.id == step.id } ?: ColumnStepUiState(step = step)
    }
    // start() 挂在 LaunchedEffect 上，首帧拿到的还是上一个专题的 state；先只画体检骨架，
    // 等状态就位再铺列表，否则体检卡异步插到最前面时 LazyColumn 会把原来的第一项钉在原地，
    // 看起来就是「进来不在设备初检」，顶栏也跟着进入收起态、整条变透明。
    val stateReady = state.topicId == topic.id
    // 未勾选的可选步骤不进进度分母：用户明确不装时，底栏不该再显示一格永远完不成的进度。
    val progressStates = orderedStates.filter { it.status == ColumnStepStatus.SUCCESS || it.status == ColumnStepStatus.SKIPPED || !it.step.optIn || it.step.id in state.optedIn }
    val total = progressStates.size
    val finished = progressStates.count {
        it.status == ColumnStepStatus.SUCCESS || it.status == ColumnStepStatus.SKIPPED
    }
    val started = progressStates.any { it.status != ColumnStepStatus.PENDING }

    // 卡片里不再有单步执行入口：执行统一走底部「一键执行」，高危步骤的确认也由
    // runAll 里的 confirmStepBeforeRunning 负责，这一屏不需要再维护单步确认状态。
    var logExpanded by rememberSaveable { mutableStateOf(false) }

    // 专题里带 ${keybox} 占位（或声明了直链）时，没有可用的密钥材料就走不到最后一步。
    // 商店只把用户选中的文件原样交给执行器写进设备，不保存、不转存、不上传。
    val needsKeybox = remember(topic) { topic.needsKeybox() }
    // 「需要密钥材料」卡片只在预取已经有结论、确实没拿到时才出现：预取还在路上就显示的话，
    // 从专栏页点进来会先闪一下再自己消失（专栏页现在会预热，正常路径里它根本不该出现）。
    val showKeyboxCard = needsKeybox && !state.keyboxReady && state.keyboxPrefetchDone
    // 列表状态按专题隔离，且不恢复上次的滚动位置：重新进入专题时从第一项「设备初检」开始。
    val leadingItemCount =
        (if (topic.id != "self-check" && (state.healthScanning || state.health != null)) 1 else 0) +
            (if (showKeyboxCard) 1 else 0) +
            (if (state.error.isNotEmpty()) 1 else 0)
    // 进屏落在哪一项：主页「接着进行」带了目标步骤时，建表就落在这一项上。
    // 以前是「先画在顶部、再 animateScrollToItem 滑过去」——滑动那几百毫秒里顶栏还挂着大标题，
    // 看上去就是「页面先闪一下顶部，标题才滞后收起」。改用初始下标后，第一帧就在目标位置。
    val entryStepIndex = if (stateReady && highlightStepId.isNotEmpty()) {
        orderedStates.indexOfFirst { it.step.id == highlightStepId }
    } else {
        -1
    }
    val listState = remember(topic.id, stateReady) {
        LazyListState(
            firstVisibleItemIndex = if (entryStepIndex >= 0) leadingItemCount + entryStepIndex else 0,
        )
    }
    LaunchedEffect(topic.id, highlightStepId, stateReady) {
        // 状态没就位时列表里只有一张骨架，这时候滚到步骤下标会落到不存在的项上。
        if (!stateReady) return@LaunchedEffect
        if (highlightStepId.isEmpty()) {
            // 没有指定高亮就老老实实从第一项「设备初检」开始，别带着上一屏的滚动位置进来。
            listState.scrollToItem(0, 0)
            scrollBehavior.expandTopBar()
            return@LaunchedEffect
        }
        val stepIndex = orderedStates.indexOfFirst { it.step.id == highlightStepId }
        if (stepIndex >= 0) {
            val target = leadingItemCount + stepIndex
            // 建表时已经落在这项上；这里兜住「建表后又插了一张卡」的错位，落位用的仍是瞬时跳转。
            if (listState.firstVisibleItemIndex != target) listState.scrollToItem(target)
            // 程序化滚动不走嵌套滚动，顶栏收不到事件：大标题还挂着、玻璃带亮度停在 0，
            // 内容就直接穿在标题下面。这里一次写成「已收起」，和搜索设置页的跳转同一套做法。
            // 先等顶栏量出收起上限，否则这一写会被跳过（首帧就白跳了）。
            if (awaitTopBarLimit { scrollBehavior.state.heightOffsetLimit }) {
                scrollBehavior.syncAfterListScroll(listState)
            }
        }
    }
    var keyboxError by remember { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboxPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytesResult = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)
                        ?.use { input -> input.readKeyboxLimited() }
                        ?: throw java.io.IOException("openInputStream returned null")
                }
            }
            val bytes = bytesResult.getOrNull()
            when {
                bytes == null && bytesResult.isFailure ->
                    keyboxError = context.getString(R.string.column_wizard_keybox_read_failed_empty_or_permission)
                bytes == null ->
                    keyboxError = context.getString(R.string.column_wizard_keybox_too_large)
                bytes.isEmpty() ->
                    keyboxError = context.getString(R.string.column_wizard_keybox_read_failed_empty_or_permission)
                else -> {
                    val text = bytes.toString(Charsets.UTF_8)
                    keyboxError = if (text.isBlank()) {
                        context.getString(R.string.column_wizard_keybox_read_failed_empty_or_permission)
                    } else {
                        onProvideKeybox(text) ?: ""
                    }
                }
            }
        }
    }

    // 单步执行入口已收起（执行统一走底部「一键执行」），所以这里不再留单步的确认弹窗：
    // 高危步骤的确认由 runAll 里的 confirmStepBeforeRunning 负责。

    AppScaffold(
        topBar = {
            BlurredBar(backdrop) {
                Box(
                    modifier = Modifier.pointerInput(Unit) {
                        detectTapGestures(onLongPress = { onLongPressTitle() })
                    },
                ) {
                TopAppBar(
                    title = topic.title,
                    color = barColor,
                    navigationIcon = {
                        MiuixBackButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onBack()
                            },
                            minWidth = 36.dp,
                            minHeight = 36.dp,
                            tint = colorScheme.onBackground,
                        )
                    },
                    actions = {},
                    scrollBehavior = scrollBehavior,
                )
                }
            }
        },
        bottomBar = {
            // 状态没就位时先不挂操作条：那会儿进度还是空的，点「一键执行」会拿别人的状态开跑。
            if (!state.done && stateReady) {
                WizardBottomBarMiuix(
                    total = total,
                    finished = finished,
                    started = started,
                    running = state.running,
                    onRunAll = onRunAll,
                    onCancelRunAll = onCancelRunAll,
                    backdrop = backdrop,
                )
            }
        },
        popupHost = {},
        // 左右让给系统栏与挖孔；上下由顶栏、列表 contentPadding 与底部操作条各自负责，
        // 否则列表会被顶栏和导航栏各让一次，页面上下多出一截空白。
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents
            .only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    // 顶栏的收起动画要靠 nestedScroll 连接列表的滚动：漏了它顶栏就钉死不动。
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = PaddingValues(
                    start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
                    end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
                    top = innerPadding.calculateTopPadding() + 12.dp,
                    bottom = innerPadding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                overscrollEffect = null,
            ) {
                if (!stateReady) {
                    // 状态还没铺开：只留一张体检骨架，别把上一个专题的步骤先画出来。
                    item(key = "wizard-pending") {
                        ColumnHealthCardMiuix(report = null, scanning = true)
                    }
                    return@LazyColumn
                }
                // 环境自检专题本身就是用检测软件做全面体检，再放一张自检卡就重复了。
                if (topic.id != "self-check" && (state.healthScanning || state.health != null)) {
                    // 体检期间也占住卡片位置：骨架高度接近完成态，结果出来时下方内容不会突然跳一下。
                    item(key = "wizard-health") {
                        ColumnHealthCardMiuix(
                            report = if (state.healthScanning) null else state.health,
                            scanning = state.healthScanning,
                            keyboxAgeDays = state.keyboxAgeDays,
                            keyboxUpdating = state.keyboxUpdating,
                            onUpdateKeybox = onUpdateKeybox,
                        )
                    }
                }
                if (showKeyboxCard) {
                    item(key = "wizard-keybox") {
                        WizardKeyboxCardMiuix(
                            error = keyboxError,
                            onPick = {
                                keyboxError = ""
                                keyboxPicker.launch(
                                    arrayOf(
                                        "text/xml",
                                        "application/xml",
                                        "text/plain",
                                        "application/octet-stream",
                                    ),
                                )
                            },
                        )
                    }
                }
                if (state.error.isNotEmpty()) {
                    item(key = "wizard-error") { WizardErrorBannerMiuix(state.error) }
                }
                if (orderedStates.isEmpty()) {
                    item(key = "wizard-empty") {
                        MiuixText(
                            text = stringResource(R.string.column_wizard_empty),
                            color = colorScheme.onSurfaceVariantSummary,
                            fontSize = 14.sp,
                        )
                    }
                }
                itemsIndexed(orderedStates, key = { _, it -> it.step.id }) { index, uiState ->
                    WizardStepCardMiuix(
                        index = index + 1,
                        uiState = uiState,
                        busy = state.running,
                        installed = externalAppPackage(uiState.step).isEmpty() && uiState.step.source.packageName.trim() in state.installedApps,
                        optedIn = uiState.step.id in state.optedIn,
                        onToggleOptIn = { onToggleOptIn(uiState.step) },
                        onUpgrade = { onUpgradeStep(uiState.step) },
                        onMarkDone = { onMarkDone(uiState.step) },
                        onOpenAi = onOpenAi,
                        highlighted = highlightStepId.isNotEmpty() && uiState.step.id == highlightStepId,
                    )
                }
                if (state.log.isNotEmpty()) {
                    item(key = "wizard-log") {
                        WizardLogCardMiuix(
                            log = state.log,
                            expanded = logExpanded,
                            onToggle = { logExpanded = !logExpanded },
                        )
                    }
                }
                if (state.done || state.stepStates.any { it.status != ColumnStepStatus.PENDING }) {
                    item(key = "wizard-checks") {
                        WizardChecksCardMiuix(
                            checks = state.checks,
                            onRollback = onRollback,
                            busy = state.running,
                        )
                    }
                }
            }
        }
    }
}

/** 设备现状体检卡（Miuix）。只提示「之前配过一部分」，绝不用来决定跳过哪一步。 */
@Composable
private fun ColumnHealthCardMiuix(
    report: ColumnHealthReport?,
    scanning: Boolean = report == null,
    /** 现有 keybox.xml 的天数；-1 = 没检测到，不显示「多久前更新」。 */
    keyboxAgeDays: Int = -1,
    keyboxUpdating: Boolean = false,
    onUpdateKeybox: () -> Unit = {},
) {
    // 与 Material 版同一套交互：默认只给结论，点标题行展开九项明细。
    var expanded by rememberSaveable { mutableStateOf(false) }
    val colorScheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    AppCard(
        // 高度只由内容决定：以前整张卡固定 150dp 最小高度，完成后「还有 N 项未通过」下面
        // 会剩一条空白。骨架自己撑住同样的高度，切换时用 animateContentSize 平滑收拢。
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        insideMargin = PaddingValues(16.dp),
        // 整张卡连带 16dp 内边距都是开合区：点卡片边缘也要能收起来，
        // 只在内容区挂 clickable 的话，四周那一圈是按不动的。
        // 卡内的「更新密钥」按钮自己吃掉点击，不受影响。
        onClick = if (!scanning && report != null) {
            {
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                expanded = !expanded
            }
        } else {
            null
        },
    ) {
        if (scanning || report == null) {
            ColumnHealthScanningMiuix()
        } else {
            RevealAnimatedVisibility(visible = !scanning, enter = fadeIn(tween(220))) {
                // 开合由外层卡片的 onClick 负责（覆盖整卡），这里不再自己挂 clickable。
                Column(modifier = Modifier.fillMaxWidth()) {
                    val missing = report.checks.filter { !it.passed }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MiuixText(
                            text = stringResource(R.string.column_health_title_short),
                            modifier = Modifier.weight(1f),
                            color = colorScheme.onSurface,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        MiuixText(
                            text = stringResource(R.string.column_health_total, report.totalCount),
                            color = colorScheme.primary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        MiuixText(
                            text = " · ",
                            color = colorScheme.onSurfaceVariantSummary,
                            fontSize = 13.sp,
                        )
                        MiuixText(
                            text = stringResource(R.string.column_health_passed, report.passedCount),
                            color = successGreenMiuix(),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.width(4.dp))
                        // 和步骤卡的折叠箭头同尺寸（20dp）、同颜色（onSurfaceVariantSummary），
                        // 同一屏里的两个折叠指示器不该一大一小、一主色一灰。
                        TriangleArrow(
                            expanded = expanded,
                            tint = colorScheme.onSurfaceVariantSummary,
                            size = 20.dp,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    HealthLevelRowMiuix(
                        ok = report.dayLevelReady,
                        title = stringResource(R.string.column_health_day_level),
                        okText = stringResource(R.string.column_health_ready),
                        noText = stringResource(R.string.column_health_not_ready),
                    )
                    Spacer(Modifier.height(6.dp))
                    HealthLevelRowMiuix(
                        ok = report.integrityLevelReady,
                        title = stringResource(R.string.column_health_integrity_level),
                        okText = stringResource(R.string.column_health_ready),
                        noText = stringResource(R.string.column_health_not_ready),
                    )
                    RevealAnimatedVisibility(
                        visible = expanded,
                        enter = expandVertically(animationSpec = tween(220)) + fadeIn(tween(220)),
                        exit = shrinkVertically(animationSpec = tween(220)) + fadeOut(tween(160)),
                    ) {
                        Column {
                            Spacer(Modifier.height(10.dp))
                            MiuixHorizontalDivider()
                            Spacer(Modifier.height(8.dp))
                            report.checks.forEachIndexed { index, check ->
                                if (index > 0) Spacer(Modifier.height(6.dp))
                                HealthCheckDetailRowMiuix(
                                    check = check,
                                    keyboxAgeDays = keyboxAgeDays,
                                    keyboxUpdating = keyboxUpdating,
                                    onUpdateKeybox = onUpdateKeybox,
                                )
                            }
                        }
                    }
                    RevealAnimatedVisibility(
                        visible = !expanded,
                        enter = expandVertically(animationSpec = tween(220)) + fadeIn(tween(220)),
                        exit = shrinkVertically(animationSpec = tween(220)) + fadeOut(tween(160)),
                    ) {
                        Column {
                            Spacer(Modifier.height(8.dp))
                            MiuixText(
                                text = if (missing.isEmpty()) {
                                    stringResource(R.string.column_health_all_pass)
                                } else {
                                    stringResource(R.string.column_health_missing_hint, missing.size)
                                },
                                color = colorScheme.onSurfaceVariantSummary,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 体检中的骨架（Miuix）：标题行 + 小进度圈 + 三条灰条，整体高度贴近完成态。 */
@Composable
private fun ColumnHealthScanningMiuix() {
    val colorScheme = MiuixTheme.colorScheme
    // 骨架自己占住完成态的高度（150dp − 卡片内边距 16dp×2），切换时外框不会突然跳。
    Column(modifier = Modifier.fillMaxWidth().heightIn(min = 118.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiuixText(
                text = stringResource(R.string.column_health_title_short),
                modifier = Modifier.weight(1f),
                color = colorScheme.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            MiuixCircularProgressIndicator(
                progress = null,
                size = 16.dp,
                strokeWidth = 2.dp,
            )
            Spacer(Modifier.width(6.dp))
            MiuixText(
                text = stringResource(R.string.column_health_scanning),
                color = colorScheme.onSurfaceVariantSummary,
                fontSize = 13.sp,
            )
        }
        Spacer(Modifier.height(12.dp))
        HealthSkeletonBarMiuix(0.6f)
        Spacer(Modifier.height(8.dp))
        HealthSkeletonBarMiuix(0.45f)
        Spacer(Modifier.height(8.dp))
        HealthSkeletonBarMiuix(0.7f)
    }
}

@Composable
private fun HealthSkeletonBarMiuix(widthFraction: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(14.dp)
            .squircleBackground(MiuixTheme.colorScheme.surfaceContainerHigh, 4.dp),
    )
}

/** 明细里的一行（Miuix）：通过/未通过图标 + 探针原话。 */
@Composable
private fun HealthCheckDetailRowMiuix(
    check: ColumnHealthCheck,
    keyboxAgeDays: Int = -1,
    keyboxUpdating: Boolean = false,
    onUpdateKeybox: () -> Unit = {},
) {
    val colorScheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    // 三档：未通过=红叉，通过但有提醒=黄感叹号（如 keybox 很久没更新），其余=绿勾。
    val warnTint = if (isInDarkTheme()) {
        UiSemanticColors.WarningContentDark
    } else {
        UiSemanticColors.WarningContentLight
    }
    val tint = when {
        !check.passed -> colorScheme.error
        check.warning -> warnTint
        else -> successGreenMiuix()
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        MiuixIcon(
            imageVector = when {
                !check.passed -> Icons.Rounded.Close
                check.warning -> Icons.Rounded.Warning
                else -> Icons.Rounded.CheckCircle
            },
            contentDescription = null,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(14.dp),
            tint = tint,
        )
        MiuixText(
            text = check.detail.ifEmpty {
                stringResource(
                    if (check.passed) R.string.column_wizard_check_pass else R.string.column_wizard_check_fail,
                )
            },
            modifier = Modifier.weight(1f),
            color = colorScheme.onSurfaceVariantSummary,
            fontSize = 13.sp,
        )
        // 只有 keybox 这一行能「就地更新」：它是一份会过期的外部材料，其余探针看的是装没装。
        if (check.id == ColumnCheckIds.KEYBOX) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (keyboxAgeDays >= 0) {
                    MiuixText(
                        text = stringResource(R.string.column_keybox_age, keyboxAgeDays),
                        color = colorScheme.onSurfaceVariantSummary,
                        fontSize = 11.sp,
                    )
                }
                if (keyboxUpdating) {
                    MiuixText(
                        text = stringResource(R.string.column_keybox_updating),
                        color = colorScheme.onSurfaceVariantSummary,
                        fontSize = 11.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    MiuixCircularProgressIndicator(
                        progress = null,
                        size = 16.dp,
                        strokeWidth = 2.dp,
                    )
                } else {
                    MiuixTextButton(
                        text = stringResource(R.string.column_keybox_update),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onUpdateKeybox()
                        },
                        // 这是个附在小字右端的小动作，不该和页面主按钮一样大：
                        // 高度收到 28dp、左右留白 10dp，视觉上挂在说明文字旁边。
                        minWidth = 0.dp,
                        minHeight = 28.dp,
                        insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        colors = MiuixButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}

/** 体检卡里的一条「档位是否就绪」。 */
@Composable
private fun HealthLevelRowMiuix(ok: Boolean, title: String, okText: String, noText: String) {
    val colorScheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (ok) colorScheme.primary else colorScheme.outline),
        )
        MiuixText(
            text = title,
            modifier = Modifier.weight(1f),
            color = colorScheme.onSurface,
            fontSize = 14.sp,
        )
        MiuixText(
            text = if (ok) okText else noText,
            color = if (ok) colorScheme.primary else colorScheme.onSurfaceVariantSummary,
            fontSize = 13.sp,
        )
    }
}

/** 密钥材料提示卡（Miuix）。用户选自己信任的那份 keybox.xml，说明它会被写到哪里。 */
@Composable
private fun WizardKeyboxCardMiuix(error: String, onPick: () -> Unit) {
    val colorScheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(16.dp),
    ) {
        MiuixText(
            text = stringResource(R.string.column_wizard_keybox_title),
            color = colorScheme.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        MiuixText(
            text = stringResource(R.string.column_wizard_keybox_body),
            color = colorScheme.onSurfaceVariantSummary,
            fontSize = 13.sp,
        )
        if (error.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            MiuixText(text = error, color = colorScheme.error, fontSize = 13.sp)
        }
        Spacer(Modifier.height(12.dp))
        MiuixButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                onPick()
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            MiuixText(text = stringResource(R.string.column_wizard_keybox_pick), fontSize = 15.sp)
        }
    }
}

/** 全局错误条（Miuix）：例如密钥拉取失败导致整个专题都跑不下去，说清原因比让每步各自报错有用。 */
@Composable
private fun WizardErrorBannerMiuix(message: String) {
    val colorScheme = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .squircleClip(12.dp)
            .background(colorScheme.errorContainer),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MiuixIcon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colorScheme.error,
            )
            MiuixText(
                text = message,
                modifier = Modifier.weight(1f),
                color = colorScheme.error,
                fontSize = 13.sp,
            )
        }
    }
}

/**
 * 步骤卡（Miuix）。
 *
 * 和 Material 版同样的信息密度：状态图标、标题、kind 标签、状态文字、说明（超 3 行折叠）、
 * 官方入口、升级提示、失败原因；命令原文单独占一整行，免得在窄列里折行。
 *
 * 卡片里没有「执行 / 跳过」：执行统一走底部「一键执行」，卡片只展示状态。
 */
@Composable
private fun WizardStepCardMiuix(
    index: Int,
    uiState: ColumnStepUiState,
    busy: Boolean,
    installed: Boolean,
    optedIn: Boolean,
    onToggleOptIn: () -> Unit,
    onUpgrade: () -> Unit,
    onMarkDone: () -> Unit,
    onOpenAi: () -> Unit,
    highlighted: Boolean = false,
) {
    val colorScheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    // 「打开官方页面」要用它 startActivity；Composable 里取一次，别在 onClick 里取。
    val context = LocalContext.current
    val step = uiState.step
    val skipped = uiState.status == ColumnStepStatus.SKIPPED
    val statusColor = wizardStatusColorMiuix(uiState.status)
    // note 常是整段说明，全展开会把卡片撑得很高：默认只看 3 行，超出时才给「展开 / 收起」。
    var noteExpanded by rememberSaveable(step.id) { mutableStateOf(false) }
    // 按真实排版判断是否被截断：MiuixText 不透出 onTextLayout，这里改用 BasicText 拿 hasVisualOverflow，
    // 否则「字符数没超阈值、但排版超过 3 行」的 note 会被永久截断且没有展开入口。
    var noteOverflowsMiuix by rememberSaveable(step.id) { mutableStateOf(false) }
    val noteCanExpand = noteExpanded || noteOverflowsMiuix
    val noteArrowRotation by animateFloatAsState(
        targetValue = if (noteExpanded) 180f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "wizardNoteArrowMiuix",
    )
    // 外部 App 检测步骤不代用户执行：卡片只留「打开应用」和「进入 AI 助手」两个入口。
    val externalPackage = externalAppPackage(step)
    // 外部 App 检测步骤永远不算“已安装”：它要用户自己去 App 里跑，装了也不代表完成。
    val effectivelyInstalled = installed && externalPackage.isEmpty()

    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (highlighted) {
                    Modifier.squircleBorder(2.dp, colorScheme.primary, 16.dp)
                } else {
                    Modifier
                },
            ),
        insideMargin = PaddingValues(16.dp),
        // 卡片只展示状态，执行统一走底部「一键执行」；点标题不触发任何动作。
        // 但整张卡（含 16dp 内边距）都是「展开 / 收起说明」的触发区：
        // 说明被折叠时用户会习惯性点正文，只在右上角留一个 32dp 的箭头太小。
        onClick = if (noteCanExpand) {
            {
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                noteExpanded = !noteExpanded
            }
        } else {
            null
        },
    ) {
        // 可选步骤的勾选框放到卡片左上角：不占标题行宽度，序号才能和普通步骤对齐。
        // 已经装好的步骤不再给这个勾选框：它会直接跳过，「纳入一键执行」勾不勾都没意义。
        if (step.optIn && uiState.status == ColumnStepStatus.PENDING && !effectivelyInstalled) {
            Row(
                modifier = Modifier.padding(bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                CompactCheckbox(
                    checked = optedIn,
                    enabled = !busy,
                    accent = colorScheme.primary,
                    outline = colorScheme.outline,
                    checkColor = colorScheme.onPrimary,
                    onToggle = onToggleOptIn,
                )
                MiuixText(
                    text = stringResource(R.string.column_wizard_opt_in),
                    color = colorScheme.onSurfaceVariantSummary,
                    fontSize = 11.sp,
                )
            }
        }
        // 标题行：序号/状态徽章 + 标题。卡片本体不可点，执行一律走底部「一键执行」，
        // 避免误触某张卡就开跑；卡里只有右上展开箭头和蓝色文字入口是可点的。
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StepBadgeMiuix(index = index, status = uiState.status, installed = effectivelyInstalled)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MiuixText(
                    text = step.title,
                    color = colorScheme.onSurface,
                    // 和 Material 皮肤（bodyLarge = 16sp）对齐：步骤标题落在 body1 档，
                    // 刚好比卡内分区标题（14sp 加粗）高一级。15sp 不在 Miuix 的字号档位上。
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (skipped) TextDecoration.LineThrough else null,
                )
                // 元信息压成一行：动作类型 · 状态 · 可选。
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    MiuixText(
                        text = stepKindLabel(step.kind),
                        color = colorScheme.onSurfaceVariantSummary,
                        fontSize = 11.sp,
                    )
                    MiuixText(
                        text = "·",
                        color = colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f),
                        fontSize = 11.sp,
                    )
                    MiuixText(
                        text = if (effectivelyInstalled && uiState.status == ColumnStepStatus.PENDING) {
                            stringResource(R.string.column_wizard_installed)
                        } else {
                            stringResource(statusLabel(uiState.status))
                        },
                        color = if (effectivelyInstalled && uiState.status == ColumnStepStatus.PENDING) {
                            successGreenMiuix()
                        } else {
                            statusColor
                        },
                        fontSize = 11.sp,
                    )
                    // 「已安装」后面直接接「将跳过」：以前下面另起一行重复一遍
                    // 「已安装 装春秋检测，将跳过」，同一个结论说了两次。
                    if (effectivelyInstalled && uiState.status == ColumnStepStatus.PENDING) {
                        MiuixText(
                            text = "·",
                            color = colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f),
                            fontSize = 11.sp,
                        )
                        MiuixText(
                            text = stringResource(R.string.column_wizard_will_skip),
                            color = successGreenMiuix(),
                            fontSize = 11.sp,
                        )
                    }
                    if (step.optional) {
                        MiuixText(
                            text = "·",
                            color = colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f),
                            fontSize = 11.sp,
                        )
                        MiuixText(
                            text = stringResource(R.string.module_column_step_optional),
                            color = colorScheme.onSurfaceVariantSummary,
                            fontSize = 11.sp,
                        )
                    }
                }
                if (step.note.isNotEmpty()) {
                    BasicText(
                        text = step.note,
                        style = MiuixTheme.textStyles.body2.copy(
                            color = colorScheme.onSurfaceVariantSummary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        ),
                        maxLines = if (noteExpanded) Int.MAX_VALUE else NOTE_COLLAPSED_LINES,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { if (!noteExpanded) noteOverflowsMiuix = it.hasVisualOverflow },
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(animationSpec = tween(220)),
                    )
                }
                // 外部 App 检测步骤：只给入口，不代用户执行；两个入口并排，省一行高度。
                if (externalPackage.isNotEmpty() || step.link.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        if (externalPackage.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .squircleClip(4.dp)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                        openInstalledApp(context, externalPackage) { onMarkDone() }
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                MiuixText(
                                    text = stringResource(R.string.column_wizard_open_chunqiu),
                                    color = colorScheme.primary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                MiuixIcon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                        // 官方只肯走群/网盘发的检测器（春秋），商店给不了直链，但能把官方入口摆出来；
                        // 链接来自索引仓，只放行 http/https，点了也只是打开浏览器，不执行任何东西。
                        if (step.link.isNotEmpty()) {
                            // 与 Material 版同一套：sukisu://ai 是站内「进入 AI 助手」，其余按外链处理。
                            val isAiEntry = step.link == COLUMN_LINK_AI
                            Row(
                                modifier = Modifier
                                    .squircleClip(4.dp)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                        if (isAiEntry) {
                                            onOpenAi()
                                        } else {
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(step.link)))
                                            }
                                        }
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                MiuixText(
                                    text = if (isAiEntry) {
                                        stringResource(R.string.column_wizard_open_ai)
                                    } else {
                                        step.linkLabel.ifBlank { stringResource(R.string.column_wizard_open_link) }
                                    },
                                    color = colorScheme.primary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                MiuixIcon(
                                    imageVector = if (isAiEntry) {
                                        Icons.Rounded.AutoAwesome
                                    } else {
                                        Icons.AutoMirrored.Rounded.OpenInNew
                                    },
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }
                // 已装但上游有新版：跳过不等于「已经是最新」。只有用户点这里才会带 force
                // 覆盖安装——向导不会替他把旧模块换掉。
                uiState.upgrade?.let { upgrade ->
                    MiuixTextButton(
                        text = stringResource(
                            R.string.column_wizard_upgrade,
                            upgrade.latestVersion,
                        ),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onUpgrade()
                        },
                        enabled = !busy,
                        minWidth = 0.dp,
                        minHeight = 36.dp,
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        colors = MiuixButtonDefaults.textButtonColorsPrimary(),
                    )
                }
                if (uiState.message.isNotEmpty() && externalPackage.isEmpty()) {
                    MiuixText(
                        text = uiState.message,
                        color = statusColor,
                        fontSize = 13.sp,
                    )
                }
                // 卡片里不再挂「执行 / 跳过」：执行统一走底部「一键执行」，步骤卡只展示状态与说明。
                // 只保留「我已处理」：手动步骤（askUser/verify）需要用户确认后才能继续。
                if (!busy && externalPackage.isEmpty() && (
                        uiState.status == ColumnStepStatus.NEEDS_USER ||
                            uiState.status == ColumnStepStatus.FAILED
                        )
                ) {
                    val doneShape = RoundedCornerShape(50)
                    Row(
                        modifier = Modifier
                            .clip(doneShape)
                            .background(colorScheme.primary.copy(alpha = 0.10f))
                            .border(1.dp, colorScheme.primary.copy(alpha = 0.30f), doneShape)
                            .clickable(enabled = !busy) {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onMarkDone()
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        MiuixIcon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = colorScheme.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        MiuixText(
                            text = stringResource(R.string.column_wizard_done_step),
                            color = colorScheme.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
            if (step.note.isNotEmpty() && noteCanExpand) {
                // 展开/收起指示器放在标题行最右侧：不再和正文抢宽度，箭头随状态旋转。
                // 它只是个指示器（整张卡都能点），所以自己不再挂 clickable，
                // 免得同一个手势被箭头和卡片各处理一次。
                Box(
                    modifier = Modifier
                        .align(Alignment.Top)
                        .size(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    TriangleArrow(
                        expanded = noteExpanded,
                        // 和其它卡的折叠箭头同一个颜色档，不再单独用主色抢视线。
                        tint = colorScheme.onSurfaceVariantSummary,
                        size = 20.dp,
                    )
                }
            }
        }
        // 命令原文单独占一整行：右侧按钮占掉宽度后，窄列里折行的 shell 命令既难读也容易被误抄。
        if (step.kind == STEP_KIND_RUN_COMMAND && step.command.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            CommandBlockMiuix(command = step.command)
        }
    }
}

/**
 * 等顶栏量出自己的收起上限。
 *
 * `rememberTopAppBarState()` 的初始上限是 -Float.MAX_VALUE 这种哨兵值，真正的高度要等
 * 顶栏完成一次布局才写进来。瞬时跳转写在 LaunchedEffect 里，往往比那次布局还早，
 * 这时候去写 heightOffset 只会被跳过 —— 表现就是「已经跳到位了，大标题还挂着」。
 */
private suspend fun awaitTopBarLimit(limit: () -> Float): Boolean =
    withTimeoutOrNull(600L) {
        snapshotFlow(limit).first { it.isUsableTopBarLimit() }
    } != null

/** 步骤状态图标（Miuix）：空心圆 / 转圈 / 绿勾 / 红叉 / 灰色横线 / 人形。 */
/**
 * 步骤徽章（Miuix）：待执行时显示序号，其余状态显示对应图标。
 *
 * 以前一律画空心圆，和可选步骤的 Checkbox 并排就成了「两个圆圈」，看不出哪个是序号。
 */
@Composable
private fun StepBadgeMiuix(index: Int, status: ColumnStepStatus, installed: Boolean = false) {
    val colorScheme = MiuixTheme.colorScheme
    Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        when (status) {
            // 已经装好的步骤不用再点执行，直接把序号换成对勾。
            ColumnStepStatus.PENDING -> if (installed) {
                MiuixIcon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = successGreenMiuix(),
                )
            } else Box(
                modifier = Modifier
                    // 序号圆与「打勾」圆同一档大小：CheckCircle 是 32dp 的图标盒，圆本身只占
                    // 24 单位网格里的 20 单位（≈27dp），所以实心圆取 28dp 才和勾同宽。
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                MiuixText(
                    text = index.toString(),
                    color = colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            ColumnStepStatus.RUNNING -> MiuixCircularProgressIndicator(
                progress = null,
                size = 32.dp,
                strokeWidth = 3.dp,
            )

            ColumnStepStatus.SUCCESS -> MiuixIcon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = successGreenMiuix(),
            )

            ColumnStepStatus.FAILED -> MiuixIcon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = colorScheme.error,
            )

            ColumnStepStatus.SKIPPED -> Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                MiuixText(
                    text = index.toString(),
                    color = colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            ColumnStepStatus.NEEDS_USER -> MiuixIcon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = colorScheme.primary,
            )
        }
    }
}

/** 命令高亮的调色板与代码块底色集中在 theme 层 [com.sukisu.ultra.ui.theme.CodeBlockPalette] 定义。 */

/**
 * 给 shell 命令做简单高亮：命令名、选项、路径、管道符分别用不同颜色。
 * 只按空格切 token，不追求完整 shell 语法；用于展示已足够。
 */
private fun highlightCommand(command: String, colors: CommandHighlightColors): AnnotatedString = buildAnnotatedString {
    val tokens = command.split(' ')
    tokens.forEachIndexed { index, token ->
        if (index > 0) append(' ')
        val color = when {
            index == 0 -> colors.command
            token == "|" || token == ">" || token == "&&" || token == ";" -> colors.operator
            token.startsWith("-") -> colors.option
            token.startsWith("/") -> colors.path
            else -> colors.plain
        }
        withStyle(SpanStyle(color = color)) { append(token) }
    }
}

/** 命令原文块（Miuix）：圆角底、等宽字体 + 语法高亮，长按可以选中复制。 */
@Composable
private fun CommandBlockMiuix(command: String) {
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val palette = if (isDark) CommandHighlightColorsDark else CommandHighlightColorsLight
    val background = if (isDark) CodeBlockBackgroundDark else CodeBlockBackgroundLight
    SelectionContainer {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .squircleClip(12.dp)
                .background(background)
                .then(
                    if (isDark) {
                        Modifier
                    } else {
                        Modifier.squircleBorder(1.dp, CodeBlockBorderLight, 12.dp)
                    },
                )
                .padding(12.dp),
        ) {
            MiuixText(
                text = highlightCommand(command, palette),
                color = palette.plain,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                lineHeight = 18.sp,
            )
        }
    }
}

/** 执行日志卡（Miuix）：默认只露最后几行，展开后整段可复制。 */
@Composable
private fun WizardLogCardMiuix(log: List<String>, expanded: Boolean, onToggle: () -> Unit) {
    val colorScheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "wizardLogArrowMiuix",
    )
    val visible = remember(log, expanded) {
        if (expanded) log else log.takeLast(LOG_COLLAPSED_LINES)
    }
    val logText = remember(visible) { visible.joinToString("\n") }
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(220)),
        insideMargin = PaddingValues(16.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MiuixText(
                text = stringResource(R.string.column_wizard_log_title),
                modifier = Modifier.weight(1f),
                color = colorScheme.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (log.size > LOG_COLLAPSED_LINES) {
                // 展开入口也统一成右上角箭头，和步骤卡保持同一种交互。
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onToggle()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    TriangleArrow(expanded = expanded, tint = colorScheme.primary)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        SelectionContainer {
            MiuixText(
                text = logText,
                color = colorScheme.onSurfaceVariantSummary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                lineHeight = 18.dp.value.sp,
            )
        }
    }
}

/** 完成后的自检结果 + 回滚（Miuix）。 */
@Composable
private fun WizardChecksCardMiuix(
    checks: List<ColumnCheckResult>,
    onRollback: () -> Unit,
    busy: Boolean,
) {
    val colorScheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var confirmRollback by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 自检结果才有卡片；回滚按钮本身不再套卡片（按钮自己就是一块面，外面再包一层
        // 会多出一圈 16dp 的卡边，看着像「卡片里的卡片」）。
        if (checks.isNotEmpty()) {
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(16.dp),
            ) {
                MiuixText(
                    text = stringResource(R.string.column_wizard_checks_title),
                    color = colorScheme.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    checks.forEach { check -> CheckRowMiuix(check = check) }
                }
            }
        }
        MiuixButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                confirmRollback = true
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            // 危险动作统一配色：中性底 + error 红字（见 DangerButtonMiuix）。
            colors = dangerButtonColorsMiuix(),
        ) {
            MiuixText(
                text = stringResource(R.string.column_wizard_rollback),
                // 和底部「一键执行」同字号同字重：两颗都是整行按钮，一大一小显得回滚是次要的。
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
    run {
        // 回滚是不可撤销的破坏性动作：确认键标红，且走和其余弹窗同一套玻璃表面。
        WizardConfirmDialog(
            show = confirmRollback,
            title = stringResource(R.string.column_wizard_rollback_confirm_title),
            message = stringResource(R.string.column_wizard_rollback_confirm_body),
            confirmText = stringResource(R.string.column_wizard_rollback_confirm_confirm),
            dismissText = stringResource(R.string.column_wizard_cancel),
            onConfirm = {
                confirmRollback = false
                onRollback()
            },
            onDismiss = { confirmRollback = false },
            destructive = true,
        )
    }
}

/** 一条自检结果（Miuix）。 */
@Composable
private fun CheckRowMiuix(check: ColumnCheckResult) {
    val colorScheme = MiuixTheme.colorScheme
    val tint = if (check.passed) successGreenMiuix() else colorScheme.error
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MiuixIcon(
            imageVector = if (check.passed) Icons.Rounded.CheckCircle else Icons.Rounded.Close,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = tint,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            MiuixText(
                text = stringResource(
                    if (check.passed) {
                        R.string.column_wizard_check_pass
                    } else {
                        R.string.column_wizard_check_fail
                    },
                ),
                color = tint,
                fontSize = 13.sp,
            )
            if (check.detail.isNotEmpty()) {
                MiuixText(
                    text = check.detail,
                    color = colorScheme.onSurfaceVariantSummary,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

/**
 * 底部固定操作条（Miuix）。
 *
 * 未开始：一个「开始第一步」，省得用户去列表里找第一个按钮；进行中：进度条 + 「3/8」，让人知道还剩
 * 几步；跑完之后整条隐藏，把屏幕让给自检结果与回滚。
 */
/**
 * 底部固定操作条（Miuix）。
 *
 * 未开始时两个动作并排一行：「一键执行」占满剩余宽度，右边是「开始第一步」文字入口；
 * 进行中显示进度和「一键执行剩余步骤」；跑完之后整条隐藏，把屏幕让给自检结果与回滚。
 *
 * 以前两个按钮上下堆叠、各自 48dp 再加内边距，底栏吃掉近 200px，正好压住最后一张步骤卡。
 */
@Composable
private fun WizardBottomBarMiuix(
    total: Int,
    finished: Int,
    started: Boolean,
    running: Boolean,
    onRunAll: () -> Unit,
    onCancelRunAll: () -> Unit,
    backdrop: Backdrop? = null,
) {
    if (total == 0) return
    val colorScheme = MiuixTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    GlassBarSurface(backdrop = backdrop) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .stableNavigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!started) {
                // 与 Material 版一致：只留「一键执行」一个入口。
                MiuixButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onRunAll()
                    },
                    enabled = !running,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    cornerRadius = 23.dp,
                    colors = MiuixButtonDefaults.buttonColorsPrimary(),
                ) {
                    MiuixText(
                        text = stringResource(R.string.column_wizard_run_all),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MiuixLinearProgressIndicator(
                        progress = if (total == 0) 0f else finished.toFloat() / total,
                        modifier = Modifier.weight(1f),
                    )
                    MiuixText(
                        text = stringResource(R.string.column_wizard_progress, finished, total),
                        color = colorScheme.onSurface,
                        fontSize = 13.sp,
                    )
                }
                // 重启回来接着做时最有用：已经处理过的步骤会被跳过，只跑重启后才允许的那几步。
                MiuixButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onRunAll()
                    },
                    enabled = !running,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    cornerRadius = 23.dp,
                    // 和「一键执行」同一套主色：这里的「执行剩余步骤」也是主操作，不能用默认灰底。
                    // 高度/圆角也和上面那颗对齐，两种状态切换时按钮尺寸不跳。
                    colors = MiuixButtonDefaults.buttonColorsPrimary(),
                ) {
                    MiuixText(
                        text = stringResource(R.string.column_wizard_run_all_rest),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            // 跑动中才给「停止执行」：已经发出的 root 命令无法撤回，但后续步骤可以不再排队。
            if (running) {
                MiuixTextButton(
                    text = stringResource(R.string.column_wizard_cancel_run),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onCancelRunAll()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    minWidth = 0.dp,
                    minHeight = 36.dp,
                    insideMargin = PaddingValues(horizontal = 0.dp, vertical = 8.dp),
                    colors = MiuixButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

/** 按底色明暗取成功色（Miuix）：统一使用项目定义的绿色成功色。 */
@Composable
private fun successGreenMiuix(): Color = miuixSuccessColor()

/** 步骤状态文字的颜色（Miuix）。Miuix 没有 tertiary，NEEDS_USER 用 primary 顶上。 */
@Composable
private fun wizardStatusColorMiuix(status: ColumnStepStatus): Color = when (status) {
    ColumnStepStatus.SUCCESS -> successGreenMiuix()
    ColumnStepStatus.FAILED -> MiuixTheme.colorScheme.error
    ColumnStepStatus.NEEDS_USER -> MiuixTheme.colorScheme.primary
    else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
}

@Composable
private fun ColumnWizardScreenMaterial(
    topic: RepoColumnTopic,
    state: ColumnWizardUiState,
    onRollback: () -> Unit,
    onBack: () -> Unit,
    onProvideKeybox: (String) -> String?,
    onUpgradeStep: (RepoColumnStep) -> Unit,
    onRunAll: () -> Unit,
    onCancelRunAll: () -> Unit,
    onToggleOptIn: (RepoColumnStep) -> Unit,
    onMarkDone: (RepoColumnStep) -> Unit,
    onOpenAi: () -> Unit,
    highlightStepId: String = "",
    onUpdateKeybox: () -> Unit = {},
    onLongPressTitle: () -> Unit = {},
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    // 以 topic.steps 的顺序为准，state 只提供状态：ViewModel 还没把状态铺开时（刚进页面、状态被重建），
    // 列表照样完整，「开始第一步」也能点；否则会出现「专题有 8 步、界面一片空白」的假死。
    // hidden 步骤是备选方案（例如 TEESimulator 装不上时才用的 OhMyKeymint），不占界面位置。
    val orderedStates = topic.steps.filter { !it.hidden }.map { step ->
        state.stepStates.firstOrNull { it.step.id == step.id } ?: ColumnStepUiState(step = step)
    }
    // start() 挂在 LaunchedEffect 上，首帧拿到的还是上一个专题的 state；先只画体检骨架，
    // 等状态就位再铺列表，否则体检卡异步插到最前面会把第一项顶掉（见 Miuix 侧同一处注释）。
    val stateReady = state.topicId == topic.id
    // 未勾选的可选步骤不进进度分母：用户明确不装时，底栏不该再显示一格永远完不成的进度。
    val progressStates = orderedStates.filter { it.status == ColumnStepStatus.SUCCESS || it.status == ColumnStepStatus.SKIPPED || !it.step.optIn || it.step.id in state.optedIn }
    val total = progressStates.size
    val finished = progressStates.count {
        it.status == ColumnStepStatus.SUCCESS || it.status == ColumnStepStatus.SKIPPED
    }
    val started = progressStates.any { it.status != ColumnStepStatus.PENDING }

    // 卡片里不再有单步执行入口：执行统一走底部「一键执行」，高危步骤的确认也由
    // runAll 里的 confirmStepBeforeRunning 负责，这一屏不需要再维护单步确认状态。
    var logExpanded by rememberSaveable { mutableStateOf(false) }

    // 专题里带 ${keybox} 占位（或声明了直链）时，没有可用的密钥材料就走不到最后一步。
    // 商店只把用户选中的文件原样交给执行器写进设备，不保存、不转存、不上传。
    val needsKeybox = remember(topic) { topic.needsKeybox() }
    // 「需要密钥材料」卡片只在预取已经有结论、确实没拿到时才出现（同 Miuix 侧）。
    val showKeyboxCard = needsKeybox && !state.keyboxReady && state.keyboxPrefetchDone
    // 列表状态按专题隔离，且不恢复上次的滚动位置：重新进入专题时从第一项「设备初检」开始。
    val leadingItemCount =
        (if (topic.id != "self-check" && (state.healthScanning || state.health != null)) 1 else 0) +
            (if (showKeyboxCard) 1 else 0) +
            (if (state.error.isNotEmpty()) 1 else 0)
    // 同 Miuix 侧：目标步骤在进屏那一刻就落位，别先画顶部再滑过去（大标题会滞后收起）。
    val entryStepIndex = if (stateReady && highlightStepId.isNotEmpty()) {
        orderedStates.indexOfFirst { it.step.id == highlightStepId }
    } else {
        -1
    }
    val listState = remember(topic.id, stateReady) {
        LazyListState(
            firstVisibleItemIndex = if (entryStepIndex >= 0) leadingItemCount + entryStepIndex else 0,
        )
    }
    LaunchedEffect(topic.id, highlightStepId, stateReady) {
        // 状态没就位时列表里只有一张骨架，这时候滚到步骤下标会落到不存在的项上。
        if (!stateReady) return@LaunchedEffect
        if (highlightStepId.isEmpty()) {
            // 没有指定高亮就老老实实从第一项「设备初检」开始，别带着上一屏的滚动位置进来。
            listState.scrollToItem(0, 0)
            scrollBehavior.state.heightOffset = 0f
            scrollBehavior.state.contentOffset = 0f
            return@LaunchedEffect
        }
        val stepIndex = orderedStates.indexOfFirst { it.step.id == highlightStepId }
        if (stepIndex >= 0) {
            val target = leadingItemCount + stepIndex
            if (listState.firstVisibleItemIndex != target) listState.scrollToItem(target)
            // 程序化滚动不上报嵌套滚动增量，大标题会一直挂着压住目标卡：干脆写成收起态。
            // 同样要等顶栏量出上限，否则写进去的值立刻被布局覆盖回展开。
            if (awaitTopBarLimit { scrollBehavior.state.heightOffsetLimit }) {
                scrollBehavior.syncAfterListScroll(listState)
            }
        }
    }
    var keyboxError by remember { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboxPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bytesResult = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)
                        ?.use { input -> input.readKeyboxLimited() }
                        ?: throw java.io.IOException("openInputStream returned null")
                }
            }
            val bytes = bytesResult.getOrNull()
            when {
                bytes == null && bytesResult.isFailure ->
                    keyboxError = context.getString(R.string.column_wizard_keybox_read_failed_empty_or_permission)
                bytes == null ->
                    keyboxError = context.getString(R.string.column_wizard_keybox_too_large)
                bytes.isEmpty() ->
                    keyboxError = context.getString(R.string.column_wizard_keybox_read_failed_empty_or_permission)
                else -> {
                    val text = bytes.toString(Charsets.UTF_8)
                    keyboxError = if (text.isBlank()) {
                        context.getString(R.string.column_wizard_keybox_read_failed_empty_or_permission)
                    } else {
                        onProvideKeybox(text) ?: ""
                    }
                }
            }
        }
    }

    // 单步执行入口已收起（执行统一走底部「一键执行」），这里不再留单步确认弹窗：
    // 高危步骤的确认由 runAll 里的 confirmStepBeforeRunning 负责。

    ExpressiveScaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = {
                    Text(
                        text = topic.title,
                        modifier = Modifier.pointerInput(Unit) {
                            detectTapGestures(onLongPress = { onLongPressTitle() })
                        },
                    )
                },
                navigationIcon = { TopBarBackButton(onClick = onBack) },
                actions = {},
                colors = expressiveTopAppBarColors(),
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            // 同 Miuix 侧：状态没就位就别让「一键执行」拿到空进度。
            if (!state.done && stateReady) {
                WizardBottomBar(
                    total = total,
                    finished = finished,
                    started = started,
                    running = state.running,
                    onRunAll = onRunAll,
                    onCancelRunAll = onCancelRunAll,
                )
            }
        },
        contentWindowInsets = WindowInsets.stableSystemBars.only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                // 顶栏的收起动画要靠 nestedScroll 连接列表的滚动：漏了它顶栏就钉死不动。
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                // 没有底部操作条时（完成态 / 空列表）没人替列表让出导航栏，这里自己让。
                .then(
                    if (state.done || total == 0) {
                        Modifier.stableNavigationBarsPadding()
                    } else {
                        Modifier
                    },
                ),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!stateReady) {
                // 同 Miuix 侧：状态没就位前只挂体检骨架，避免步骤先出现再被顶下去。
                item(key = "wizard-pending") {
                    ColumnHealthCard(report = null, scanning = true)
                }
                return@LazyColumn
            }
            // 环境自检专题本身就是用检测软件做全面体检，再放一张自检卡就重复了。
            if (topic.id != "self-check" && (state.healthScanning || state.health != null)) {
                // 体检期间也占住卡片位置：骨架高度接近完成态，结果出来时下方内容不会突然跳一下。
                item(key = "wizard-health") {
                    ColumnHealthCard(
                        report = if (state.healthScanning) null else state.health,
                        scanning = state.healthScanning,
                        keyboxAgeDays = state.keyboxAgeDays,
                        keyboxUpdating = state.keyboxUpdating,
                        onUpdateKeybox = onUpdateKeybox,
                    )
                }
            }
            if (showKeyboxCard) {
                item(key = "wizard-keybox") {
                    WizardKeyboxCard(
                        error = keyboxError,
                        onPick = {
                            keyboxError = ""
                            keyboxPicker.launch(
                                arrayOf(
                                    "text/xml",
                                    "application/xml",
                                    "text/plain",
                                    "application/octet-stream",
                                ),
                            )
                        },
                    )
                }
            }
            if (state.error.isNotEmpty()) {
                item(key = "wizard-error") { WizardErrorBanner(state.error) }
            }
            if (orderedStates.isEmpty()) {
                item(key = "wizard-empty") {
                    Text(
                        text = stringResource(R.string.column_wizard_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            itemsIndexed(orderedStates, key = { _, it -> it.step.id }) { index, uiState ->
                WizardStepCard(
                    index = index + 1,
                    uiState = uiState,
                    busy = state.running,
                    installed = externalAppPackage(uiState.step).isEmpty() && uiState.step.source.packageName.trim() in state.installedApps,
                    optedIn = uiState.step.id in state.optedIn,
                    onToggleOptIn = { onToggleOptIn(uiState.step) },
                    onUpgrade = { onUpgradeStep(uiState.step) },
                    onMarkDone = { onMarkDone(uiState.step) },
                    onOpenAi = onOpenAi,
                    highlighted = highlightStepId.isNotEmpty() && uiState.step.id == highlightStepId,
                )
            }
            if (state.log.isNotEmpty()) {
                item(key = "wizard-log") {
                    WizardLogCard(
                        log = state.log,
                        expanded = logExpanded,
                        onToggle = { logExpanded = !logExpanded },
                    )
                }
            }
            if (state.done || state.stepStates.any { it.status != ColumnStepStatus.PENDING }) {
                item(key = "wizard-checks") {
                    WizardChecksCard(
                        checks = state.checks,
                        onRollback = onRollback,
                        busy = state.running,
                    )
                }
            }
        }
    }
}

/**
 * 向导里的卡片外壳（Material 3 Expressive）。
 *
 * Miuix 皮肤不用这个函数：那边有自己的 WizardStepCardMiuix 等实现，圆角、底色与点击反馈各自
 * 符合自己的设计语言，不必在一个外壳里分流两套设计语言。
 */
@Composable
private fun WizardCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
    content: @Composable () -> Unit,
) {
    TonalCard(modifier = modifier, containerColor = containerColor, onClick = onClick) {
        Column { content() }
    }
}

/**
 * 密钥材料提示卡。
 *
 * 三绿（Play Integrity）绕不开一份 Google 认证密钥，而这份材料既不能由商店托管、也不该让用户去
 * 来路不明的地方下载。所以这里只做一件事：让用户选自己信任的那份 keybox.xml，说明它会被写到哪里。
 */
@Composable
private fun WizardKeyboxCard(error: String, onPick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    WizardCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.column_wizard_keybox_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.column_wizard_keybox_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (error.isNotEmpty()) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            OutlinedButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onPick()
                },
            ) {
                Text(text = stringResource(R.string.column_wizard_keybox_pick))
            }
        }
    }
}

/** 全局错误条：例如密钥拉取失败导致整个专题都跑不下去，这时候说清楚原因比让每一步各自报错有用。 */
@Composable
private fun WizardErrorBanner(message: String) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                // 错误横幅：errorContainer 底配 onErrorContainer（这套配色里是白字）。
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun WizardStepCard(
    index: Int,
    uiState: ColumnStepUiState,
    busy: Boolean,
    installed: Boolean,
    optedIn: Boolean,
    onToggleOptIn: () -> Unit,
    onUpgrade: () -> Unit,
    onMarkDone: () -> Unit,
    onOpenAi: () -> Unit,
    highlighted: Boolean = false,
) {
    val haptic = LocalHapticFeedback.current
    val step = uiState.step
    val skipped = uiState.status == ColumnStepStatus.SKIPPED
    // note 常是整段说明，全展开会把卡片撑得很高：默认只看 3 行，超出时才给「展开 / 收起」。
    var noteExpanded by rememberSaveable(step.id) { mutableStateOf(false) }
    // onTextLayout 只在排版后才知道正文是否被截断；先假定不溢出，排版完再决定要不要露出箭头。
    var noteOverflows by remember(step.id) { mutableStateOf(false) }
    val noteArrowRotation by animateFloatAsState(
        targetValue = if (noteExpanded) 180f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "wizardNoteArrow",
    )
    val context = LocalContext.current
    // 外部 App 检测步骤不代用户执行：卡片只留「打开应用」和「进入 AI 助手」两个入口。
    val externalPackage = externalAppPackage(step)
    // 外部 App 检测步骤永远不算“已安装”：它要用户自己去 App 里跑，装了也不代表完成。
    val effectivelyInstalled = installed && externalPackage.isEmpty()

    WizardCard(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (highlighted) {
                    Modifier.squircleBorder(2.dp, MaterialTheme.colorScheme.primary, 16.dp)
                } else {
                    Modifier
                },
            ),
        // 卡片只展示状态，执行统一走底部「一键执行」；点标题不触发任何动作。
        // 说明被折叠时，整张卡（含内边距）都是「展开 / 收起」的触发区，
        // 不用精确点到右上角那个 20dp 的箭头。
        onClick = if (step.note.isNotEmpty() && (noteOverflows || noteExpanded)) {
            {
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                noteExpanded = !noteExpanded
            }
        } else {
            null
        },
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // 可选步骤的勾选框放到卡片左上角：不占标题行宽度，序号才能和普通步骤对齐。
            // 已经装好的步骤不再给这个勾选框：它会直接跳过，「纳入一键执行」勾不勾都没意义。
            if (step.optIn && uiState.status == ColumnStepStatus.PENDING && !effectivelyInstalled) {
                Row(
                    modifier = Modifier.padding(bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    CompactCheckbox(
                        checked = optedIn,
                        enabled = !busy,
                        accent = MaterialTheme.colorScheme.primary,
                        outline = MaterialTheme.colorScheme.outline,
                        checkColor = MaterialTheme.colorScheme.onPrimary,
                        onToggle = onToggleOptIn,
                    )
                    Text(
                        text = stringResource(R.string.column_wizard_opt_in),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            // 标题行：左边一个序号/状态徽章，右边只有展开箭头。卡片本体不可点，
            // 执行一律走底部「一键执行」，误触卡片不会开跑。
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StepBadge(index = index, status = uiState.status, installed = effectivelyInstalled)
                Text(
                    text = step.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    textDecoration = if (skipped) TextDecoration.LineThrough else null,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (step.note.isNotEmpty() && noteOverflows) {
                    // 展开/收起指示器放在标题行最右侧：不再和正文抢宽度，箭头随状态旋转。
                    // 它只是个指示器（整张卡都能点），所以自己不再挂 clickable，
                    // 免得同一个手势被箭头和卡片各处理一次。
                    Box(
                        modifier = Modifier
                            .align(Alignment.Top)
                            .size(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        TriangleArrow(
                            expanded = noteExpanded,
                            // 和初检卡的折叠箭头同一档颜色，不再单独用主色抢视线。
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            size = 20.dp,
                        )
                    }
                }
            }
            // 元信息压成一行：动作类型 · 状态 · 可选。原来分成两行、又和标题挤在一列，看着像错位。
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stepKindLabel(step.kind),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                )
                Text(
                    text = "·",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                )
                Text(
                    text = if (effectivelyInstalled && uiState.status == ColumnStepStatus.PENDING) {
                        stringResource(R.string.column_wizard_installed)
                    } else {
                        stringResource(statusLabel(uiState.status))
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (effectivelyInstalled && uiState.status == ColumnStepStatus.PENDING) {
                        successGreen()
                    } else {
                        statusColor(uiState.status)
                    },
                )
                if (effectivelyInstalled && uiState.status == ColumnStepStatus.PENDING) {
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    )
                    Text(
                        text = stringResource(R.string.column_wizard_will_skip),
                        style = MaterialTheme.typography.labelSmall,
                        color = successGreen(),
                    )
                }
                if (step.optional) {
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    )
                    Text(
                        text = stringResource(R.string.module_column_step_optional),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (step.note.isNotEmpty()) {
                Text(
                    text = step.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (noteExpanded) Int.MAX_VALUE else NOTE_COLLAPSED_LINES,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { layout ->
                        if (!noteExpanded) noteOverflows = layout.hasVisualOverflow
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(animationSpec = tween(220)),
                )
            }
            // 外部 App 检测步骤：只给入口，不代用户执行；两个入口并排，省一行高度。
            if (externalPackage.isNotEmpty() || step.link.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (externalPackage.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.small)
                                .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                        openInstalledApp(context, externalPackage) { onMarkDone() }
                                    }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.column_wizard_open_chunqiu),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                    // 官方只肯走群/网盘发的检测器（春秋），商店给不了直链，但能把官方入口摆出来；
                    // 链接来自索引仓，只放行 http/https，点了也只是打开浏览器，不执行任何东西。
                    if (step.link.isNotEmpty()) {
                        // 索引里的 link 有两种：外部网页（春秋官网之类）和站内入口。后者写成 sukisu://ai，
                        // 点了直接进 AI 助手发截图，省得先跳浏览器再让用户自己找回来。
                        val isAiEntry = step.link == COLUMN_LINK_AI
                        Row(
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.small)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    if (isAiEntry) {
                                        onOpenAi()
                                    } else {
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(step.link)))
                                        }
                                    }
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = if (isAiEntry) {
                                    stringResource(R.string.column_wizard_open_ai)
                                } else {
                                    step.linkLabel.ifBlank { stringResource(R.string.column_wizard_open_link) }
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Icon(
                                imageVector = if (isAiEntry) {
                                    Icons.Rounded.AutoAwesome
                                } else {
                                    Icons.AutoMirrored.Rounded.OpenInNew
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            }
            // 已装但上游有新版：跳过不等于「已经是最新」。只有用户点这里才会带 force
            // 覆盖安装——向导不会替他把旧模块换掉。
            uiState.upgrade?.let { upgrade ->
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onUpgrade()
                    },
                    enabled = !busy,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.column_wizard_upgrade,
                            upgrade.latestVersion,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            if (uiState.message.isNotEmpty() && externalPackage.isEmpty()) {
                Text(
                    text = uiState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColor(uiState.status),
                )
            }
            // 单步执行入口已收起：卡片只展示状态，执行统一走底部「一键执行」（与 Miuix 版同一套结构）。
            // 只保留「我已处理」：手动步骤（askUser/verify）需要用户确认后才能继续。
            if (!busy && externalPackage.isEmpty() && (
                    uiState.status == ColumnStepStatus.NEEDS_USER ||
                        uiState.status == ColumnStepStatus.FAILED
                    )
            ) {
                val doneShape = RoundedCornerShape(50)
                Row(
                    modifier = Modifier
                        .clip(doneShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f))
                        .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f), doneShape)
                        .clickable(enabled = !busy) {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onMarkDone()
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(R.string.column_wizard_done_step),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (step.kind == STEP_KIND_RUN_COMMAND && step.command.isNotEmpty()) {
                CommandBlock(command = step.command)
            }
        }
    }
}

/** 外部 App 检测步骤：只给「打开应用」，不代用户执行；旧索引的 verify 写法由模型层兼容。 */
private fun externalAppPackage(step: RepoColumnStep): String = step.externalAppPackage()


/**
 * 从桌面启动索引里声明的 App，并在用户真正离开本应用一段时间后把步骤标为完成。
 *
 * 外部检测步骤没有「我已处理」按钮，但 startActivity 成功并不等于外部 App 真的被打开：
 * MIUI 的「ConfirmStartActivity」确认框可能在拉起前弹出，用户点取消时本应用根本没有进入后台。
 * 这里观察 Activity 生命周期，只有先 ON_STOP、再在至少 1.5 秒后回到 ON_START，才认为用户
 * 确实去外部 App 里跑过检测。没装、启动失败、取消确认都只提示，不改状态。
 */
private fun openInstalledApp(
    context: android.content.Context,
    packageName: String,
    onReturned: (() -> Unit)? = null,
) {
    val owner = context.findActivity() as? LifecycleOwner
    var stoppedAt = 0L
    var marked = false
    val observer = if (owner == null) {
        null
    } else {
        object : LifecycleEventObserver {
            override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
                when (event) {
                    Lifecycle.Event.ON_STOP -> stoppedAt = SystemClock.elapsedRealtime()
                    Lifecycle.Event.ON_START -> {
                        if (!marked && stoppedAt > 0L &&
                            SystemClock.elapsedRealtime() - stoppedAt >= 1500L
                        ) {
                            marked = true
                            source.lifecycle.removeObserver(this)
                            onReturned?.invoke()
                        }
                    }
                    Lifecycle.Event.ON_DESTROY -> source.lifecycle.removeObserver(this)
                    else -> Unit
                }
            }
        }
    }
    if (owner != null && observer != null) {
        owner.lifecycle.addObserver(observer)
    }
    val launched = openInstalledAppNow(context, packageName)
    if (!launched && owner != null && observer != null) {
        owner.lifecycle.removeObserver(observer)
    }
}

private fun openInstalledAppNow(
    context: android.content.Context,
    packageName: String,
): Boolean {
    val intent = context.packageManager.getLaunchIntentForPackage(packageName)
    if (intent == null) {
        Toast.makeText(context, R.string.column_wizard_open_chunqiu_missing, Toast.LENGTH_SHORT).show()
        return false
    }
    return runCatching { context.startActivity(intent) }
        .onFailure {
            Toast.makeText(context, R.string.column_wizard_open_chunqiu_failed, Toast.LENGTH_SHORT).show()
        }
        .isSuccess
}

/** 紧凑勾选框：18dp 方块，放在可选步骤卡片的左上角。 */
@Composable
private fun CompactCheckbox(
    checked: Boolean,
    enabled: Boolean,
    accent: Color,
    outline: Color,
    checkColor: Color,
    onToggle: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .size(18.dp)
            .squircleClip(5.dp)
            .background(if (checked) accent else Color.Transparent)
            .border(1.5.dp, if (checked) accent else outline, RoundedCornerShape(5.dp))
            .clickable(enabled = enabled) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onToggle()
            },
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = checkColor,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

/** 状态图标：空心圆 → 转圈 → 对勾；失败是叉，跳过是划线，需要用户处理是「人」。 */
/**
 * 步骤徽章：待执行时显示序号，其余状态显示对应图标。
 *
 * 以前一律画空心圆，和可选步骤的 Checkbox 并排就成了「两个圆圈」，看不出哪个是序号。
 */
@Composable
private fun StepBadge(index: Int, status: ColumnStepStatus, installed: Boolean = false) {
    Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        when (status) {
            // 已经装好的步骤不用再点执行，直接把序号换成对勾。
            ColumnStepStatus.PENDING -> if (installed) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = successGreen(),
                    modifier = Modifier.size(32.dp),
                )
            } else Box(
                modifier = Modifier
                    // 与 Miuix 版一致：序号圆取 28dp，和 32dp 的 CheckCircle 图标里那颗圆同宽。
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = index.toString(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            ColumnStepStatus.RUNNING -> CircularProgressIndicator(
                modifier = Modifier.size(32.dp),
                strokeWidth = 3.dp,
            )

            ColumnStepStatus.SUCCESS -> Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = successGreen(),
                modifier = Modifier.size(32.dp),
            )

            ColumnStepStatus.FAILED -> Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(32.dp),
            )

            ColumnStepStatus.SKIPPED -> Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = index.toString(),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            // 没有手型图标可用（图标集是裁剪过的），用人形表达「这一步轮到你自己动手」。
            ColumnStepStatus.NEEDS_USER -> Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

/** 命令原文：圆角底、等宽字体 + 语法高亮，长按可以选中复制。 */
@Composable
private fun CommandBlock(command: String) {
    val isDark = MaterialTheme.colorScheme.surfaceBright.luminance() < 0.5f
    val palette = if (isDark) CommandHighlightColorsDark else CommandHighlightColorsLight
    val background = if (isDark) CodeBlockBackgroundDark else CodeBlockBackgroundLight
    SelectionContainer {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .squircleClip(12.dp)
                .background(background)
                .then(
                    if (isDark) {
                        Modifier
                    } else {
                        Modifier.squircleBorder(1.dp, CodeBlockBorderLight, 12.dp)
                    },
                )
                .padding(12.dp),
        ) {
            Text(
                text = highlightCommand(command, palette),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = palette.plain,
            )
        }
    }
}

@Composable
private fun WizardLogCard(
    log: List<String>,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "wizardLogArrow",
    )
    // 折叠时只露最后几行：日志是「刚才发生了什么」，最新的永远在最下面。
    // 用 remember 缓存裁剪结果：日志每追加一行都会重组整张卡片，没必要每次都重算。
    val visible = remember(log, expanded) {
        if (expanded) log else log.takeLast(LOG_COLLAPSED_LINES)
    }
    // 拼接也只随日志内容变化重算，避免每帧都 join 整份日志。
    val logText = remember(visible) { visible.joinToString("\n") }
    WizardCard(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(220)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.column_wizard_log_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                // 只有真的折掉了东西才给「展开」：五行以内展开也没有新内容。
                if (log.size > LOG_COLLAPSED_LINES) {
                    // 展开入口也统一成右上角箭头，和步骤卡保持同一种交互。
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onToggle()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        TriangleArrow(expanded = expanded, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            SelectionContainer {
                Text(
                    text = logText,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun WizardChecksCard(
    checks: List<ColumnCheckResult>,
    onRollback: () -> Unit,
    busy: Boolean,
) {
    val haptic = LocalHapticFeedback.current
    // 回滚会卸载模块、覆盖文件，误触代价高：先弹一次确认，确认后才真正执行。
    var confirmRollback by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 自检结果单独成卡；回滚按钮直接落在页面上，不再被卡片包一层
        // （与 Miuix 版同一套结构，材料里也不出现「卡片里的卡片」）。
        if (checks.isNotEmpty()) {
            WizardCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = stringResource(R.string.column_wizard_checks_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    checks.forEach { check -> CheckRow(check = check) }
                }
            }
        }
        // 回滚放在自检结果下面：先让用户看到「哪几项没过」，再决定要不要整体撤销。
        // 危险动作统一形态：透明底 + 红字 + 半透明红细边（见 DangerOutlinedButton）。
        DangerOutlinedButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                confirmRollback = true
            },
            modifier = Modifier.fillMaxWidth(),
            // 有步骤在跑时禁用：一边执行一边回滚会把账本和正在写的文件搅在一起。
            enabled = !busy,
        ) {
            Text(
                text = stringResource(R.string.column_wizard_rollback),
                // 和底部「一键执行」同字号同字重。
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
            )
        }
    }
    if (confirmRollback) {
        ExpressiveConfirmDialog(
            title = stringResource(R.string.column_wizard_rollback_confirm_title),
            message = stringResource(R.string.column_wizard_rollback_confirm_body),
            confirmText = stringResource(R.string.column_wizard_rollback_confirm_confirm),
            dismissText = stringResource(R.string.column_wizard_cancel),
            onConfirm = {
                confirmRollback = false
                onRollback()
            },
            onDismiss = { confirmRollback = false },
        )
    }
}

@Composable
private fun CheckRow(check: ColumnCheckResult) {
    val tint = if (check.passed) successGreen() else MaterialTheme.colorScheme.error
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            imageVector = if (check.passed) Icons.Rounded.CheckCircle else Icons.Rounded.Close,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(
                    if (check.passed) {
                        R.string.column_wizard_check_pass
                    } else {
                        R.string.column_wizard_check_fail
                    },
                ),
                style = MaterialTheme.typography.labelLarge,
                color = tint,
            )
            if (check.detail.isNotEmpty()) {
                Text(
                    text = check.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * 底部固定操作条。
 *
 * 未开始：一个「开始第一步」，省得用户去列表里找第一个按钮；进行中：进度条 + 「3/8」，让人知道还剩
 * 几步；跑完之后整条隐藏，把屏幕让给自检结果与回滚。
 */
/**
 * 底部固定操作条。
 *
 * 未开始时两个动作并排一行：「一键执行」占满剩余宽度，右边是「开始第一步」文字入口；
 * 进行中显示进度和「一键执行剩余步骤」；跑完之后整条隐藏，把屏幕让给自检结果与回滚。
 *
 * 以前两个按钮上下堆叠、各自 48dp 再加内边距，底栏吃掉近 200px，正好压住最后一张步骤卡。
 */
@Composable
private fun WizardBottomBar(
    total: Int,
    finished: Int,
    started: Boolean,
    running: Boolean,
    onRunAll: () -> Unit,
    onCancelRunAll: () -> Unit,
) {
    if (total == 0) return
    val haptic = LocalHapticFeedback.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .stableNavigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!started) {
                // 只留一个入口：新手点它就是从头跑，老手点它就是接着跑，没必要拆成两个按钮
                // 让人选「一键执行」还是「开始第一步」——那两步做的是同一件事。
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onRunAll()
                    },
                    enabled = !running,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = RoundedCornerShape(23.dp),
                ) {
                    Text(
                        text = stringResource(R.string.column_wizard_run_all),
                        style = MaterialTheme.typography.labelLarge,
                        fontSize = 16.sp,
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LinearProgressIndicator(
                        progress = { if (total == 0) 0f else finished.toFloat() / total },
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.column_wizard_progress, finished, total),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                // 重启回来接着做时最有用：已经处理过的步骤会被跳过，只跑重启后才允许的那几步。
                // 和未开始时的「一键执行」是同一件事，所以也用 primary 实心按钮：一颗灰描边一颗实心
                // 会让人以为「剩余步骤」是次要操作，其实它就是主操作（高度也和上面那颗对齐 46dp）。
                Button(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onRunAll()
                    },
                    enabled = !running,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    shape = RoundedCornerShape(23.dp),
                ) {
                    Text(
                        text = stringResource(R.string.column_wizard_run_all_rest),
                        style = MaterialTheme.typography.labelLarge,
                        fontSize = 16.sp,
                    )
                }
            }
            // 跑动中才给「停止执行」：已经发出的 root 命令无法撤回，但后续步骤可以不再排队。
            if (running) {
                TextButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onCancelRunAll()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = stringResource(R.string.column_wizard_cancel_run))
                }
            }
        }
    }
}

/** 状态文案对应的资源 id。 */
private fun statusLabel(status: ColumnStepStatus): Int = when (status) {
    ColumnStepStatus.PENDING -> R.string.column_wizard_status_pending
    ColumnStepStatus.RUNNING -> R.string.column_wizard_status_running
    ColumnStepStatus.SUCCESS -> R.string.column_wizard_status_success
    ColumnStepStatus.FAILED -> R.string.column_wizard_status_failed
    ColumnStepStatus.SKIPPED -> R.string.column_wizard_status_skipped
    ColumnStepStatus.NEEDS_USER -> R.string.column_wizard_status_needs_user
}

@Composable
private fun statusColor(status: ColumnStepStatus): Color = when (status) {
    ColumnStepStatus.SUCCESS -> successGreen()
    ColumnStepStatus.FAILED -> MaterialTheme.colorScheme.error
    ColumnStepStatus.NEEDS_USER -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** 按底色明暗取成功色：AMOLED / 深色主题下用浅一档的绿，浅色主题下用深绿。 */
@Composable
private fun successGreen(): Color = if (MaterialTheme.colorScheme.surfaceBright.luminance() < 0.5f) {
    SuccessGreenDark
} else {
    SuccessGreenLight
}

/**
 * 设备现状体检卡。
 *
 * 只回答一个问题：「这台机器之前是不是已经配过一部分隐藏环境」。九项探针都是只读的
 * 存在性检查，它看不出「配置对不对」，所以这里只作提示，绝不用来决定跳过哪一步。
 */

@Composable
private fun ColumnHealthCard(
    report: ColumnHealthReport?,
    scanning: Boolean = report == null,
    /** 现有 keybox.xml 的天数；-1 = 没检测到，不显示「多久前更新」。 */
    keyboxAgeDays: Int = -1,
    keyboxUpdating: Boolean = false,
    onUpdateKeybox: () -> Unit = {},
) {
    // 明细默认收起：进专题第一眼要的是「这台机器配过没有」这个结论，不是九行探针输出。
    // 想核对每一项再点开——结论文案与明细在同一张卡里，不跳页。
    var expanded by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    WizardCard(
        // 高度只由内容决定，别给整张卡固定最小高度：完成后最后一行下面会多出空白。
        // 骨架自己撑住同样的高度，切换时用 animateContentSize 平滑收拢。
        modifier = Modifier.fillMaxWidth().animateContentSize(),
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        // 整张卡（含 14/12dp 内边距）都是开合区：只在内容区挂 clickable 的话四周按不动。
        // 卡内的「更新密钥」按钮自己吃掉点击，不受影响。
        onClick = if (!scanning && report != null) {
            {
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                expanded = !expanded
            }
        } else {
            null
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (scanning || report == null) {
                ColumnHealthScanning()
            } else {
                RevealAnimatedVisibility(visible = !scanning, enter = fadeIn(tween(220))) {
                    // 开合由外层卡片的 onClick 负责（覆盖整卡），这里不再自己挂 clickable。
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val missing = report.checks.filter { !it.passed }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.column_health_title_short),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = stringResource(R.string.column_health_total, report.totalCount),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = " · ",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                            Text(
                                text = stringResource(R.string.column_health_passed, report.passedCount),
                                style = MaterialTheme.typography.labelLarge,
                                color = successGreen(),
                            )
                            Spacer(Modifier.width(4.dp))
                            // 和步骤卡的折叠箭头同尺寸（20dp），同一屏里两个折叠指示器不该一大一小。
                            TriangleArrow(
                                expanded = expanded,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                size = 20.dp,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        HealthLevelRow(
                            ok = report.dayLevelReady,
                            title = stringResource(R.string.column_health_day_level),
                            okText = stringResource(R.string.column_health_ready),
                            noText = stringResource(R.string.column_health_not_ready),
                        )
                        Spacer(Modifier.height(6.dp))
                        HealthLevelRow(
                            ok = report.integrityLevelReady,
                            title = stringResource(R.string.column_health_integrity_level),
                            okText = stringResource(R.string.column_health_ready),
                            noText = stringResource(R.string.column_health_not_ready),
                        )
                        RevealAnimatedVisibility(
                            visible = expanded,
                            enter = expandVertically(animationSpec = tween(220)) + fadeIn(tween(220)),
                            exit = shrinkVertically(animationSpec = tween(220)) + fadeOut(tween(160)),
                        ) {
                            Column {
                                Spacer(Modifier.height(10.dp))
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Spacer(Modifier.height(8.dp))
                                report.checks.forEachIndexed { index, check ->
                                    if (index > 0) Spacer(Modifier.height(6.dp))
                                    HealthCheckDetailRow(
                                        check = check,
                                        keyboxAgeDays = keyboxAgeDays,
                                        keyboxUpdating = keyboxUpdating,
                                        onUpdateKeybox = onUpdateKeybox,
                                    )
                                }
                            }
                        }
                        RevealAnimatedVisibility(
                            visible = !expanded,
                            enter = expandVertically(animationSpec = tween(220)) + fadeIn(tween(220)),
                            exit = shrinkVertically(animationSpec = tween(220)) + fadeOut(tween(160)),
                        ) {
                            Column {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = if (missing.isEmpty()) {
                                        stringResource(R.string.column_health_all_pass)
                                    } else {
                                        stringResource(R.string.column_health_missing_hint, missing.size)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 体检中的骨架（Material）：标题行 + 小进度圈 + 三条灰条，整体高度贴近完成态。 */
@Composable
private fun ColumnHealthScanning() {
    // 骨架自己占住完成态的高度（150dp − 卡片上下内边距 12dp×2），切换时外框不会突然跳。
    Column(modifier = Modifier.fillMaxWidth().heightIn(min = 126.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.column_health_title_short),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
            )
            Text(
                text = stringResource(R.string.column_health_scanning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
        HealthSkeletonBar(0.6f)
        Spacer(Modifier.height(8.dp))
        HealthSkeletonBar(0.45f)
        Spacer(Modifier.height(8.dp))
        HealthSkeletonBar(0.7f)
    }
}

@Composable
private fun HealthSkeletonBar(widthFraction: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(14.dp)
            .squircleBackground(MaterialTheme.colorScheme.surfaceContainerHigh, 4.dp),
    )
}

/** 明细里的一行：通过/未通过图标 + 探针原话（探针没给话就退回状态文字）。 */
@Composable
private fun HealthCheckDetailRow(
    check: ColumnHealthCheck,
    keyboxAgeDays: Int = -1,
    keyboxUpdating: Boolean = false,
    onUpdateKeybox: () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    // 三档：未通过=红叉，通过但有提醒=黄感叹号（如 keybox 很久没更新），其余=绿勾。
    val warnTint = if (isInDarkTheme()) {
        UiSemanticColors.WarningContentDark
    } else {
        UiSemanticColors.WarningContentLight
    }
    val tint = when {
        !check.passed -> MaterialTheme.colorScheme.error
        check.warning -> warnTint
        else -> successGreen()
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = when {
                !check.passed -> Icons.Rounded.Close
                check.warning -> Icons.Rounded.Warning
                else -> Icons.Rounded.CheckCircle
            },
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(14.dp),
        )
        Text(
            text = check.detail.ifEmpty {
                stringResource(
                    if (check.passed) R.string.column_wizard_check_pass else R.string.column_wizard_check_fail,
                )
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        // 只有 keybox 这一行能「就地更新」：它是一份会过期的外部材料，其余探针看的是装没装。
        if (check.id == ColumnCheckIds.KEYBOX) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (keyboxAgeDays >= 0) {
                    Text(
                        text = stringResource(R.string.column_keybox_age, keyboxAgeDays),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (keyboxUpdating) {
                    Text(
                        text = stringResource(R.string.column_keybox_updating),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(2.dp))
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    TextButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            onUpdateKeybox()
                        },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.column_keybox_update),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthLevelRow(ok: Boolean, title: String, okText: String, noText: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(
                    if (ok) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant,
                ),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = if (ok) okText else noText,
            style = MaterialTheme.typography.labelMedium,
            color = if (ok) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 一键执行前的预检确认框。
 *
 * 存量用户最容易被静默伤到：keybox、denylist 开关、target.txt 都会被覆盖（有备份但用户不知道）。
 * 这里把「会跳过 / 会覆盖 / 会新增 / 需手动」四类摆出来，让他先看见再决定。
 */
@Composable
private fun ColumnPreflightDialog(
    show: Boolean = true,
    plan: ColumnPreflight,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val miuix = LocalUiMode.current == UiMode.Miuix
    val confirmClick = {
        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
        onConfirm()
    }
    val dismissClick = {
        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
        onDismiss()
    }

    if (miuix) {
        // 玻璃档下这里必须是玻璃弹窗：预检框会用红色列出「将被覆盖」的项，
        // 实底 MD3 弹窗叠在 Miuix 玻璃页面上会显得像另一个 App。
        MiuixAnimatedOverlayDialog(
            show = show,
            title = stringResource(R.string.column_preflight_title),
            surface = miuixGlassDialogSurface(),
            motion = miuixGlassDialogMotion(),
            onDismissRequest = onDismiss,
        ) { dismiss, dismissAfter ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                PreflightPlanBody(plan = plan, miuix = true)
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MiuixTextButton(
                    stringResource(R.string.column_preflight_cancel),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        dismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
                MiuixTextButton(
                    stringResource(R.string.column_preflight_continue),
                    onClick = { dismissAfter { confirmClick() } },
                    modifier = Modifier.weight(1f),
                    colors = MiuixButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    } else if (show) {
        AiAssistantMaterialTheme {
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(text = stringResource(R.string.column_preflight_title)) },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        PreflightPlanBody(plan = plan, miuix = false)
                    }
                },
                confirmButton = {
                    TextButton(onClick = confirmClick) {
                        Text(text = stringResource(R.string.column_preflight_continue))
                    }
                },
                dismissButton = {
                    TextButton(onClick = dismissClick) {
                        Text(text = stringResource(R.string.column_preflight_cancel))
                    }
                },
            )
        }
    }
}

/** 预检框正文：两套皮肤共用同一份排版，只换组件与色板。 */
@Composable
private fun PreflightPlanBody(plan: ColumnPreflight, miuix: Boolean) {
    if (plan.overwrites.isNotEmpty()) {
        PreflightHeading(
            text = stringResource(R.string.column_preflight_overwrite, plan.overwrites.size),
            miuix = miuix,
            tone = PreflightTone.Danger,
        )
        plan.overwrites.forEach { PreflightLine("· ${it.title}：${it.reason}", miuix) }
        Spacer(Modifier.height(8.dp))
    }
    if (plan.skips.isNotEmpty()) {
        PreflightHeading(
            text = stringResource(R.string.column_preflight_skip, plan.skips.size),
            miuix = miuix,
            tone = PreflightTone.Muted,
        )
        plan.skips.forEach { PreflightLine("· ${it.title}：${it.reason}", miuix, muted = true) }
        Spacer(Modifier.height(8.dp))
    }
    if (plan.news.isNotEmpty()) {
        PreflightHeading(
            text = stringResource(R.string.column_preflight_new, plan.news.size),
            miuix = miuix,
            tone = PreflightTone.Primary,
        )
        Spacer(Modifier.height(4.dp))
    }
    if (plan.manuals.isNotEmpty()) {
        PreflightHeading(
            text = stringResource(R.string.column_preflight_manual, plan.manuals.size),
            miuix = miuix,
            tone = PreflightTone.Tertiary,
        )
        Spacer(Modifier.height(4.dp))
    }
    PreflightLine(stringResource(R.string.column_preflight_backup_note), miuix, muted = true)
}

private enum class PreflightTone { Danger, Muted, Primary, Tertiary }

@Composable
private fun PreflightHeading(text: String, miuix: Boolean, tone: PreflightTone) {
    if (miuix) {
        MiuixText(
            text = text,
            style = MiuixTheme.textStyles.title4,
            color = when (tone) {
                PreflightTone.Danger -> MiuixTheme.colorScheme.error
                PreflightTone.Muted -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                PreflightTone.Primary -> MiuixTheme.colorScheme.primary
                PreflightTone.Tertiary -> MiuixTheme.colorScheme.onSurfaceVariantSummary
            },
        )
    } else {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = when (tone) {
                PreflightTone.Danger -> MaterialTheme.colorScheme.error
                PreflightTone.Muted -> MaterialTheme.colorScheme.onSurfaceVariant
                PreflightTone.Primary -> MaterialTheme.colorScheme.primary
                PreflightTone.Tertiary -> MaterialTheme.colorScheme.tertiary
            },
        )
    }
}

@Composable
private fun PreflightLine(text: String, miuix: Boolean, muted: Boolean = false) {
    if (miuix) {
        MiuixText(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            color = if (muted) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurface,
        )
    } else {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * 展开/收起箭头。
 *
 * 用 Material 的展开/收起图标：收起是 ExpandMore，展开是 ExpandLess，不再整体旋转 180°；
 * 静止状态也能直接看出开合，列表里扫一眼就知道哪几段是开着的。
 */
@Composable
private fun TriangleArrow(
    expanded: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
) {
    Icon(
        imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(size),
    )
}
