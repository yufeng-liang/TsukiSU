package com.sukisu.ultra.ai
import com.sukisu.ultra.R

import android.Manifest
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.edit
import com.sukisu.ultra.ui.theme.isInDarkTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.Text as MiuixText


import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.io.FileOutputStream
import com.sukisu.ultra.ui.util.stableStatusBarsPadding
import com.sukisu.ultra.ui.util.stableNavigationBarsPadding

/** 分享图片弹窗上次使用的设置（是否包含提问、渲染主题），下次打开直接沿用。 */
internal object AiSharePrefs {
    private const val PREFS = "ai_assistant"
    private const val KEY_INCLUDE_USER = "share_include_user"
    private const val KEY_DARK_THEME = "share_dark_theme"

    fun includeUser(context: Context): Boolean =
        prefs(context).getBoolean(KEY_INCLUDE_USER, false)

    fun setIncludeUser(context: Context, value: Boolean) {
        prefs(context).edit { putBoolean(KEY_INCLUDE_USER, value) }
    }

    fun darkTheme(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DARK_THEME, false)

    fun setDarkTheme(context: Context, value: Boolean) {
        prefs(context).edit { putBoolean(KEY_DARK_THEME, value) }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** 分享图导出的 MIME：与 AiShareImage 里的 .webp 产物保持一致。 */
private const val SHARE_IMAGE_MIME = "image/webp"

/** 分享图的保存结果，用来决定提示文案。 */
private enum class AiShareSaveOutcome {
    Saved,
    PermissionDenied,
    Failed,
}

/** 「存入相册」按钮内的状态：结果直接替换按钮文字，不再在下方追加一行导致底部高度跳动。 */
private enum class AiShareSaveButtonState {
    Idle,
    Saving,
    Saved,
    Failed,
}

/**
 * 消息分享图：全屏预览 + 包含提问开关 + 浅/深样式 + 保存/分享。
 *
 * 图片由 [renderAiShareImages] 在后台线程渲染；切换开关或样式时自动重绘。
 */
@Composable
internal fun AiShareDialog(
    assistant: String,
    title: String,
    userPrompt: String?,
    miuix: Boolean,
    onDismiss: () -> Unit,
    userImages: List<AiImage> = emptyList(),
    userFiles: List<AiFileAttachment> = emptyList(),
    assistantImages: List<String> = emptyList(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val canIncludeQuestion = !userPrompt.isNullOrBlank() || userImages.isNotEmpty() || userFiles.isNotEmpty()
    // 上次用过的分享图设置会记住，下次打开直接沿用，不用再切一遍。
    var includeUser by rememberSaveable { mutableStateOf(AiSharePrefs.includeUser(context)) }
    var dark by rememberSaveable { mutableStateOf(AiSharePrefs.darkTheme(context)) }
    var result by remember { mutableStateOf<AiShareResult?>(null) }
    var generating by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var saveState by remember { mutableStateOf(AiShareSaveButtonState.Idle) }
    var attempt by remember { mutableIntStateOf(0) }
    var renderGeneration by remember { mutableIntStateOf(0) }
    // 本次渲染产物目录：重绘 / 关闭弹窗时删除，避免旧目录残留到 24h TTL。
    val latestOutputDir = remember { mutableStateOf<File?>(null) }
    // 24h 过期缓存目录只需在弹窗打开时扫一次，切深浅色/开关不必每次重扫。
    val cacheCleaned = remember { AtomicBoolean(false) }

    DisposableEffect(Unit) {
        onDispose { cleanupAiShareOutputDir(latestOutputDir.value) }
    }

    LaunchedEffect(includeUser, dark, attempt) {
        val generation = ++renderGeneration
        generating = true
        error = null
        saveState = AiShareSaveButtonState.Idle
        result = null
        // 切换提问开关 / 深浅色 / 重试前，先清掉上一次渲染产物：
        // 只有本次渲染成功才保留目录，取消/失败都在 finally 里自我清理，
        // 避免快速切换时旧任务写出的目录被新任务覆盖丢失引用。
        cleanupAiShareOutputDir(latestOutputDir.value)
        latestOutputDir.value = null
        val output = newAiShareOutputDir(context)
        latestOutputDir.value = output
        var keepOutput = false
        try {
            val rendered = withContext(Dispatchers.Default) {
                if (cacheCleaned.compareAndSet(false, true)) cleanupAiShareCache(context)
                val job = coroutineContext[Job]
                renderAiShareImages(
                    context = context,
                    assistant = assistant,
                    title = title,
                    user = userPrompt,
                    includeUser = includeUser && canIncludeQuestion,
                    dark = dark,
                    outputRoot = output,
                    userImages = userImages,
                    userFiles = userFiles,
                    assistantImages = assistantImages,
                    isCancelled = { job?.isActive == false },
                )
            }
            if (generation == renderGeneration) {
                result = rendered
                keepOutput = true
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
                if (latestOutputDir.value == output) latestOutputDir.value = null
            }
            if (generation == renderGeneration) generating = false
        }
    }

    fun saveNow() {
        val files = result?.files ?: return
        if (saveState == AiShareSaveButtonState.Saving) return
        saveState = AiShareSaveButtonState.Saving
        scope.launch {
            val outcome = withContext(Dispatchers.IO) { saveAiShareImages(context, files) }
            saveState = when (outcome) {
                AiShareSaveOutcome.Saved -> AiShareSaveButtonState.Saved
                AiShareSaveOutcome.PermissionDenied,
                AiShareSaveOutcome.Failed,
                -> AiShareSaveButtonState.Failed
            }
            if (outcome == AiShareSaveOutcome.PermissionDenied) {
                Toast.makeText(
                    context,
                    context.getString(R.string.ai_share_permission_denied),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            saveNow()
        } else {
            saveState = AiShareSaveButtonState.Failed
            Toast.makeText(
                context,
                context.getString(R.string.ai_share_permission_denied),
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    fun requestSave() {
        if (Build.VERSION.SDK_INT <= 28 &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            saveNow()
        }
    }

    fun shareNow() {
        val files = result?.files ?: return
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
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = SHARE_IMAGE_MIME
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(
                Intent.createChooser(intent, context.getString(R.string.ai_share_share)),
            )
        }.onFailure {
            Toast.makeText(
                context,
                context.getString(R.string.ai_share_failed),
                Toast.LENGTH_LONG,
            ).show()
        }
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
                includeUser = includeUser,
                canIncludeQuestion = canIncludeQuestion,
                onIncludeUserChange = {
                    includeUser = it
                    AiSharePrefs.setIncludeUser(context, it)
                },
                dark = dark,
                onDarkChange = {
                    dark = it
                    AiSharePrefs.setDarkTheme(context, it)
                },
                saveState = saveState,
                onDismiss = onDismiss,
                onRetry = { attempt++ },
                onSave = ::requestSave,
                onShare = ::shareNow,
            )
        } else {
            AiShareDialogContentMaterial(
                result = result,
                generating = generating,
                error = error,
                includeUser = includeUser,
                canIncludeQuestion = canIncludeQuestion,
                onIncludeUserChange = {
                    includeUser = it
                    AiSharePrefs.setIncludeUser(context, it)
                },
                dark = dark,
                onDarkChange = {
                    dark = it
                    AiSharePrefs.setDarkTheme(context, it)
                },
                saveState = saveState,
                onDismiss = onDismiss,
                onRetry = { attempt++ },
                onSave = ::requestSave,
                onShare = ::shareNow,
            )
        }
    }
}

@Composable
private fun AiShareDialogContentMaterial(
    result: AiShareResult?,
    generating: Boolean,
    error: String?,
    includeUser: Boolean,
    canIncludeQuestion: Boolean,
    onIncludeUserChange: (Boolean) -> Unit,
    dark: Boolean,
    onDarkChange: (Boolean) -> Unit,
    saveState: AiShareSaveButtonState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onSave: () -> Unit,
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
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (canIncludeQuestion) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.ai_share_include_question),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = stringResource(R.string.ai_share_include_question_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = includeUser,
                            onCheckedChange = onIncludeUserChange,
                            enabled = !generating,
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.ai_share_render_theme),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    AiShareThemeCapsuleMaterial(
                        dark = dark,
                        enabled = !generating,
                        onDarkChange = onDarkChange,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val saveEnabled = result != null && !generating && saveState != AiShareSaveButtonState.Saving
                    OutlinedButton(
                        onClick = onSave,
                        modifier = Modifier.weight(1f),
                        enabled = saveEnabled,
                    ) {
                        Text(
                            when (saveState) {
                                AiShareSaveButtonState.Idle -> stringResource(R.string.ai_share_save)
                                AiShareSaveButtonState.Saving -> stringResource(R.string.ai_share_saving)
                                AiShareSaveButtonState.Saved -> stringResource(R.string.ai_share_saved)
                                AiShareSaveButtonState.Failed -> stringResource(R.string.ai_share_save_failed)
                            },
                        )
                    }
                    Button(
                        onClick = onShare,
                        modifier = Modifier.weight(1f),
                        enabled = result != null && !generating,
                    ) {
                        Text(stringResource(R.string.ai_share_share))
                    }
                }
            }
        }
    }
}

@Composable
private fun AiShareThemeCapsuleMaterial(
    dark: Boolean,
    enabled: Boolean,
    onDarkChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(false to R.string.ai_share_style_light, true to R.string.ai_share_style_dark)
            .forEach { (optionDark, labelRes) ->
                val selected = dark == optionDark
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        )
                        .selectable(
                            selected = selected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onDarkChange(optionDark) },
                        )
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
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
    includeUser: Boolean,
    canIncludeQuestion: Boolean,
    onIncludeUserChange: (Boolean) -> Unit,
    dark: Boolean,
    onDarkChange: (Boolean) -> Unit,
    saveState: AiShareSaveButtonState,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onSave: () -> Unit,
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
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (canIncludeQuestion) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        MiuixText(
                            text = stringResource(R.string.ai_share_include_question),
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        MiuixText(
                            text = stringResource(R.string.ai_share_include_question_summary),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    MiuixSwitch(
                        checked = includeUser,
                        onCheckedChange = onIncludeUserChange,
                        enabled = !generating,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiuixText(
                    text = stringResource(R.string.ai_share_render_theme),
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                AiShareThemeCapsuleMiuix(
                    dark = dark,
                    enabled = !generating,
                    onDarkChange = onDarkChange,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val saveEnabled = result != null && !generating && saveState != AiShareSaveButtonState.Saving
                MiuixButton(
                    onClick = onSave,
                    modifier = Modifier.weight(1f),
                    enabled = saveEnabled,
                    colors = MiuixButtonDefaults.buttonColorsPrimary(),
                ) {
                    MiuixText(
                        when (saveState) {
                            AiShareSaveButtonState.Idle -> stringResource(R.string.ai_share_save)
                            AiShareSaveButtonState.Saving -> stringResource(R.string.ai_share_saving)
                            AiShareSaveButtonState.Saved -> stringResource(R.string.ai_share_saved)
                            AiShareSaveButtonState.Failed -> stringResource(R.string.ai_share_save_failed)
                        },
                    )
                }
                MiuixButton(
                    onClick = onShare,
                    modifier = Modifier.weight(1f),
                    enabled = result != null && !generating,
                    colors = MiuixButtonDefaults.buttonColorsPrimary(),
                ) {
                    MiuixText(stringResource(R.string.ai_share_share))
                }
            }
        }
    }
}

@Composable
private fun AiShareThemeCapsuleMiuix(
    dark: Boolean,
    enabled: Boolean,
    onDarkChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(false to R.string.ai_share_style_light, true to R.string.ai_share_style_dark)
            .forEach { (optionDark, labelRes) ->
                val selected = dark == optionDark
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (selected) MiuixTheme.colorScheme.primary else Color.Transparent,
                        )
                        .selectable(
                            selected = selected,
                            enabled = enabled,
                            role = Role.RadioButton,
                            onClick = { onDarkChange(optionDark) },
                        )
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    MiuixText(
                        text = stringResource(labelRes),
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (selected) {
                            MiuixTheme.colorScheme.onPrimary
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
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
    onRetry: () -> Unit,
    background: Color,
    contentColor: Color,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background, RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center,
    ) {
        when {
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
    val bitmapState = produceState<Bitmap?>(initialValue = null, file) {
        value = withContext(Dispatchers.IO) { decodeShareBitmap(file) }
    }
    val bitmap by bitmapState
    DisposableEffect(file) {
        onDispose { bitmapState.value?.recycle() }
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

private suspend fun saveAiShareImages(context: Context, files: List<File>): AiShareSaveOutcome =
    withContext(Dispatchers.IO) {
        if (files.isEmpty()) return@withContext AiShareSaveOutcome.Failed
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) {
                if (!saveViaMediaStore(context, files)) {
                    return@withContext AiShareSaveOutcome.Failed
                }
            } else {
                if (ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    return@withContext AiShareSaveOutcome.PermissionDenied
                }
                if (!saveViaPicturesDir(context, files)) {
                    return@withContext AiShareSaveOutcome.Failed
                }
            }
            AiShareSaveOutcome.Saved
        }.getOrElse { AiShareSaveOutcome.Failed }
    }

private fun saveViaMediaStore(context: Context, files: List<File>): Boolean {
    val resolver = context.contentResolver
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
            ?: return false
        try {
        val opened = resolver.openOutputStream(uri)
        if (opened == null) {
            runCatching { resolver.delete(uri, null, null) }
            return false
        }
            opened.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            return false
        }
    }
    return true
}

private fun saveViaPicturesDir(context: Context, files: List<File>): Boolean {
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
