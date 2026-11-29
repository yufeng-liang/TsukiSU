package com.sukisu.ultra.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import android.content.Context
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.core.view.WindowCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.sukisu.ultra.ai.local.LocalMcpServer
import com.sukisu.ultra.ai.local.ui.CoolapkReady
import com.sukisu.ultra.ai.local.ui.CoolapkReadyCache
import com.sukisu.ultra.ai.local.ui.CoolapkReadyState
import com.sukisu.ultra.ai.local.ui.CoolapkReadyStep
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.basic.TopAppBar as MiuixTopAppBar
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/**
 * 拉取某个服务器的工具列表并写回配置缓存。
 *
 * 失败返回 null（[AiMcpClient.listTools] 自己吞掉了网络异常，只有取消会抛出来），
 * 成功时把工具名和描述存进 [AiMcpServer.tools]，下次离线打开详情页也能先画一份。
 */
internal suspend fun refreshMcpTools(server: AiMcpServer): List<AiMcpToolInfo>? =
    AiMcpClient.listToolsResult(server).fold(
        onSuccess = { list ->
            list.map { AiMcpToolInfo(name = it.name, description = it.description) }
                .also { AiMcpSettings.updateTools(server.id, it) }
        },
        // 网络失败时保留旧缓存，不能拿空表覆盖上一次成功的工具清单。
        onFailure = { null },
    )

/** 内置本地服务器条目的 id：UI 用它把详情页切成只读形态。 */
private fun isBuiltinMcpServer(serverId: String): Boolean =
    serverId == LocalMcpServer.BUILTIN_SERVER_ID

/** 内置服务没起来时的错误行；错误提示统一用英文，和 ViewModel 层的风格一致。 */
private const val BUILTIN_SERVER_START_FAILED = "Built-in local MCP server failed to start"

/**
 * 算出这次请求真正要用的服务器配置。
 *
 * 内置条目每次请求前先调 [LocalMcpServer.ensureStarted]：它幂等，返回的是当前真实地址
 * （进程重启后端口可能变化），所以要用它覆盖配置里的旧 URL；外部服务器直接用界面上填好的 [editable]。
 * 返回 null 表示内置服务启动失败。
 */
private suspend fun resolveMcpTarget(loaded: AiMcpServer, editable: AiMcpServer): AiMcpServer? {
    if (loaded.id != LocalMcpServer.BUILTIN_SERVER_ID) return editable
    val endpoint = mcpAttempt {
        withContext(Dispatchers.IO) { LocalMcpServer.ensureStarted() }
    }.getOrNull() ?: return null
    // 本机服务强制 Bearer 鉴权，token 由 App 自己生成并保存：必须从 serverEntry() 取回来，
    // 不能清空 headers，否则所有请求都会被 401。
    val entry = mcpAttempt {
        withContext(Dispatchers.IO) { LocalMcpServer.serverEntry() }
    }.getOrNull() ?: return null
    return editable.copy(url = endpoint, headers = entry.headers)
}

/** 一次连接的结果：url 用于内置条目回填真实端口；tools 为 null 表示这次没连上。 */
private data class McpConnectResult(
    val url: String?,
    val tools: List<AiMcpToolInfo>?,
    val errorText: String?,
)

/**
 * 详情页「重新连接」的公共流程：拉起本机服务 → 握手拉工具列表 → 写回配置缓存。
 *
 * 两套皮肤原来各抄一份完全一样的实现，改一处总有一边漏掉，所以收进这里，
 * 皮肤只负责把结果写进自己的 state。取消原样抛出，其它异常翻成一行错误文本。
 */
private suspend fun connectMcpServer(
    loaded: AiMcpServer,
    editable: AiMcpServer,
): McpConnectResult = try {
    val target = resolveMcpTarget(loaded, editable)
    if (target == null) {
        McpConnectResult(url = null, tools = null, errorText = BUILTIN_SERVER_START_FAILED)
    } else {
        AiMcpClient.listToolsResult(target).fold(
            onSuccess = { list ->
                val infos = list.map { AiMcpToolInfo(name = it.name, description = it.description) }
                // 成功返回空表说明服务器确实没有工具，可以清空；网络失败在 onFailure 处理。
                AiMcpSettings.updateTools(loaded.id, infos)
                McpConnectResult(url = target.url, tools = infos, errorText = null)
            },
            onFailure = { error ->
                McpConnectResult(url = target.url, tools = null, errorText = error.errorText())
            },
        )
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Throwable) {
    McpConnectResult(url = null, tools = null, errorText = error.errorText())
}

/** 一键就绪的结果：state 是要显示的状态，failure 是要显示的原因（null 表示成功）。 */
private data class McpReadyOutcome(
    val state: CoolapkReadyState,
    val failure: String?,
)

/**
 * 一键就绪的公共流程：两套皮肤共用。
 *
 * ensure 自己抛异常时退回只读探测，界面至少显示当前真实状态；异常没有 message 时回退到类名，
 * 否则「技术详情」里会出现空的一行，等于什么都没说。
 */
private suspend fun prepareCoolapkReady(context: Context): McpReadyOutcome {
    val outcome = mcpAttempt { CoolapkReady.ensure(context) }
    val result = outcome.getOrNull()
    if (result != null) {
        return McpReadyOutcome(
            state = result.state,
            failure = if (result.ok) null else (result.reasonKind ?: result.failedStep?.name),
        )
    }
    val probed = mcpAttempt { CoolapkReady.probe(context) }.getOrNull()
        ?: CoolapkReadyState(loaded = true)
    return McpReadyOutcome(state = probed, failure = outcome.exceptionOrNull()?.errorText())
}

/** 把异常收成 Result：取消要原样抛出，runCatching 会连取消一起吞，把页面退出当成一次失败。 */
private suspend fun <T> mcpAttempt(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Throwable) {
    Result.failure(error)
}

/** 异常的一行文本：message 为空时回退到类名，技术详情里才不至于出现空行。 */
private fun Throwable.errorText(): String =
    message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName

/**
 * MCP 服务器详情页：全屏弹出，带自己的顶栏（返回 + 删除），
 * 中间是可二次编辑的名称 / 地址 / 认证，下面是工具列表和每个工具的总开关。
 *
 * 用全屏 Dialog 而不是新建导航路由：设置页本身就是一个屏，详情页只是它的下一层，
 * 这样两套外壳都不用改宿主导航，返回手势和系统返回键天然可用。
 */
@Composable
internal fun McpServerDetailPage(
    serverId: String,
    miuix: Boolean = false,
    onDismiss: () -> Unit,
) {
    // 与宿主 NavDisplay 的 push/pop 对齐：新页整宽从右侧滑入，返回时原路滑出。
    // 详情页是 Dialog（自带窗口），拿不到下层页面的视差位移，所以这里只复刻新页的滑动。
    var visible by remember { mutableStateOf(false) }
    // 首次组合时进度是 0，若不记这一笔，退场判定会在进场前就把窗口关掉。
    var appeared by remember { mutableStateOf(false) }
    // 页面里有耗时操作（一键就绪 / 重新连接）时先不让关：此时关掉会把结果写进已经销毁的 state
    var busyGate by remember { mutableStateOf(false) }
    val busyToast = stringResource(R.string.ai_mcp_ready_running)
    val context = LocalContext.current
    val close: () -> Unit = {
        if (busyGate) {
            // 拦一次并说明原因，比静默无反应好
            Toast.makeText(context, busyToast, Toast.LENGTH_SHORT).show()
        } else {
            visible = false
        }
    }
    LaunchedEffect(Unit) {
        appeared = true
        visible = true
    }
    val enter by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (visible) {
            tween(MCP_DETAIL_ENTER_MS, easing = FastOutSlowInEasing)
        } else {
            tween(MCP_DETAIL_EXIT_MS, easing = FastOutLinearInEasing)
        },
        label = "mcpDetailEnter",
    )
    LaunchedEffect(appeared, visible, enter) {
        if (appeared && !visible && enter <= 0.001f) onDismiss()
    }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            // 铺满整屏并铺到状态栏、导航栏下面，系统栏区域由页面自己上色。
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        // 对话框默认会给背景窗口压暗，状态栏那一条就成了一道灰带；去掉压暗并把窗口撑满。
        val dialogView = LocalView.current
        // 对话框窗口默认按深色状态栏出图标，浅色页面上会看不清；跟随当前背景明暗切换。
        val lightBackground = (if (miuix) {
            MiuixTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        }).luminance() > 0.5f
        LaunchedEffect(dialogView, lightBackground) {
            val window = (dialogView.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
            window.setDimAmount(0f)
            window.setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            WindowCompat.getInsetsController(window, dialogView).apply {
                isAppearanceLightStatusBars = lightBackground
                isAppearanceLightNavigationBars = lightBackground
            }
        }
        // 退场动画期间窗口已经没人用了：置成不吃触摸，下层列表在这 220ms 里就能立刻响应点击
        LaunchedEffect(dialogView, visible) {
            val window = (dialogView.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
            if (visible) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
            } else {
                window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
            }
        }
        // 整页跟着进度从右侧滑入：起点正好在屏幕外，读起来就是一次标准的页面推入。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationX = (1f - enter) * size.width },
        ) {
            if (miuix) {
                McpServerDetailPageMiuix(
                    serverId = serverId,
                    onDismiss = close,
                    onBusyChange = { busyGate = it },
                )
            } else {
                McpServerDetailPageMaterial(
                    serverId = serverId,
                    onDismiss = close,
                    onBusyChange = { busyGate = it },
                )
            }
        }
    }
}

/** 从配置里按 id 取服务器；取不到时返回 null，调用方直接关页。 */
@Composable
private fun rememberMcpServer(serverId: String): AiMcpServer? =
    remember(serverId) { AiMcpSettings.list().firstOrNull { it.id == serverId } }

/** 工具开关只改本机记录里的禁用名单，不动其它字段（先读一遍最新值，避免覆盖刚刷新的工具）。 */
private fun setMcpToolEnabled(serverId: String, toolName: String, enabled: Boolean) {
    val current = AiMcpSettings.list().firstOrNull { it.id == serverId } ?: return
    val next = if (enabled) current.disabledTools - toolName else current.disabledTools + toolName
    AiMcpSettings.update(current.copy(disabledTools = next))
}

/** 详情页三组卡片共用的圆角，和设置页一致。 */
private val McpCardShape = RoundedCornerShape(20.dp)

/** 就绪提示用的暖黄：只点在图标与标题上，不做整块底色。 */
private val McpWarnColor = Color(0xFFF5A623)

/** 就绪提示条的成功色：与设置页卡片里那颗状态点同色。 */
private val McpOkColor = Color(0xFF34C759)

/** 详情页进场时长，取宿主 NavDisplay 推入动画的同一档。 */
private const val MCP_DETAIL_ENTER_MS = 300

/** 详情页退场时长：回退比推入略快，和系统的返回手感一致。 */
private const val MCP_DETAIL_EXIT_MS = 220

// 自检工具（echo / local_status）的展示过滤统一定义在 AiMcpDisplay.kt，设置页与详情页共用 mcpDisplayTools

/** 就绪提示的说明文案：按第一个缺失的前提取对应的一句。 */
private fun mcpReadyDescRes(state: CoolapkReadyState): Int = when (state.missing) {
    CoolapkReadyStep.COOKIE -> R.string.ai_mcp_ready_desc_no_login
    CoolapkReadyStep.DEVICE -> R.string.ai_mcp_ready_desc_no_device
    CoolapkReadyStep.BLOB -> R.string.ai_mcp_ready_desc_no_blob
    null -> R.string.ai_mcp_ready_desc_no_login
}

/** 技术详情那一行：失败原因与卡住的步骤都是排障用的原始标识，不做翻译。 */
private fun mcpReadyTechText(state: CoolapkReadyState, failure: String?): String {
    val parts = ArrayList<String>(3)
    parts.add(failure ?: "-")
    state.missing?.let { parts.add(it.name) }
    state.diagnostic?.let { parts.add(it) }
    return parts.joinToString(" | ")
}

/** 工具组那一行的连接状态，只影响右侧那行文字。 */
private enum class McpConnState { UNTESTED, READY, LOGIN_REQUIRED, FAILED }

/** 连接状态短文案（两套外壳共用）：忙碌时优先显示正在连接；就绪只报状态，数量由左侧计数单独展示。 */
@Composable
private fun mcpConnStateText(state: McpConnState, toolCount: Int, busy: Boolean): String = when {
    busy -> stringResource(R.string.ai_mcp_reconnecting)
    state == McpConnState.READY -> stringResource(R.string.ai_mcp_conn_ready, toolCount)
    state == McpConnState.LOGIN_REQUIRED -> stringResource(R.string.ai_mcp_conn_login_required)
    state == McpConnState.FAILED -> stringResource(R.string.ai_mcp_conn_failed)
    else -> stringResource(R.string.ai_mcp_conn_untested)
}

/** 内置条目徽章（Material3）：弱底色圆角标签，和设置页里其它 chip 同一观感。 */
@Composable
internal fun McpBuiltinBadgeMaterial() {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            text = stringResource(R.string.ai_mcp_builtin_tag),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

/** 内置条目徽章（Miuix）：Miuix 没有同款 Surface，用主色 12% 底 + 主色字。 */
@Composable
internal fun McpBuiltinBadgeMiuix() {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colorScheme.primary.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        MiuixText(
            text = stringResource(R.string.ai_mcp_builtin_tag),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.primary,
        )
    }
}

/** 内置条目的只读字段（Material3）：用两行文本代替不可编辑的输入框。 */
@Composable
private fun McpReadOnlyValueMaterial(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** 内置条目的只读字段（Miuix）。 */
@Composable
private fun McpReadOnlyValueMiuix(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        MiuixText(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        MiuixText(
            text = value,
            style = MiuixTheme.textStyles.body1,
            color = colorScheme.onSurface,
        )
    }
}

/**
 * 详情页分组卡片（Material3）：沿用设置页的平面卡片——无阴影、无描边、弱底色，
 * 标题用主色 titleMedium，右侧可挂一个轻量动作（工具组的「获取工具列表」）。
 */
@Composable
private fun McpSectionMaterial(
    title: String? = null,
    action: (@Composable () -> Unit)? = null,
    contentSpacing: androidx.compose.ui.unit.Dp = 10.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = McpCardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(contentSpacing),
        ) {
            if (title != null || action != null) Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                action?.invoke()
            }
            content()
        }
    }
}

// 详情页是全屏 Dialog，Miuix 的 OverlayDialog / M3 的 AlertDialog 在这种窗口里弹不出来（没有宿主 popup host，
// 也不会新建窗口），所以确认框直接画在页面最上层：一层压暗遮罩加一张卡片，两套外壳共用同一套结构。
@Composable
private fun McpConfirmOverlay(
    miuix: Boolean,
    title: String,
    message: String,
    cancelText: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val swallow = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.32f))
            .clickable(interactionSource = swallow, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 40.dp)
                .clip(McpCardShape)
                .background(
                    if (miuix) MiuixTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerHigh,
                )
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            if (miuix) {
                MiuixText(
                    text = title,
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                MiuixText(
                    text = message,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MiuixTextButton(text = cancelText, onClick = onDismiss, modifier = Modifier.weight(1f))
                    MiuixTextButton(
                        text = confirmText,
                        onClick = onConfirm,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColors(
                            textColor = MiuixTheme.colorScheme.error,
                        ),
                    )
                }
            } else {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text(cancelText) }
                    TextButton(
                        onClick = onConfirm,
                        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) { Text(confirmText) }
                }
            }
        }
    }
}

/**
 * 内置条目的就绪提示条（Material3）：整条可点，一次完成酷安登录态、设备标识与签名材料的准备。
 * 浅色卡片加 1dp 描边，暖黄只留在左侧图标底色与图标本身，标题与说明走正常正文色。
 */
@Composable
private fun McpReadyBannerMaterial(
    state: CoolapkReadyState,
    busy: Boolean,
    failure: String?,
    techOpen: Boolean,
    onEnsure: () -> Unit,
    onToggleTech: () -> Unit,
) {
    // done 不再单独记一份状态，直接从 state 派生：两份真值迟早会不同步
    val done = state.ready
    // 快照还没读完时整条只剩「检测中」：既不可点，也不该先说「未登录」
    val checking = !state.loaded
    // 就绪且没有失败才算 ok：就绪但刷新失败仍要给出说明
    val ok = state.ready && failure == null
    val tone = if (ok) McpOkColor else McpWarnColor
    val shape = RoundedCornerShape(18.dp)
    // 图标 32dp + 间距 12dp：下面几行文字统一按这个量缩进，左边缘与标题对齐
    val textIndent = 44.dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tone.copy(alpha = 0.07f))
            .border(1.dp, tone.copy(alpha = 0.22f), shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = !busy && !done && !checking,
                onClick = onEnsure,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tone.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                // 就绪给对勾、待办给感叹号：已就绪不再用 info 图标，免得看着像「还有说明要看」
                Icon(
                    imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = tone,
                    modifier = Modifier.size(19.dp),
                )
            }
            Text(
                text = stringResource(
                    when {
                        ok -> R.string.ai_coolapk_auth_state_ready
                        checking -> R.string.ai_mcp_ready_title_checking
                        else -> R.string.ai_mcp_ready_title
                    },
                ),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            // 右侧只给一行轻量提示：整条已经可点，这里不抢点击
            if (busy) {
                Text(
                    text = stringResource(R.string.ai_mcp_ready_running),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (!done && !ok && !checking) {
                Text(
                    text = stringResource(R.string.ai_mcp_ready_action),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        // 已就绪时说明只剩「不需要你做什么」，就不再占一行；检测中同样先不下结论
        if (!ok && !checking) {
            Text(
                text = when {
                    done -> stringResource(R.string.ai_mcp_ready_done)
                    failure != null -> stringResource(R.string.ai_mcp_ready_failed, failure)
                    else -> stringResource(mcpReadyDescRes(state))
                },
                modifier = Modifier.padding(start = textIndent, top = 6.dp),
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (failure != null) {
            Text(
                text = stringResource(R.string.ai_mcp_ready_tech),
                modifier = Modifier
                    .padding(start = textIndent, top = 8.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleTech,
                    ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            if (techOpen) {
                Text(
                    text = mcpReadyTechText(state, failure),
                    modifier = Modifier.padding(start = textIndent, top = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 内置条目的就绪提示条（Miuix）：结构与 Material3 版一一对应，图标用图标集里的 Info，暖黄只留在图标底色与图标本身。 */
@Composable
private fun McpReadyBannerMiuix(
    state: CoolapkReadyState,
    busy: Boolean,
    failure: String?,
    techOpen: Boolean,
    onEnsure: () -> Unit,
    onToggleTech: () -> Unit,
) {
    // 与 Material 版一致：done 由 state 派生，检测中整条不可点
    val done = state.ready
    val checking = !state.loaded
    val ok = state.ready && failure == null
    val tone = if (ok) McpOkColor else McpWarnColor
    val shape = RoundedCornerShape(18.dp)
    val textIndent = 44.dp
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(tone.copy(alpha = 0.07f))
            .border(1.dp, tone.copy(alpha = 0.22f), shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = !busy && !done && !checking,
                onClick = onEnsure,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tone.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                // 与 Material3 版同款图标：就绪给对勾，待办给感叹号，不再复用 info 图标
                MiuixIcon(
                    imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = tone,
                    modifier = Modifier.size(19.dp),
                )
            }
            MiuixText(
                text = stringResource(
                    when {
                        ok -> R.string.ai_coolapk_auth_state_ready
                        checking -> R.string.ai_mcp_ready_title_checking
                        else -> R.string.ai_mcp_ready_title
                    },
                ),
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.body1.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                color = colorScheme.onSurface,
            )
            if (busy) {
                MiuixText(
                    text = stringResource(R.string.ai_mcp_ready_running),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            } else if (!done && !ok && !checking) {
                MiuixText(
                    text = stringResource(R.string.ai_mcp_ready_action),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(colorScheme.primary.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                    color = colorScheme.primary,
                )
            }
        }
        // 已就绪时不再用一行文字解释「要做什么」；检测中同样先不下结论
        if (!ok && !checking) {
            MiuixText(
                text = when {
                    done -> stringResource(R.string.ai_mcp_ready_done)
                    failure != null -> stringResource(R.string.ai_mcp_ready_failed, failure)
                    else -> stringResource(mcpReadyDescRes(state))
                },
                modifier = Modifier.padding(start = textIndent, top = 6.dp),
                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp, lineHeight = 18.sp),
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        if (failure != null) {
            MiuixText(
                text = stringResource(R.string.ai_mcp_ready_tech),
                modifier = Modifier
                    .padding(start = textIndent, top = 8.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleTech,
                    ),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.primary,
            )
            if (techOpen) {
                MiuixText(
                    text = mcpReadyTechText(state, failure),
                    modifier = Modifier.padding(start = textIndent, top = 4.dp),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun McpServerDetailPageMaterial(
    serverId: String,
    onDismiss: () -> Unit,
    // 把「有耗时就绪操作在跑」抛给外层：返回键要在那一刻拦一次，别把结果丢进已销毁的界面
    onBusyChange: (Boolean) -> Unit,
) {
    val loaded = rememberMcpServer(serverId)
    if (loaded == null) {
        LaunchedEffect(serverId) { onDismiss() }
        return
    }
    val initialAuth = remember(serverId) { detectMcpAuth(loaded.headers) }
    var name by remember(serverId) { mutableStateOf(loaded.name) }
    var url by remember(serverId) { mutableStateOf(loaded.url) }
    var authMode by remember(serverId) { mutableStateOf(initialAuth.mode) }
    var apiKey by remember(serverId) { mutableStateOf(initialAuth.key) }
    var extraHeaders by remember(serverId) { mutableStateOf(initialAuth.extraHeaders) }
    var tools by remember(serverId) { mutableStateOf(loaded.tools) }
    var disabled by remember(serverId) { mutableStateOf(loaded.disabledTools) }
    var loading by remember(serverId) { mutableStateOf(false) }
    var error by remember(serverId) { mutableStateOf<String?>(null) }
    var showRemove by remember { mutableStateOf(false) }
    // 工具组右侧那一行连接状态：这里只记握手本身的结果，登录态交给 readyState 参与派生
    var connProbeState by remember(serverId) { mutableStateOf(McpConnState.UNTESTED) }
    var connToolCount by remember(serverId) { mutableStateOf(0) }
    // 顶部就绪提示：初值直接取列表页刚探测过的结果，首帧就是最终状态，不会先亮「正在检测」再跳；
    // 缓存为空（冷启动直达详情页）才回落到加载态；probe 只读本地快照，ensure 才会弹 root 授权。
    var readyState by remember { mutableStateOf(CoolapkReadyCache.peek() ?: CoolapkReadyState(loaded = false)) }
    var readyBusy by remember { mutableStateOf(false) }
    var readyFailure by remember { mutableStateOf<String?>(null) }
    var readyTechOpen by remember { mutableStateOf(false) }
    // 工具描述默认两行，点那一行看全文；展开状态按工具名记，刷新列表不丢。
    val expandedTools = remember(serverId) { mutableStateMapOf<String, Boolean>() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val builtin = isBuiltinMcpServer(loaded.id)

    // 连得上不等于能用：内置条目在酷安登录态补齐后要自动从「缺登录态」翻成「可用」，
    // 所以这里由 readyState 派生重算，不用等下一次点「重新连接」。
    val connState = if (connProbeState == McpConnState.READY && builtin && !readyState.ready) {
        McpConnState.LOGIN_REQUIRED
    } else {
        connProbeState
    }

    // 唯一的连接入口：拉起本机服务、握手拉工具列表、把结果写回配置，最后就地显示状态。
    fun refresh() {
        if (loading) return
        loading = true
        error = null
        scope.launch {
            val editable = loaded.copy(
                name = name.trim().ifBlank { loaded.name },
                url = url.trim().ifBlank { loaded.url },
                headers = buildMcpHeaders(authMode, apiKey, extraHeaders),
            )
            // 连接流程两套皮肤共用一份（connectMcpServer），这里只负责把结果落到本页 state
            val outcome = connectMcpServer(loaded, editable)
            loading = false
            // 端口在进程重启后可能变，刷新完让只读地址跟着走
            if (builtin) outcome.url?.let { url = it }
            val infos = outcome.tools
            if (infos != null) {
                tools = infos
                connToolCount = mcpDisplayTools(infos).size
                connProbeState = McpConnState.READY
            } else {
                error = outcome.errorText
                connProbeState = McpConnState.FAILED
            }
        }
    }

    // 一键就绪：内置条目才用得上，也是本页唯一会弹 root 授权的入口，只由点击触发。
    fun ensureReady() {
        if (readyBusy) return
        readyBusy = true
        readyFailure = null
        readyTechOpen = false
        scope.launch {
            val outcome = prepareCoolapkReady(context)
            readyState = outcome.state
            readyFailure = outcome.failure
            readyBusy = false
        }
    }

    // 有耗时操作时告诉外层「现在不能关」：否则 root 授权还没回来页面就没了，结果写进已销毁的 state
    LaunchedEffect(readyBusy, loading) { onBusyChange(readyBusy || loading) }

    LaunchedEffect(serverId) {
        // 连服务与探状态互不依赖：probe 只读快照、秒回；refresh 要握手。串行会让状态条等到握手结束才亮。
        if (builtin) launch {
            mcpAttempt { CoolapkReady.probe(context) }.getOrNull()?.let { readyState = it }
            // 纯快照读不到本机酷安的登录态时再异步读一次（走 su，最坏几十秒），回来后再覆盖
            val deep = mcpAttempt { CoolapkReady.probeDeep(context) }.getOrNull()
            if (deep != null && !readyState.ready) readyState = deep
        }
        refresh()
    }

    // 保存即改配置并关页；两套外壳共用同一份写法。
    val save = {
        AiMcpSettings.update(
            loaded.copy(
                name = name.trim(),
                url = url.trim(),
                headers = buildMcpHeaders(authMode, apiKey, extraHeaders),
            ),
        )
        onDismiss()
    }

    val titleText = name.trim().ifBlank { stringResource(R.string.ai_mcp_detail_title) }
    Box(modifier = Modifier.fillMaxSize()) {
    AiExpressiveScaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        bottomBar = {
            // 主操作固定在底栏：详情页内容可能很长，保存不能藏在滚动末尾。
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Button(
                    enabled = builtin || (name.isNotBlank() && isValidMcpUrl(url) && !loading),
                    // 内置条目没有可保存的字段，按钮退化成关闭页
                    onClick = { if (builtin) onDismiss() else save() },
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .navigationBarsPadding(),
                ) {
                    Text(stringResource(if (builtin) R.string.ai_done else R.string.ai_mcp_save))
                }
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(text = titleText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = { AiTopBarBackButton(onClick = onDismiss) },
                actions = {
                    // 内置条目既没有删除也没有重置入口，只用页面上的启用开关控制
                    if (!builtin) {
                        IconButton(onClick = { showRemove = true }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.ai_mcp_detail_delete),
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
                colors = aiExpressiveTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                windowInsets = WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                ),
            )
        },
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ),
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (builtin) {
                // 顶部标识：一眼看出这条是 App 自带的本机服务
                // 徽标左边缘与顶栏标题对齐：页面内容边距 16dp 再补 12dp，抵消标题自带的内缩
                Box(modifier = Modifier.padding(start = 12.dp)) {
                    McpBuiltinBadgeMaterial()
                }
            }
            // 内置条目登录态没齐时给一条可点提示：整条点击即一键就绪，但不禁用下面的开关
            // 状态条常驻：初值就是「检测中」，读完之后再变成提醒或已就绪
            if (builtin) {
                McpReadyBannerMaterial(
                    state = readyState,
                    busy = readyBusy,
                    failure = readyFailure,
                    techOpen = readyTechOpen,
                    onEnsure = { ensureReady() },
                    onToggleTech = { readyTechOpen = !readyTechOpen },
                )
            }
            McpSectionMaterial(title = stringResource(R.string.ai_mcp_detail_basic)) {
                if (builtin) {
                    // 名称与地址由 App 维护，只读展示：内置条目改坏地址就再也连不上
                    McpReadOnlyValueMaterial(
                        label = stringResource(R.string.ai_mcp_name),
                        value = name,
                    )
                    McpReadOnlyValueMaterial(
                        label = stringResource(R.string.ai_mcp_url_label),
                        value = url,
                    )
                    Text(
                        text = stringResource(R.string.ai_mcp_builtin_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.ai_mcp_name) + stringResource(R.string.ai_field_required)) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(stringResource(R.string.ai_mcp_url_label) + stringResource(R.string.ai_field_required)) },
                        singleLine = true,
                        isError = url.isNotBlank() && !isValidMcpUrl(url),
                        supportingText = {
                            if (url.isNotBlank() && !isValidMcpUrl(url)) {
                                Text(stringResource(R.string.ai_mcp_url_invalid))
                            } else if (url.trim().startsWith("http://")) {
                                Text(stringResource(R.string.ai_mcp_lan_hint))
                            }
                        },
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (builtin) {
                // 本机服务不校验凭据，鉴权输入整块换成一句说明
                McpSectionMaterial(title = stringResource(R.string.ai_mcp_auth)) {
                    Text(
                        text = stringResource(R.string.ai_mcp_builtin_no_auth),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                McpSectionMaterial {
                    McpAuthFieldsMaterial(
                        mode = authMode,
                        onModeChange = { authMode = it },
                        apiKey = apiKey,
                        onApiKeyChange = { apiKey = it },
                        extraHeaders = extraHeaders,
                        onExtraHeadersChange = { extraHeaders = it },
                    )
                }
            }
            // 自检工具（echo / local_status）只在展示层隐藏，其他工具照旧
            val visibleTools = mcpDisplayTools(tools)
            McpSectionMaterial(
                title = stringResource(R.string.ai_mcp_tools_title),
                contentSpacing = 12.dp,
            ) {
                // 计数、重新连接与连接状态压在同一行：计数是主信息，动作与状态紧随其后
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (visibleTools.isEmpty()) {
                        Box(modifier = Modifier.weight(1f))
                    } else {
                        Text(
                            text = stringResource(R.string.ai_mcp_tool_count, visibleTools.size),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // 纯文字动作：不要按钮底色与内边距，这一行才压得下来
                        Text(
                            text = stringResource(
                                if (loading) R.string.ai_mcp_reconnecting else R.string.ai_mcp_reconnect,
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (!loading && isValidMcpUrl(url)) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            modifier = Modifier.clickable(
                                enabled = !loading && isValidMcpUrl(url),
                            ) { refresh() },
                        )
                        val stateText = mcpConnStateText(connState, connToolCount, loading)
                        if (stateText.isNotBlank()) {
                            Text(
                                text = "· " + stateText,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (connState == McpConnState.READY) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    McpWarnColor
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (visibleTools.isEmpty()) {
                    Text(
                        text = stringResource(if (loading) R.string.ai_mcp_loading else R.string.ai_mcp_tools_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    visibleTools.forEach { tool ->
                        // 展开状态按工具名记：刷新列表后依旧保持
                        val expanded = expandedTools[tool.name] == true
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { expandedTools[tool.name] = !expanded },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tool.name, style = MaterialTheme.typography.bodyLarge)
                                if (tool.description.isNotBlank()) {
                                    // 默认两行，点整行看全文
                                    Text(
                                        text = tool.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            AiExpressiveSwitch(
                                checked = tool.name !in disabled,
                                onCheckedChange = { checked ->
                                    disabled = if (checked) disabled - tool.name else disabled + tool.name
                                    setMcpToolEnabled(serverId, tool.name, checked)
                                },
                            )
                        }
                    }
                }
            }
            error?.let {
                Text(
                    text = stringResource(R.string.ai_mcp_test_failed, it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }

        if (showRemove) {
            McpConfirmOverlay(
                miuix = false,
                title = stringResource(R.string.ai_mcp_remove),
                message = stringResource(R.string.ai_mcp_remove_confirm),
                cancelText = stringResource(R.string.ai_mcp_cancel),
                confirmText = stringResource(R.string.ai_mcp_remove),
                onDismiss = { showRemove = false },
                onConfirm = {
                    AiMcpSettings.remove(serverId)
                    showRemove = false
                    onDismiss()
                },
            )
        }
    }
}

@Composable
private fun McpServerDetailPageMiuix(
    serverId: String,
    onDismiss: () -> Unit,
    // 与 Material 版一致：把「有耗时就绪操作在跑」抛给外层，返回时要拦一次
    onBusyChange: (Boolean) -> Unit,
) {
    val loaded = rememberMcpServer(serverId)
    if (loaded == null) {
        LaunchedEffect(serverId) { onDismiss() }
        return
    }
    val initialAuth = remember(serverId) { detectMcpAuth(loaded.headers) }
    var name by remember(serverId) { mutableStateOf(loaded.name) }
    var url by remember(serverId) { mutableStateOf(loaded.url) }
    var authMode by remember(serverId) { mutableStateOf(initialAuth.mode) }
    var apiKey by remember(serverId) { mutableStateOf(initialAuth.key) }
    var extraHeaders by remember(serverId) { mutableStateOf(initialAuth.extraHeaders) }
    var tools by remember(serverId) { mutableStateOf(loaded.tools) }
    var disabled by remember(serverId) { mutableStateOf(loaded.disabledTools) }
    var loading by remember(serverId) { mutableStateOf(false) }
    var error by remember(serverId) { mutableStateOf<String?>(null) }
    var showRemove by remember { mutableStateOf(false) }
    // 工具组右侧那一行连接状态：这里只记握手本身的结果，登录态交给 readyState 参与派生
    var connProbeState by remember(serverId) { mutableStateOf(McpConnState.UNTESTED) }
    var connToolCount by remember(serverId) { mutableStateOf(0) }
    // 顶部就绪提示：初值直接取列表页刚探测过的结果，首帧就是最终状态，不会先亮「正在检测」再跳；
    // 缓存为空（冷启动直达详情页）才回落到加载态；probe 只读本地快照，ensure 才会弹 root 授权。
    var readyState by remember { mutableStateOf(CoolapkReadyCache.peek() ?: CoolapkReadyState(loaded = false)) }
    var readyBusy by remember { mutableStateOf(false) }
    var readyFailure by remember { mutableStateOf<String?>(null) }
    var readyTechOpen by remember { mutableStateOf(false) }
    // 工具描述默认两行，点那一行看全文；展开状态按工具名记，刷新列表不丢。
    val expandedTools = remember(serverId) { mutableStateMapOf<String, Boolean>() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollBehavior = MiuixScrollBehavior()
    val builtin = isBuiltinMcpServer(loaded.id)

    // 连得上不等于能用：内置条目在酷安登录态补齐后要自动从「缺登录态」翻成「可用」，
    // 所以这里由 readyState 派生重算，不用等下一次点「重新连接」。
    val connState = if (connProbeState == McpConnState.READY && builtin && !readyState.ready) {
        McpConnState.LOGIN_REQUIRED
    } else {
        connProbeState
    }

    // 唯一的连接入口：拉起本机服务、握手拉工具列表、把结果写回配置，最后就地显示状态。
    fun refresh() {
        if (loading) return
        loading = true
        error = null
        scope.launch {
            val editable = loaded.copy(
                name = name.trim().ifBlank { loaded.name },
                url = url.trim().ifBlank { loaded.url },
                headers = buildMcpHeaders(authMode, apiKey, extraHeaders),
            )
            // 连接流程两套皮肤共用一份（connectMcpServer），这里只负责把结果落到本页 state
            val outcome = connectMcpServer(loaded, editable)
            loading = false
            // 端口在进程重启后可能变，刷新完让只读地址跟着走
            if (builtin) outcome.url?.let { url = it }
            val infos = outcome.tools
            if (infos != null) {
                tools = infos
                connToolCount = mcpDisplayTools(infos).size
                connProbeState = McpConnState.READY
            } else {
                error = outcome.errorText
                connProbeState = McpConnState.FAILED
            }
        }
    }

    // 一键就绪：内置条目才用得上，也是本页唯一会弹 root 授权的入口，只由点击触发。
    fun ensureReady() {
        if (readyBusy) return
        readyBusy = true
        readyFailure = null
        readyTechOpen = false
        scope.launch {
            val outcome = prepareCoolapkReady(context)
            readyState = outcome.state
            readyFailure = outcome.failure
            readyBusy = false
        }
    }

    // 有耗时操作时告诉外层「现在不能关」：否则 root 授权还没回来页面就没了，结果写进已销毁的 state
    LaunchedEffect(readyBusy, loading) { onBusyChange(readyBusy || loading) }

    LaunchedEffect(serverId) {
        // 连服务与探状态互不依赖：probe 只读快照、秒回；refresh 要握手。串行会让状态条等到握手结束才亮。
        if (builtin) launch {
            mcpAttempt { CoolapkReady.probe(context) }.getOrNull()?.let { readyState = it }
            // 纯快照读不到本机酷安的登录态时再异步读一次（走 su，最坏几十秒），回来后再覆盖
            val deep = mcpAttempt { CoolapkReady.probeDeep(context) }.getOrNull()
            if (deep != null && !readyState.ready) readyState = deep
        }
        refresh()
    }

    // 保存即改配置并关页；两套外壳共用同一份写法。
    val save = {
        AiMcpSettings.update(
            loaded.copy(
                name = name.trim(),
                url = url.trim(),
                headers = buildMcpHeaders(authMode, apiKey, extraHeaders),
            ),
        )
        onDismiss()
    }

    val titleText = name.trim().ifBlank { stringResource(R.string.ai_mcp_detail_title) }
    Box(modifier = Modifier.fillMaxSize()) {
    AiAppScaffold(
        containerColor = colorScheme.surface,
        bottomBar = {
            // 主操作固定在底栏，滚动多长都随手可点。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colorScheme.surface)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                MiuixTextButton(
                    text = stringResource(if (builtin) R.string.ai_done else R.string.ai_mcp_save),
                    // 内置条目没有可保存的字段，按钮退化成关闭页
                    onClick = { if (builtin) onDismiss() else save() },
                    enabled = builtin || (name.isNotBlank() && isValidMcpUrl(url) && !loading),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        topBar = {
            MiuixTopAppBar(
                title = titleText,
                color = colorScheme.surface,
                navigationIcon = {
                    MiuixIconButton(onClick = onDismiss) {
                        MiuixIcon(
                            imageVector = MiuixIcons.Back,
                            contentDescription = null,
                            tint = colorScheme.onBackground,
                        )
                    }
                },
                actions = {
                    // 内置条目既没有删除也没有重置入口，只用页面上的启用开关控制
                    if (!builtin) {
                        MiuixIconButton(onClick = { showRemove = true }) {
                            MiuixIcon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.ai_mcp_detail_delete),
                                tint = colorScheme.error,
                            )
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.surface)
                .padding(padding)
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (builtin) {
                // 顶部标识：一眼看出这条是 App 自带的本机服务
                // 徽标左边缘与顶栏标题对齐：页面内容边距 12dp 再补 16dp，抵消标题自带的内缩
                Box(modifier = Modifier.padding(start = 16.dp)) {
                    McpBuiltinBadgeMiuix()
                }
            }
            // 内置条目登录态没齐时给一条可点提示：整条点击即一键就绪，但不禁用下面的开关
            // 状态条常驻：初值就是「检测中」，读完之后再变成提醒或已就绪
            if (builtin) {
                McpReadyBannerMiuix(
                    state = readyState,
                    busy = readyBusy,
                    failure = readyFailure,
                    techOpen = readyTechOpen,
                    onEnsure = { ensureReady() },
                    onToggleTech = { readyTechOpen = !readyTechOpen },
                )
            }
            AiSettingsSectionMiuix(title = stringResource(R.string.ai_mcp_detail_basic)) {
                if (builtin) {
                    // 名称与地址由 App 维护，只读展示
                    McpReadOnlyValueMiuix(
                        label = stringResource(R.string.ai_mcp_name),
                        value = name,
                    )
                    McpReadOnlyValueMiuix(
                        label = stringResource(R.string.ai_mcp_url_label),
                        value = url,
                    )
                    MiuixText(
                        text = stringResource(R.string.ai_mcp_builtin_desc),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                } else {
                    MiuixTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = stringResource(R.string.ai_mcp_name) + stringResource(R.string.ai_field_required),
                        useLabelAsPlaceholder = true,
                        maxLines = 1,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    MiuixTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = stringResource(R.string.ai_mcp_url_label) + stringResource(R.string.ai_field_required),
                        useLabelAsPlaceholder = true,
                        maxLines = 1,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (url.isNotBlank() && !isValidMcpUrl(url)) {
                        MiuixText(
                            text = stringResource(R.string.ai_mcp_url_invalid),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.error,
                        )
                    } else if (url.trim().startsWith("http://")) {
                        MiuixText(
                            text = stringResource(R.string.ai_mcp_lan_hint),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            if (builtin) {
                // 本机服务不校验凭据，鉴权输入整块换成一句说明
                AiSettingsSectionMiuix {
                    MiuixText(
                        text = stringResource(R.string.ai_mcp_builtin_no_auth),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            } else {
                AiSettingsSectionMiuix {
                    McpAuthFieldsMiuix(
                        mode = authMode,
                        onModeChange = { authMode = it },
                        apiKey = apiKey,
                        onApiKeyChange = { apiKey = it },
                        extraHeaders = extraHeaders,
                        onExtraHeadersChange = { extraHeaders = it },
                    )
                }
            }
            // 自检工具（echo / local_status）只在展示层隐藏，其他工具照旧
            val visibleTools = mcpDisplayTools(tools)
            AiSettingsSectionMiuix(title = stringResource(R.string.ai_mcp_tools_title)) {
                // 计数、重新连接与连接状态压在同一行：计数是主信息，动作与状态紧随其后
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (visibleTools.isEmpty()) {
                        Box(modifier = Modifier.weight(1f))
                    } else {
                        MiuixText(
                            text = stringResource(R.string.ai_mcp_tool_count, visibleTools.size),
                            style = MiuixTheme.textStyles.footnote1.copy(fontSize = 14.sp),
                            color = colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // 纯文字动作：不要按钮底色与内边距，这一行才压得下来
                        MiuixText(
                            text = stringResource(
                                if (loading) R.string.ai_mcp_reconnecting else R.string.ai_mcp_reconnect,
                            ),
                            style = MiuixTheme.textStyles.footnote1,
                            color = if (!loading && isValidMcpUrl(url)) {
                                colorScheme.primary
                            } else {
                                colorScheme.onSurfaceVariantSummary
                            },
                            modifier = Modifier.clickable(
                                enabled = !loading && isValidMcpUrl(url),
                            ) { refresh() },
                        )
                        val stateText = mcpConnStateText(connState, connToolCount, loading)
                        if (stateText.isNotBlank()) {
                            MiuixText(
                                text = "· " + stateText,
                                style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                                color = if (connState == McpConnState.READY) {
                                    colorScheme.onSurfaceVariantSummary
                                } else {
                                    McpWarnColor
                                },
                            )
                        }
                    }
                }
                if (visibleTools.isEmpty()) {
                    MiuixText(
                        text = stringResource(if (loading) R.string.ai_mcp_loading else R.string.ai_mcp_tools_empty),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                } else {
                    visibleTools.forEach { tool ->
                        // 展开状态按工具名记：刷新列表后依旧保持
                        val expanded = expandedTools[tool.name] == true
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) { expandedTools[tool.name] = !expanded },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                MiuixText(tool.name, style = MiuixTheme.textStyles.body1)
                                if (tool.description.isNotBlank()) {
                                    // 默认两行，点整行看全文
                                    MiuixText(
                                        text = tool.description,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = colorScheme.onSurfaceVariantSummary,
                                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            MiuixSwitch(
                                checked = tool.name !in disabled,
                                onCheckedChange = { checked ->
                                    disabled = if (checked) disabled - tool.name else disabled + tool.name
                                    setMcpToolEnabled(serverId, tool.name, checked)
                                },
                            )
                        }
                    }
                }
            }
            error?.let {
                MiuixText(
                    text = stringResource(R.string.ai_mcp_test_failed, it),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }

        if (showRemove) {
            McpConfirmOverlay(
                miuix = true,
                title = stringResource(R.string.ai_mcp_remove),
                message = stringResource(R.string.ai_mcp_remove_confirm),
                cancelText = stringResource(R.string.ai_mcp_cancel),
                confirmText = stringResource(R.string.ai_mcp_remove),
                onDismiss = { showRemove = false },
                onConfirm = {
                    AiMcpSettings.remove(serverId)
                    showRemove = false
                    onDismiss()
                },
            )
        }
    }
}
