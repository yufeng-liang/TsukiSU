package com.sukisu.ultra.ai
import androidx.compose.foundation.shape.CircleShape
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleBackground
import com.sukisu.ultra.R

import android.Manifest
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.util.stableNavigationBarsPadding
import com.sukisu.ultra.ui.util.stableStatusBarsPadding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 分享图导出的 MIME：与 AiShareImage 里的 .webp 产物保持一致。 */
private const val SHARE_IMAGE_MIME = "image/webp"
private const val SHARE_MARKDOWN_MIME = "text/markdown"

/** 导出按钮状态：图片保存到相册或 Markdown 写入 SAF 后复用同一套按钮文案。 */
private enum class AiShareExportButtonState {
    Idle,
    Saving,
    Saved,
    Failed,
}

/**
 * 助手消息分享 / 导出预览：上方是实时预览（图片分页或 Markdown 文本），下方是可折叠设置区
 * （范围 / 格式 / 图片深浅 / 是否包含提问 / 是否包含思考与工具过程）以及「导出」「分享」按钮。
 * 默认值固定为：当前消息、图片、浅色、包含提问、不包含思考 / 工具。
 */
@Composable
internal fun AiShareDialog(
    sessionTitle: String,
    targetMessageId: String,
    messages: List<AiChatMessage>,
    miuix: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf(AiShareSettings()) }
    var settingsExpanded by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<AiShareResult?>(null) }
    var generating by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var renderGeneration by remember { mutableIntStateOf(0) }
    var pendingExportMarkdown by remember { mutableStateOf<String?>(null) }
    var pendingExportKey by remember { mutableStateOf<String?>(null) }
    var shareBusy by remember { mutableStateOf(false) }
    var markdownShareDir by remember { mutableStateOf<File?>(null) }
    // 预览与导出共享同一个导出时间，避免每次重组/点击时时间戳变化导致 Markdown 预览闪烁或与导出不一致。
    val shareTimestamp = remember { System.currentTimeMillis() }
    // 按内容指纹缓存图片渲染结果：单轮会话在「当前这条消息 / 整个会话」间切换时内容相同，直接复用，
    // 不重新渲染、不闪烁、也不清掉旧目录。
    val renderCache = remember { LinkedHashMap<String, Pair<File, AiShareResult>>() }
    val trackedOutputDirs = remember { ArrayList<File>() }
    val exportStates = remember { mutableStateMapOf<String, AiShareExportButtonState>() }
    val cacheCleaned = remember { AtomicBoolean(false) }

    val canIncludeUser = hasUserQuestionForShare(messages, targetMessageId, settings.scope)
    val scopedMessages = collectAiShareMessages(
        messages = messages,
        targetMessageId = targetMessageId,
        scope = settings.scope,
        includeUser = settings.includeUser,
    )
    // 指纹只看真正影响渲染结果的内容/开关（不含 scope 本身），所以内容相同的范围切换自动命中缓存。
    val renderKey = buildString {
        append(settings.format.name).append('|')
        append(sessionTitle).append('|')
        append(scopedMessages.hashCode()).append('|')
        append(settings.includeThinkingTools).append('|')
        if (settings.format == AiShareFormat.IMAGE) append(settings.darkTheme)
    }
    val exportKey = renderKey
    val exportState = exportStates[exportKey] ?: AiShareExportButtonState.Idle
    val markdownPreview = remember(renderKey) {
        if (settings.format == AiShareFormat.MARKDOWN) {
            buildShareMarkdown(
                title = sessionTitle,
                exportedAtMillis = shareTimestamp,
                messages = messages,
                targetMessageId = targetMessageId,
                settings = settings,
            )
        } else {
            null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            trackedOutputDirs.forEach { cleanupAiShareOutputDir(it) }
            trackedOutputDirs.clear()
            renderCache.clear()
        }
    }

    LaunchedEffect(renderKey, attempt) {
        val generation = ++renderGeneration
        error = null
        if (settings.format != AiShareFormat.IMAGE) {
            result = null
            generating = false
            return@LaunchedEffect
        }
        val cached = renderCache[renderKey]
        if (cached != null) {
            result = cached.second
            generating = false
            return@LaunchedEffect
        }
        result = null
        generating = true
        // 快速连续切换设置时短暂防抖，旧请求会被 LaunchedEffect 取消；缓存命中在上面已立即返回。
        delay(120)
        val output = newAiShareOutputDir(context)
        trackedOutputDirs += output
        var keepOutput = false
        try {
            val rendered = withContext(Dispatchers.Default) {
                if (cacheCleaned.compareAndSet(false, true)) cleanupAiShareCache(context)
                val job = coroutineContext[Job]
                renderAiShareImages(
                    context = context,
                    title = sessionTitle,
                    messages = scopedMessages,
                    includeThinkingAndTools = settings.includeThinkingTools,
                    dark = settings.darkTheme,
                    outputRoot = output,
                    isCancelled = { job?.isActive == false },
                )
            }
            if (generation == renderGeneration) {
                renderCache[renderKey] = output to rendered
                keepOutput = true
                // 只保留最近 3 份预览，淘汰旧目录，避免反复切设置堆积缓存文件。
                if (renderCache.size > 3) {
                    val evictKey = renderCache.keys.firstOrNull { it != renderKey }
                    if (evictKey != null) {
                        val evicted = renderCache.remove(evictKey)
                        if (evicted != null) {
                            cleanupAiShareOutputDir(evicted.first)
                            trackedOutputDirs.remove(evicted.first)
                        }
                    }
                }
                result = rendered
                error = null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            if (generation == renderGeneration) {
                error = failure.message ?: context.getString(R.string.ai_share_failed)
            }
        } finally {
            if (!keepOutput) {
                cleanupAiShareOutputDir(output)
                trackedOutputDirs.remove(output)
            }
            if (generation == renderGeneration) generating = false
        }
    }

    fun toast(textRes: Int, long: Boolean = false) {
        Toast.makeText(context, context.getString(textRes), if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }

    fun exportImagesNow() {
        val key = exportKey
        when (exportStates[key]) {
            AiShareExportButtonState.Saved -> {
                toast(R.string.ai_share_already_exported)
                return
            }
            AiShareExportButtonState.Saving -> return
            else -> Unit
        }
        val files = result?.files ?: return
        exportStates[key] = AiShareExportButtonState.Saving
        scope.launch {
            val outcome = withContext(Dispatchers.IO) { exportAiShareImages(context, files) }
            val newState = when (outcome) {
                AiShareExportOutcome.Saved -> AiShareExportButtonState.Saved
                AiShareExportOutcome.PermissionDenied,
                AiShareExportOutcome.Failed,
                -> AiShareExportButtonState.Failed
            }
            // 只有仍在等待这次保存时才写回状态，避免切到别的设置后污染新页面状态。
            if (exportStates[key] == AiShareExportButtonState.Saving) exportStates[key] = newState
            when (outcome) {
                AiShareExportOutcome.Saved -> toast(R.string.ai_share_exported)
                AiShareExportOutcome.PermissionDenied -> toast(R.string.ai_share_permission_denied, long = true)
                AiShareExportOutcome.Failed -> toast(R.string.ai_share_export_failed)
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            exportImagesNow()
        } else {
            exportStates[exportKey] = AiShareExportButtonState.Failed
            toast(R.string.ai_share_permission_denied, long = true)
        }
    }

    fun requestImageExport() {
        if (Build.VERSION.SDK_INT <= 28 &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            exportImagesNow()
        }
    }

    val exportMarkdownLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(SHARE_MARKDOWN_MIME),
    ) { uri ->
        val markdown = pendingExportMarkdown
        val key = pendingExportKey
        pendingExportMarkdown = null
        pendingExportKey = null
        if (uri != null && markdown != null && key != null) {
            exportStates[key] = AiShareExportButtonState.Saving
            scope.launch {
                val ok = writeExportToUri(context, uri, markdown)
                exportStates[key] = if (ok) AiShareExportButtonState.Saved else AiShareExportButtonState.Failed
                toast(if (ok) R.string.ai_share_exported else R.string.ai_share_export_failed)
            }
        } else if (key != null && exportStates[key] == AiShareExportButtonState.Saving) {
            // 用户取消文件选择：恢复可点击，不把它当成失败。
            exportStates[key] = AiShareExportButtonState.Idle
        }
    }

    fun exportNow() {
        val key = exportKey
        when (exportStates[key]) {
            AiShareExportButtonState.Saved -> {
                toast(R.string.ai_share_already_exported)
                return
            }
            AiShareExportButtonState.Saving -> return
            else -> Unit
        }
        if (settings.format == AiShareFormat.IMAGE) {
            if (result == null || generating) return
            requestImageExport()
            return
        }
        val markdown = markdownPreview ?: return
        if (markdown.isEmpty()) return
        pendingExportMarkdown = markdown
        pendingExportKey = key
        exportStates[key] = AiShareExportButtonState.Saving
        runCatching {
            exportMarkdownLauncher.launch(safeExportFileName(sessionTitle, shareTimestamp) + ".md")
        }.onFailure {
            pendingExportMarkdown = null
            pendingExportKey = null
            exportStates[key] = AiShareExportButtonState.Failed
            toast(R.string.ai_share_export_failed)
        }
    }

    fun shareNow() {
        if (shareBusy) return
        if (exportState == AiShareExportButtonState.Saving) return
        if (settings.format == AiShareFormat.MARKDOWN) {
            val markdown = markdownPreview ?: return
            val now = shareTimestamp
            shareBusy = true
            scope.launch {
                try {
                    val dir = markdownShareDir?.takeIf { it.isDirectory } ?: newAiShareOutputDir(context).also {
                        markdownShareDir = it
                        trackedOutputDirs += it
                    }
                    val uri = withContext(Dispatchers.IO) {
                        runCatching {
                            dir.mkdirs()
                            val file = File(dir, safeExportFileName(sessionTitle, now) + ".md")
                            file.writeBytes(markdown.toByteArray(Charsets.UTF_8))
                            FileProvider.getUriForFile(
                                context,
                                context.packageName + ".fileprovider",
                                file,
                            )
                        }.getOrNull()
                    }
                    if (uri == null) {
                        toast(R.string.ai_share_failed, long = true)
                    } else {
                        runCatching {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = SHARE_MARKDOWN_MIME
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_SUBJECT, sessionTitle)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(
                                Intent.createChooser(intent, context.getString(R.string.ai_share_share)),
                            )
                        }.onFailure {
                            toast(R.string.ai_share_failed, long = true)
                        }
                    }
                } finally {
                    shareBusy = false
                }
            }
            return
        }
        if (generating) return
        val files = result?.files ?: return
        shareBusy = true
        try {
            runCatching {
                val uris = ArrayList<Uri>(files.size)
                files.forEach { file ->
                    uris += FileProvider.getUriForFile(
                        context,
                        context.packageName + ".fileprovider",
                        file,
                    )
                }
                val intent = if (uris.size == 1) {
                    Intent(Intent.ACTION_SEND).apply {
                        type = SHARE_IMAGE_MIME
                        putExtra(Intent.EXTRA_STREAM, uris.first())
                        // 与 Markdown 分享路径对齐：补会话标题，供邮件等读取 Subject 的接收方使用。
                        putExtra(Intent.EXTRA_SUBJECT, sessionTitle)
                    }
                } else {
                    Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                        type = SHARE_IMAGE_MIME
                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                        putExtra(Intent.EXTRA_SUBJECT, sessionTitle)
                    }
                }
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(
                    Intent.createChooser(intent, context.getString(R.string.ai_share_share)),
                )
            }.onFailure {
                toast(R.string.ai_share_failed, long = true)
            }
        } finally {
            shareBusy = false
        }
    }

    val exportLabel = when (exportState) {
        AiShareExportButtonState.Idle -> stringResource(R.string.ai_share_export)
        AiShareExportButtonState.Saving -> stringResource(R.string.ai_share_exporting)
        AiShareExportButtonState.Saved -> stringResource(R.string.ai_share_exported)
        AiShareExportButtonState.Failed -> stringResource(R.string.ai_share_export_failed)
    }
    val exportEnabled = when (settings.format) {
        AiShareFormat.IMAGE -> result != null && !generating && exportState != AiShareExportButtonState.Saving
        AiShareFormat.MARKDOWN -> !markdownPreview.isNullOrEmpty() && exportState != AiShareExportButtonState.Saving
    }
    val shareEnabled = when (settings.format) {
        AiShareFormat.IMAGE -> result != null && !generating && !shareBusy && exportState != AiShareExportButtonState.Saving
        AiShareFormat.MARKDOWN -> !markdownPreview.isNullOrEmpty() && !shareBusy && exportState != AiShareExportButtonState.Saving
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        // 这是独立的 Dialog 窗口，状态栏/导航栏图标深浅不会跟随主题自动切换，按页面明暗单独同步。
        DialogSystemBarAppearance(darkTheme = isInDarkTheme())
        if (miuix) {
            AiShareDialogContentMiuix(
                result = result,
                generating = generating,
                error = error,
                markdownPreview = markdownPreview,
                settings = settings,
                onSettingsChange = { settings = it },
                settingsExpanded = settingsExpanded,
                onSettingsExpandedChange = { settingsExpanded = it },
                canIncludeUser = canIncludeUser,
                exportLabel = exportLabel,
                exportEnabled = exportEnabled,
                shareEnabled = shareEnabled,
                onDismiss = onDismiss,
                onRetry = { attempt++ },
                onExport = ::exportNow,
                onShare = ::shareNow,
            )
        } else {
            AiShareDialogContentMaterial(
                result = result,
                generating = generating,
                error = error,
                markdownPreview = markdownPreview,
                settings = settings,
                onSettingsChange = { settings = it },
                settingsExpanded = settingsExpanded,
                onSettingsExpandedChange = { settingsExpanded = it },
                canIncludeUser = canIncludeUser,
                exportLabel = exportLabel,
                exportEnabled = exportEnabled,
                shareEnabled = shareEnabled,
                onDismiss = onDismiss,
                onRetry = { attempt++ },
                onExport = ::exportNow,
                onShare = ::shareNow,
            )
        }
    }
}

@Composable
private fun AiShareSettingsSummary(settings: AiShareSettings): String {
    val scope = stringResource(
        if (settings.scope == AiShareScope.CURRENT_MESSAGE) R.string.ai_share_scope_current
        else R.string.ai_share_scope_whole,
    )
    val format = stringResource(
        if (settings.format == AiShareFormat.IMAGE) R.string.ai_share_format_image
        else R.string.ai_share_format_markdown,
    )
    return if (settings.format == AiShareFormat.IMAGE) {
        val theme = stringResource(
            if (settings.darkTheme) R.string.ai_share_style_dark else R.string.ai_share_style_light,
        )
        "$scope · $format · $theme"
    } else {
        "$scope · $format"
    }
}

@Composable
private fun AiShareDialogContentMaterial(
    result: AiShareResult?,
    generating: Boolean,
    error: String?,
    markdownPreview: String?,
    settings: AiShareSettings,
    onSettingsChange: (AiShareSettings) -> Unit,
    settingsExpanded: Boolean,
    onSettingsExpandedChange: (Boolean) -> Unit,
    canIncludeUser: Boolean,
    exportLabel: String,
    exportEnabled: Boolean,
    shareEnabled: Boolean,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .stableStatusBarsPadding()
            .stableNavigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.ai_share_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.ai_close),
                )
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
        ) {
            AiSharePreview(
                result = result,
                generating = generating,
                error = error,
                markdown = markdownPreview,
                onRetry = onRetry,
                background = MaterialTheme.colorScheme.surfaceBright,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Surface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            tonalElevation = 3.dp,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 按钮区在上、导出设置区在下；底部安全区由外层 stableNavigationBarsPadding 保证，按钮不会被遮挡。
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = onExport,
                        modifier = Modifier.weight(1f),
                        enabled = exportEnabled,
                    ) {
                        Text(exportLabel)
                    }
                    Button(
                        onClick = onShare,
                        modifier = Modifier.weight(1f),
                        enabled = shareEnabled,
                    ) {
                        Text(stringResource(R.string.ai_share_share))
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .squircleClip(12.dp)
                        .clickable { onSettingsExpandedChange(!settingsExpanded) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.ai_share_settings),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = AiShareSettingsSummary(settings),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        imageVector = if (settingsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = stringResource(
                            if (settingsExpanded) R.string.ai_question_collapse else R.string.ai_question_expand,
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RevealAnimatedVisibility(
                    visible = settingsExpanded,
                    enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(160)),
                    exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(120)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AiShareSettingGroupMaterial(stringResource(R.string.ai_share_settings_scope)) {
                            AiShareCapsuleMaterial(
                                options = listOf(
                                    AiShareScope.CURRENT_MESSAGE to R.string.ai_share_scope_current,
                                    AiShareScope.WHOLE_CONVERSATION to R.string.ai_share_scope_whole,
                                ),
                                selected = settings.scope,
                                onSelect = { onSettingsChange(settings.copy(scope = it)) },
                            )
                        }
                        AiShareSettingGroupMaterial(stringResource(R.string.ai_share_settings_format)) {
                            AiShareCapsuleMaterial(
                                options = listOf(
                                    AiShareFormat.IMAGE to R.string.ai_share_format_image,
                                    AiShareFormat.MARKDOWN to R.string.ai_share_format_markdown,
                                ),
                                selected = settings.format,
                                onSelect = { onSettingsChange(settings.copy(format = it)) },
                            )
                        }
                        if (settings.format == AiShareFormat.IMAGE) {
                            AiShareSettingGroupMaterial(stringResource(R.string.ai_share_settings_theme)) {
                                AiShareCapsuleMaterial(
                                    options = listOf(
                                        false to R.string.ai_share_style_light,
                                        true to R.string.ai_share_style_dark,
                                    ),
                                    selected = settings.darkTheme,
                                    onSelect = { onSettingsChange(settings.copy(darkTheme = it)) },
                                )
                            }
                        }
                        AiShareSwitchRowMaterial(
                            label = stringResource(R.string.ai_share_include_question),
                            checked = settings.includeUser && canIncludeUser,
                            enabled = canIncludeUser,
                            onCheckedChange = { onSettingsChange(settings.copy(includeUser = it)) },
                        )
                        AiShareSwitchRowMaterial(
                            label = stringResource(R.string.ai_share_include_thinking_tools),
                            checked = settings.includeThinkingTools,
                            enabled = true,
                            onCheckedChange = { onSettingsChange(settings.copy(includeThinkingTools = it)) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AiShareSettingGroupMaterial(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        content()
    }
}

@Composable
private fun AiShareSwitchRowMaterial(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            },
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}

@Composable
private fun <T> AiShareCapsuleMaterial(
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, labelRes) ->
            val isSelected = selected == value
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    )
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton,
                        onClick = { onSelect(value) },
                    )
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(labelRes),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AiShareDialogContentMiuix(
    result: AiShareResult?,
    generating: Boolean,
    error: String?,
    markdownPreview: String?,
    settings: AiShareSettings,
    onSettingsChange: (AiShareSettings) -> Unit,
    settingsExpanded: Boolean,
    onSettingsExpandedChange: (Boolean) -> Unit,
    canIncludeUser: Boolean,
    exportLabel: String,
    exportEnabled: Boolean,
    shareEnabled: Boolean,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface)
            .stableStatusBarsPadding()
            .stableNavigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiuixText(
                text = stringResource(R.string.ai_share_title),
                style = MiuixTheme.textStyles.title4,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            MiuixIconButton(onClick = onDismiss) {
                MiuixIcon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.ai_close),
                    tint = MiuixTheme.colorScheme.onSurface,
                )
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
        ) {
            AiSharePreview(
                result = result,
                generating = generating,
                error = error,
                markdown = markdownPreview,
                onRetry = onRetry,
                background = MiuixTheme.colorScheme.surfaceContainerHigh,
                contentColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    MiuixTheme.colorScheme.surface,
                    RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 按钮区在上、导出设置区在下；底部安全区由外层 stableNavigationBarsPadding 保证，按钮不会被遮挡。
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MiuixButton(
                    onClick = onExport,
                    modifier = Modifier.weight(1f),
                    enabled = exportEnabled,
                    colors = MiuixButtonDefaults.buttonColors(),
                ) {
                    MiuixText(exportLabel)
                }
                MiuixButton(
                    onClick = onShare,
                    modifier = Modifier.weight(1f),
                    enabled = shareEnabled,
                    colors = MiuixButtonDefaults.buttonColorsPrimary(),
                ) {
                    MiuixText(stringResource(R.string.ai_share_share))
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .squircleClip(12.dp)
                    .clickable { onSettingsExpandedChange(!settingsExpanded) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    MiuixText(
                        text = stringResource(R.string.ai_share_settings),
                        style = MiuixTheme.textStyles.title4,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    MiuixText(
                        text = AiShareSettingsSummary(settings),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                MiuixIcon(
                    imageVector = if (settingsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(
                        if (settingsExpanded) R.string.ai_question_collapse else R.string.ai_question_expand,
                    ),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            RevealAnimatedVisibility(
                visible = settingsExpanded,
                enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(160)),
                exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(120)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AiShareSettingGroupMiuix(stringResource(R.string.ai_share_settings_scope)) {
                        AiShareCapsuleMiuix(
                            options = listOf(
                                AiShareScope.CURRENT_MESSAGE to R.string.ai_share_scope_current,
                                AiShareScope.WHOLE_CONVERSATION to R.string.ai_share_scope_whole,
                            ),
                            selected = settings.scope,
                            onSelect = { onSettingsChange(settings.copy(scope = it)) },
                        )
                    }
                    AiShareSettingGroupMiuix(stringResource(R.string.ai_share_settings_format)) {
                        AiShareCapsuleMiuix(
                            options = listOf(
                                AiShareFormat.IMAGE to R.string.ai_share_format_image,
                                AiShareFormat.MARKDOWN to R.string.ai_share_format_markdown,
                            ),
                            selected = settings.format,
                            onSelect = { onSettingsChange(settings.copy(format = it)) },
                        )
                    }
                    if (settings.format == AiShareFormat.IMAGE) {
                        AiShareSettingGroupMiuix(stringResource(R.string.ai_share_settings_theme)) {
                            AiShareCapsuleMiuix(
                                options = listOf(
                                    false to R.string.ai_share_style_light,
                                    true to R.string.ai_share_style_dark,
                                ),
                                selected = settings.darkTheme,
                                onSelect = { onSettingsChange(settings.copy(darkTheme = it)) },
                            )
                        }
                    }
                    AiShareSwitchRowMiuix(
                        label = stringResource(R.string.ai_share_include_question),
                        checked = settings.includeUser && canIncludeUser,
                        enabled = canIncludeUser,
                        onCheckedChange = { onSettingsChange(settings.copy(includeUser = it)) },
                    )
                    AiShareSwitchRowMiuix(
                        label = stringResource(R.string.ai_share_include_thinking_tools),
                        checked = settings.includeThinkingTools,
                        enabled = true,
                        onCheckedChange = { onSettingsChange(settings.copy(includeThinkingTools = it)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AiShareSettingGroupMiuix(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MiuixText(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        content()
    }
}

@Composable
private fun AiShareSwitchRowMiuix(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MiuixText(
            text = label,
            style = MiuixTheme.textStyles.body1,
            color = if (enabled) {
                MiuixTheme.colorScheme.onSurface
            } else {
                MiuixTheme.colorScheme.onSurfaceVariantSummary
            },
            modifier = Modifier.weight(1f),
        )
        MiuixSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}

@Composable
private fun <T> AiShareCapsuleMiuix(
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, labelRes) ->
            val isSelected = selected == value
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MiuixTheme.colorScheme.primary else Color.Transparent,
                    )
                    .selectable(
                        selected = isSelected,
                        role = Role.RadioButton,
                        onClick = { onSelect(value) },
                    )
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                MiuixText(
                    text = stringResource(labelRes),
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (isSelected) {
                        MiuixTheme.colorScheme.onPrimary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AiSharePreview(
    result: AiShareResult?,
    generating: Boolean,
    error: String?,
    markdown: String?,
    onRetry: () -> Unit,
    background: Color,
    contentColor: Color,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .squircleBackground(background, 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            markdown != null -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
            ) {
                SelectionContainer {
                    Text(
                        text = markdown,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = contentColor,
                    )
                }
            }

            generating -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
                Text(
                    text = stringResource(R.string.ai_share_generating),
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor,
                )
            }

            error != null -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor,
                )
                TextButton(onClick = onRetry) {
                    Text(stringResource(R.string.ai_share_retry))
                }
            }

            result != null -> AiSharePager(result)
            else -> Text(
                text = stringResource(R.string.ai_share_failed),
                style = MaterialTheme.typography.bodySmall,
                color = contentColor,
            )
        }
    }
}

@Composable
private fun AiSharePager(result: AiShareResult) {
    val pagerState = rememberPagerState(pageCount = { result.files.size })
    Box(modifier = Modifier.fillMaxSize()) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            AiSharePreviewPage(result.files[page])
        }
        if (result.files.size > 1) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp),
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.58f),
            ) {
                Text(
                    text = stringResource(
                        R.string.ai_share_page,
                        pagerState.currentPage + 1,
                        result.files.size,
                    ),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun AiSharePreviewPage(file: File) {
    // 注意：不要在这里手动 recycle() 预览位图，交给 GC 回收。
    // 切回已渲染过的设置（例如打开再关闭「包含思考 / 工具过程」）时会命中 renderCache，
    // result 从旧结果直接换成缓存结果，file 变了但本节点会被复用：新图解码完成前
    // produceState 仍持有旧位图并继续绘制，此时回收旧位图会让下一帧绘制抛出
    // “Canvas: trying to use a recycled bitmap” 崩溃（退出/切页瞬间同理）。
    // produceState 换 key 时会保留旧值直到新值写入，因此切换设置期间旧预览保持显示，不闪烁。
    val bitmap by produceState<Bitmap?>(initialValue = null, file) {
        value = withContext(Dispatchers.IO) { decodeShareBitmap(file) }
    }
    val image = bitmap
    if (image == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp))
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = stringResource(R.string.ai_share_title),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(image.width.toFloat() / image.height.toFloat()),
                contentScale = ContentScale.FillWidth,
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

// 预览解码保留现有宽度侧 2× 采样，不降低预览清晰度；单页成品高度上限 7200px、Pager 默认不预保留
// 离屏页，超长会话多页预览的峰值内存偏高属已知取舍。此处未再加高度侧像素预算约束，避免把长图压糊。
private fun decodeShareBitmap(file: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > 1080) sample *= 2
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return runCatching { BitmapFactory.decodeFile(file.absolutePath, options) }.getOrNull()
}

/** 导出分享图到相册的实现与结果枚举；仅由“导出”按钮触发，不再有独立的保存入口。 */
private enum class AiShareExportOutcome {
    Saved,
    PermissionDenied,
    Failed,
}

private suspend fun exportAiShareImages(context: Context, files: List<File>): AiShareExportOutcome =
    withContext(Dispatchers.IO) {
        if (files.isEmpty()) return@withContext AiShareExportOutcome.Failed
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                if (!exportViaMediaStore(context, files)) {
                    return@withContext AiShareExportOutcome.Failed
                }
            } else {
                if (ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    return@withContext AiShareExportOutcome.PermissionDenied
                }
                if (!exportViaPicturesDir(context, files)) {
                    return@withContext AiShareExportOutcome.Failed
                }
            }
            AiShareExportOutcome.Saved
        }.getOrElse { AiShareExportOutcome.Failed }
    }

private fun exportViaMediaStore(context: Context, files: List<File>): Boolean {
    val resolver = context.contentResolver
    // 本轮本次已插入的 uri（含已 finalize 的）：中途任一环节失败时逐条回滚，避免相册残留前序半成品。
    val insertedUris = mutableListOf<Uri>()
    return try {
        files.forEach { file ->
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Images.Media.MIME_TYPE, SHARE_IMAGE_MIME)
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/TsukiSU",
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: run {
                    rollbackMediaStoreUris(resolver, insertedUris)
                    return false
                }
            insertedUris += uri
            val opened = resolver.openOutputStream(uri)
                ?: throw IllegalStateException("Cannot open output stream for $uri")
            opened.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        true
    } catch (t: Throwable) {
        rollbackMediaStoreUris(resolver, insertedUris)
        false
    }
}

/** 回滚本轮已插入 MediaStore 的条目；单条删除失败不阻断其余条目清理。 */
private fun rollbackMediaStoreUris(resolver: ContentResolver, uris: List<Uri>) {
    uris.forEach { uri -> runCatching { resolver.delete(uri, null, null) } }
}

private fun exportViaPicturesDir(context: Context, files: List<File>): Boolean {
    @Suppress("DEPRECATION")
    val target = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
        "TsukiSU",
    )
    if (!target.exists() && !target.mkdirs()) return false
    files.forEach { file ->
        val destination = File(target, file.name)
        try {
            FileOutputStream(destination).use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
        } catch (t: Throwable) {
            // 中途失败回滚半成品：删掉已写出的损坏/半截文件，避免公共目录残留。
            runCatching { destination.delete() }
            return false
        }
        MediaScannerConnection.scanFile(
            context,
            arrayOf(destination.absolutePath),
            arrayOf(SHARE_IMAGE_MIME),
            null,
        )
    }
    return true
}