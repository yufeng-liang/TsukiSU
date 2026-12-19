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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.Text as MiuixText


import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.io.FileOutputStream

/** 分享图的保存结果，用来决定提示文案。 */
private enum class AiShareSaveOutcome {
    Saved,
    PermissionDenied,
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
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val canIncludeQuestion = !userPrompt.isNullOrBlank()
    var includeUser by rememberSaveable { mutableStateOf(false) }
    var dark by rememberSaveable { mutableStateOf(false) }
    var result by remember { mutableStateOf<AiShareResult?>(null) }
    var generating by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var renderGeneration by remember { mutableIntStateOf(0) }
    // 本次渲染产物目录：重绘 / 关闭弹窗时删除，避免旧目录残留到 24h TTL。
    val latestOutputDir = remember { mutableStateOf<File?>(null) }

    DisposableEffect(Unit) {
        onDispose { cleanupAiShareOutputDir(latestOutputDir.value) }
    }

    LaunchedEffect(includeUser, dark, attempt) {
        val generation = ++renderGeneration
        generating = true
        error = null
        status = null
        result = null
        // 切换提问开关 / 深浅色 / 重试前，先删掉上一次渲染的产物目录。
        cleanupAiShareOutputDir(latestOutputDir.value)
        val rendered = runCatching {
            withContext(Dispatchers.Default) {
                val output = newAiShareOutputDir(context)
                latestOutputDir.value = output
                cleanupAiShareCache(context)
                renderAiShareImages(
                    context = context,
                    assistant = assistant,
                    title = title,
                    user = userPrompt,
                    includeUser = includeUser && canIncludeQuestion,
                    dark = dark,
                    outputRoot = output,
                )
            }
        }
        if (generation != renderGeneration) return@LaunchedEffect
        rendered.onSuccess { result = it }
        rendered.onFailure { error = it.message ?: context.getString(R.string.ai_share_failed) }
        generating = false
    }

    fun saveNow() {
        val files = result?.files ?: return
        scope.launch {
            status = null
            val outcome = withContext(Dispatchers.IO) { saveAiShareImages(context, files) }
            status = when (outcome) {
                AiShareSaveOutcome.Saved -> context.getString(R.string.ai_share_saved)
                AiShareSaveOutcome.PermissionDenied -> context.getString(R.string.ai_share_permission_denied)
                AiShareSaveOutcome.Failed -> context.getString(R.string.ai_share_save_failed)
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            saveNow()
        } else {
            status = context.getString(R.string.ai_share_permission_denied)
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
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "image/png"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(
                Intent.createChooser(intent, context.getString(R.string.ai_share_share)),
            )
        }.onFailure {
            status = context.getString(R.string.ai_share_failed)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        if (miuix) {
            AiShareDialogContentMiuix(
                result = result,
                generating = generating,
                error = error,
                includeUser = includeUser,
                canIncludeQuestion = canIncludeQuestion,
                onIncludeUserChange = { includeUser = it },
                dark = dark,
                onDarkChange = { dark = it },
                status = status,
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
                onIncludeUserChange = { includeUser = it },
                dark = dark,
                onDarkChange = { dark = it },
                status = status,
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
    status: String?,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.ai_close),
                )
            }
            Text(
                text = stringResource(R.string.ai_share_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !dark,
                        onClick = { onDarkChange(false) },
                        label = { Text(stringResource(R.string.ai_share_style_light)) },
                        enabled = !generating,
                    )
                    FilterChip(
                        selected = dark,
                        onClick = { onDarkChange(true) },
                        label = { Text(stringResource(R.string.ai_share_style_dark)) },
                        enabled = !generating,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onSave,
                        modifier = Modifier.weight(1f),
                        enabled = result != null && !generating,
                    ) {
                        Text(stringResource(R.string.ai_share_save))
                    }
                    Button(
                        onClick = onShare,
                        modifier = Modifier.weight(1f),
                        enabled = result != null && !generating,
                    ) {
                        Text(stringResource(R.string.ai_share_share))
                    }
                }
                if (status != null) {
                    Text(
                        text = status,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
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
    status: String?,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiuixIconButton(onClick = onDismiss) {
                MiuixIcon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.ai_close),
                    tint = MiuixTheme.colorScheme.onSurface,
                )
            }
            MiuixText(
                text = stringResource(R.string.ai_share_title),
                style = MiuixTheme.textStyles.title4,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiuixButton(
                    onClick = { onDarkChange(false) },
                    modifier = Modifier.weight(1f),
                    enabled = !generating,
                    colors = if (!dark) {
                        MiuixButtonDefaults.buttonColorsPrimary()
                    } else {
                        MiuixButtonDefaults.buttonColors()
                    },
                ) {
                    MiuixText(stringResource(R.string.ai_share_style_light))
                }
                MiuixButton(
                    onClick = { onDarkChange(true) },
                    modifier = Modifier.weight(1f),
                    enabled = !generating,
                    colors = if (dark) {
                        MiuixButtonDefaults.buttonColorsPrimary()
                    } else {
                        MiuixButtonDefaults.buttonColors()
                    },
                ) {
                    MiuixText(stringResource(R.string.ai_share_style_dark))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MiuixButton(
                    onClick = onSave,
                    modifier = Modifier.weight(1f),
                    enabled = result != null && !generating,
                    colors = MiuixButtonDefaults.buttonColorsPrimary(),
                ) {
                    MiuixText(stringResource(R.string.ai_share_save))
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
            if (status != null) {
                MiuixText(
                    text = status,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.primary,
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
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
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
            arrayOf("image/png"),
            null,
        )
    }
    return true
}
