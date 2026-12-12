package com.sukisu.ultra.ai
import com.sukisu.ultra.R

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.ai.local.LocalMcpServer
import com.sukisu.ultra.ai.local.ui.CoolapkAuthCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 设置项圆角：行高亮与输入框外层保持一致，避免同页出现 4/12/16dp 三种圆角。 */
private val SettingsRowShape = RoundedCornerShape(12.dp)

/**
 * 与 [AiMcpClient.validUrl] 保持一致的即时校验：只允许 https；
 * 本机回环地址额外允许 http，方便本地调试。`httpx://` 等非法 scheme 一律拒绝。
 */
internal fun isValidMcpUrl(raw: String): Boolean {
    val text = raw.trim()
    if (text.isEmpty()) return false
    val uri = runCatching { java.net.URI(text) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    val host = uri.host?.lowercase()?.trim('[', ']') ?: return false
    val loopback = host == "localhost" || host == "127.0.0.1" || host == "::1"
    return scheme == "https" || (scheme == "http" && (loopback || AiMcpClient.isPrivateIpv4(host)))
}

/**
 * AI 设置页里的「MCP 服务器」分组（联网搜索分组已拆分到 [AiSearchSettingsSection]）。
 *
 * 这里刻意只用 Material3 控件：设置页的 Material / Miuix 两套外壳都调用同一个 composable，
 * 避免再维护两份几乎相同的配置界面。两套主题的颜色由外层 theme 决定。
 */
@Composable
internal fun AiMcpSettingsSection(
    modifier: Modifier = Modifier,
    // 详情页已经是宿主导航的一层路由，这里只把「要打开哪个服务器」抛回给宿主。
    onOpenDetail: (String) -> Unit = {},
) {
    // 首帧先给空列表：读 prefs + Keystore 解密都要 IO，别让它在主线程上等。
    var servers by remember { mutableStateOf(emptyList<AiMcpServer>()) }
    var showAddServer by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptics = rememberAiHaptics()

    // 首次进设置页把内置条目写回配置：ensureRegistered 幂等，放在 LaunchedEffect(Unit) 里
    // 只跑一次，不会因为每次重组都写盘；写完顺手刷新列表。
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { runCatching { LocalMcpServer.ensureRegistered() } }
        servers = withContext(Dispatchers.IO) { AiMcpSettings.list() }
    }

    fun refresh() {
        // 读配置要过 Keystore 解密，交给 IO；数据回来再切回主线程写 state
        scope.launch { servers = withContext(Dispatchers.IO) { AiMcpSettings.list() } }
    }

    // 详情页是独立路由，pop 回来这一段不会重建：删服务器、刷新工具后靠订阅把列表同步过来。
    DisposableEffect(Unit) {
        val unsubscribe = AiMcpSettings.observe { scope.launch { refresh() } }
        onDispose { unsubscribe() }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (servers.isEmpty()) {
            Text(
                text = stringResource(R.string.ai_mcp_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                servers.forEach { server ->
                    McpServerRow(
                        server = server,
                        onToggle = { checked ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    AiMcpSettings.update(server.copy(enabled = checked))
                                }
                                refresh()
                            }
                        },
                        onRemove = {
                            scope.launch {
                                withContext(Dispatchers.IO) { AiMcpSettings.remove(server.id) }
                                refresh()
                            }
                        },
                        onOpen = { onOpenDetail(server.id) },
                    )
                }
            }
        }
        OutlinedButton(
            onClick = {
                haptics.tap()
                showAddServer = true
            },
            modifier = Modifier.fillMaxWidth(),
            shape = SettingsCardShape,
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.ai_mcp_add),
                modifier = Modifier.padding(start = 6.dp),
            )
        }

        // 本地 MCP 内置服务器的酷安登录态：状态、凭据来源、手动覆盖入口都收在这一张卡片里。
        CoolapkAuthCard()
    }

    if (showAddServer) {
        McpAddServerFlow(
            onDismiss = { showAddServer = false },
            onSave = { server ->
                showAddServer = false
                scope.launch {
                    withContext(Dispatchers.IO) { AiMcpSettings.add(server) }
                    refresh()
                    // 刚加完就把工具清单拉一遍，点进详情页时不用再等一次网络。
                    refreshMcpTools(server)
                }
            },
        )
    }
}

/**
 * 凭据输入：三档认证方式 + 只填密钥，自定义请求头收在可展开入口里。
 *
 * 两种认证方式只是请求头写法的差别（Bearer / X-API-Key），解析与拼装都交给
 * [detectMcpAuth] / [buildMcpHeaders]，M3 与 Miuix 共用同一套规则。
 */
/**
 * 认证方式用的紧凑 chip：等宽、单行，文字不省略。
 *
 * Material 的 FilterChip 自带较大的左右内边距，三分宽时 X-API-Key 会被截断，
 * 所以这里自己画一层，只保留描边与选中填色。
 */
@Composable
private fun McpAuthChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberAiHaptics()
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = {
                haptics.tap()
                onClick()
            }),
        color = if (selected) colors.secondaryContainer else Color.Transparent,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
        shape = RoundedCornerShape(10.dp),
        border = if (selected) null else BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun McpAuthFieldsMaterial(
    mode: McpAuthMode,
    onModeChange: (McpAuthMode) -> Unit,
    apiKey: String,
    onApiKeyChange: (String) -> Unit,
    extraHeaders: String,
    onExtraHeadersChange: (String) -> Unit,
) {
    var keyVisible by remember { mutableStateOf(false) }
    var headersExpanded by remember { mutableStateOf(mode == McpAuthMode.Custom) }
    val haptics = rememberAiHaptics()
    Text(
        // 有的 MCP 服务器不校验凭据，认证方式和密钥都不标必填。
        text = stringResource(R.string.ai_mcp_auth),
        style = MaterialTheme.typography.labelMedium,
    )
    // 三档排一行：每枚只占自己文字的宽度，既不换行也不留多余空白。
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        McpAuthMode.entries.forEach { entry ->
            McpAuthChip(
                text = stringResource(entry.labelRes()),
                selected = mode == entry,
                onClick = { onModeChange(entry) },
            )
        }
    }
    if (mode == McpAuthMode.Custom) {
        OutlinedTextField(
            value = extraHeaders,
            onValueChange = onExtraHeadersChange,
            label = { Text(stringResource(R.string.ai_mcp_headers) + stringResource(R.string.ai_field_optional)) },
            placeholder = { Text(stringResource(R.string.ai_mcp_custom_hint)) },
            minLines = 2,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        )
        return
    }
    OutlinedTextField(
        value = apiKey,
        onValueChange = onApiKeyChange,
        label = { Text(stringResource(R.string.ai_mcp_key)) },
        singleLine = true,
        // 密钥默认打码，右侧眼睛临时明文核对，避免截图或旁人看到。
        visualTransformation = if (keyVisible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        trailingIcon = {
            IconButton(onClick = { haptics.tap(); keyVisible = !keyVisible }) {
                Icon(
                    imageVector = if (keyVisible) {
                        Icons.Rounded.VisibilityOff
                    } else {
                        Icons.Rounded.Visibility
                    },
                    contentDescription = stringResource(R.string.ai_mcp_key),
                    modifier = Modifier.size(18.dp),
                )
            }
        },
        supportingText = { Text(stringResource(mode.keyHintRes())) },
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    )
    // 其他请求头默认收起：多数服务只认一个密钥，需要时再展开。
    if (!headersExpanded) {
        TextButton(onClick = {
            haptics.tap()
            headersExpanded = true
        }) {
            Text(
                text = "+ " + stringResource(R.string.ai_mcp_extra_headers),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    } else {
        OutlinedTextField(
            value = extraHeaders,
            onValueChange = onExtraHeadersChange,
            label = { Text(stringResource(R.string.ai_mcp_extra_headers)) },
            placeholder = { Text(stringResource(R.string.ai_mcp_custom_hint)) },
            minLines = 2,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 添加服务器先选入口：粘贴 JSON 导入，或者手动填表单。 */
@Composable
private fun McpAddChoiceDialog(
    onDismiss: () -> Unit,
    onImport: () -> Unit,
    onForm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ai_mcp_add_choose_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                McpAddChoiceRow(
                    icon = R.drawable.ai_ic_plus_file,
                    title = stringResource(R.string.ai_mcp_add_import),
                    subtitle = stringResource(R.string.ai_mcp_add_import_desc),
                    onClick = onImport,
                )
                McpAddChoiceRow(
                    icon = R.drawable.ai_ic_mcp_manual,
                    title = stringResource(R.string.ai_mcp_add_form),
                    subtitle = stringResource(R.string.ai_mcp_add_form_desc),
                    onClick = onForm,
                )
            }
        },
        confirmButton = {},
    )
}

/** 一个可点整行的入口：标题 + 一行说明，两行并排看比两个按钮更清楚。 */
@Composable
private fun McpAddChoiceRow(icon: Int, title: String, subtitle: String, onClick: () -> Unit) {
    val haptics = rememberAiHaptics()
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceBright,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = {
                haptics.tap()
                onClick()
            }),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * 「添加服务器」向导：先选入口，再进粘贴导入或手动表单。
 *
 * 导入只命中一台服务器时回到表单并预填，用户还能改名、补密钥；命中多台直接落库。
 */
// 跳过条数要到点击时才拿到，Toast 只活 2 秒；配置变化导致这一句话落后可忽略。
@android.annotation.SuppressLint("LocalContextGetResourceValueCall")
@Composable
private fun McpAddServerFlow(onDismiss: () -> Unit, onSave: (AiMcpServer) -> Unit) {
    var mode by remember { mutableStateOf(McpAddServerMode.Choose) }
    var prefill by remember { mutableStateOf<AiMcpServer?>(null) }
    var importText by remember { mutableStateOf("") }
    var importFailed by remember { mutableStateOf(false) }
    val context = LocalContext.current

    when (mode) {
        McpAddServerMode.Choose -> McpAddChoiceDialog(
            onDismiss = onDismiss,
            onImport = { mode = McpAddServerMode.Import },
            onForm = {
                prefill = null
                mode = McpAddServerMode.Form
            },
        )

        McpAddServerMode.Import -> McpImportDialog(
            text = importText,
            failed = importFailed,
            onTextChange = { importText = it; importFailed = false },
            onDismiss = { mode = McpAddServerMode.Choose },
            onConfirm = {
                val imported = importMcpServers(importText)
                if (imported == null) {
                    importFailed = true
                } else {
                    if (imported.skipped.isNotEmpty()) {
                        Toast.makeText(
                            context,
                            context.getString(R.string.ai_mcp_import_skipped, imported.skipped.size),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    if (imported.servers.size == 1) {
                        importText = ""
                        importFailed = false
                        prefill = imported.servers.first()
                        mode = McpAddServerMode.Form
                    } else {
                        imported.servers.forEach(onSave)
                        onDismiss()
                    }
                }
            },
        )

        McpAddServerMode.Form -> McpServerAddDialog(
            prefill = prefill,
            onDismiss = onDismiss,
            onSave = onSave,
        )
    }
}

/**
 * 新增 MCP 服务器弹窗（对齐 RikkaHub 的字段顺序，改成轻量弹窗）：
 * 名称 → 地址 → 认证方式与密钥（其他请求头可选） → 保存/取消。
 *
 * [prefill] 来自 JSON 导入：单条命中时预填表单，而不是替用户直接落库。
 */
@Composable
private fun McpServerAddDialog(
    prefill: AiMcpServer?,
    onDismiss: () -> Unit,
    onSave: (AiMcpServer) -> Unit,
) {
    val prefilledAuth = remember(prefill) { prefill?.headers?.let { detectMcpAuth(it) } }
    var name by remember { mutableStateOf(prefill?.name.orEmpty()) }
    var url by remember { mutableStateOf(prefill?.url.orEmpty()) }
    var enabled by remember { mutableStateOf(true) }
    var transport by remember { mutableStateOf("STREAMABLE_HTTP") }
    var authMode by remember { mutableStateOf(prefilledAuth?.mode ?: McpAuthMode.Bearer) }
    var apiKey by remember { mutableStateOf(prefilledAuth?.key.orEmpty()) }
    var extraHeaders by remember { mutableStateOf(prefilledAuth?.extraHeaders.orEmpty()) }
    val haptics = rememberAiHaptics()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ai_mcp_add)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.ai_mcp_enabled),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    AiExpressiveSwitch(checked = enabled, onCheckedChange = { enabled = it })
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.ai_mcp_name) + stringResource(R.string.ai_field_required)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(R.string.ai_mcp_transport),
                    style = MaterialTheme.typography.labelMedium,
                )
                // SSE（legacy）客户端尚未实现，先只提供 Streamable HTTP，避免选了不生效的选项。
                val transportOptions = listOf("STREAMABLE_HTTP" to "Streamable HTTP")
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    transportOptions.forEachIndexed { index, (value, label) ->
                        SegmentedButton(
                            selected = transport == value,
                            onClick = {
                                haptics.tap()
                                transport = value
                            },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = transportOptions.size,
                            ),
                        ) {
                            Text(label)
                        }
                    }
                }
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.ai_mcp_url_label) + stringResource(R.string.ai_field_required)) },
                    placeholder = { Text("https://example.com/mcp") },
                    singleLine = true,
                    isError = url.isNotBlank() && !isValidMcpUrl(url),
                    supportingText = {
                        if (url.isNotBlank() && !isValidMcpUrl(url)) {
                            Text(stringResource(R.string.ai_mcp_url_invalid))
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
                McpAuthFieldsMaterial(
                    mode = authMode,
                    onModeChange = { authMode = it },
                    apiKey = apiKey,
                    onApiKeyChange = { apiKey = it },
                    extraHeaders = extraHeaders,
                    onExtraHeadersChange = { extraHeaders = it },
                )            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && isValidMcpUrl(url),
                onClick = {
                    haptics.tap()
                    onSave(
                        AiMcpServer(
                            id = "mcp_" + System.currentTimeMillis(),
                            name = name.trim(),
                            url = url.trim(),
                            enabled = enabled,
                            transport = transport,
                            headers = buildMcpHeaders(authMode, apiKey, extraHeaders),
                        )
                    )
                },
            ) { Text(stringResource(R.string.ai_mcp_save)) }
        },
        dismissButton = {
            TextButton(onClick = {
                haptics.tap()
                onDismiss()
            }) { Text(stringResource(R.string.ai_mcp_cancel)) }
        },
    )
}

/**
 * 服务器列表行：整行可点进详情，右侧开关直接控制启用。
 */
@Composable
private fun McpServerRow(
    server: AiMcpServer,
    onToggle: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onOpen: () -> Unit,
) {
    val haptics = rememberAiHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SettingsRowShape)
            .clickable(onClick = {
                haptics.tap()
                onOpen()
            })
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(server.name, style = MaterialTheme.typography.bodyLarge)
                // 内置条目挂一枚徽章，和用户自己加的服务器区分开
                if (server.id == LocalMcpServer.BUILTIN_SERVER_ID) {
                    Box(modifier = Modifier.padding(start = 6.dp)) {
                        McpBuiltinBadgeMaterial()
                    }
                }
                if (!server.enabled) {
                    Text(
                        text = stringResource(R.string.ai_mcp_disabled_tag),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
            Text(
                server.url,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (server.tools.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.ai_mcp_tool_count, server.tools.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        AiExpressiveSwitch(checked = server.enabled, onCheckedChange = onToggle)
        // 右箭头提示这一行能进详情页。
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 2.dp),
        )
    }
}

/** "Key: Value" 每行一条，解析成 Map；解析不出冒号的行忽略。 */
internal fun parseHeaders(raw: String): Map<String, String> = raw
    .lines()
    .mapNotNull { line ->
        val idx = line.indexOf(':')
        if (idx <= 0) null else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
    }
    .filter { it.first.isNotBlank() }
    .toMap()
/** 导入弹窗（Material3）：粘贴 MCP 配置 JSON，解析成功后回填表单或直接落库。 */
@Composable
private fun McpImportDialog(
    text: String,
    failed: Boolean,
    onTextChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val haptics = rememberAiHaptics()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ai_mcp_import_title)) },
        text = {
            // 占位符是 7 行的示例 JSON（和用户贴的配置同形），起始高度就得容下它，别裁掉。
            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                // 只留 placeholder：带 label 时 M3 的空态只在聚焦后显示占位符，用户会看到一片空框。
                // 示例 JSON 行较长，用 bodySmall：占位符不换行，整段格式一眼看清；输入的文字仍是正文大小。
                placeholder = {
                    Text(
                        text = stringResource(R.string.ai_mcp_import_placeholder),
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                minLines = 7,
                maxLines = 12,
                isError = failed,
                supportingText = {
                    Text(
                        text = stringResource(
                            if (failed) R.string.ai_mcp_import_invalid else R.string.ai_mcp_import_hint,
                        ),
                    )
                },
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = {
                haptics.tap()
                onConfirm()
            }) {
                Text(stringResource(R.string.ai_mcp_import_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = {
                haptics.tap()
                onDismiss()
            }) { Text(stringResource(R.string.ai_mcp_cancel)) }
        },
    )
}
