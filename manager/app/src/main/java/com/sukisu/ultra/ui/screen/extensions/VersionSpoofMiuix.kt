package com.sukisu.ultra.ui.screen.extensions

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import com.sukisu.ultra.ui.component.miuix.TopAppBar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ai.api.UiSemanticColors
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.blur.layerBackdrop


import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles

/**
 * TsukiSU 版本信息自定义（Miuix 皮肤）。
 *
 * 版式与 CPU 伪装页统一：卡片水平 12dp、卡片内边距 16dp；区块标题 18sp 中性色，
 * 正文 14sp，字段说明 13sp 次要色；「保存」是整宽主色实底按钮，「恢复内核编译值」是次级文字按钮。
 * miuix 的 preference 一律把水平内边距归零，好让开关 / 勾选行和正文共用同一条左边线。
 */
@Composable
internal fun VersionSpoofMiuix(s: VersionSpoofState, a: VersionSpoofActions, version: String, uapi: String) {
    val scroll = MiuixScrollBehavior()
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur)
    val blurActive = backdrop != null
    val barColor = if (blurActive || hasCustomBackground) Color.Transparent else MiuixTheme.colorScheme.surface
    AppScaffold(topBar = {
        BlurredBar(backdrop) {
            TopAppBar(
                title = customText(CustomTextKey.EXTENSION_VERSION_SPOOF),
                color = barColor,
                navigationIcon = {
                    IconButton(onClick = a.onBack) {
                        val layoutDirection = LocalLayoutDirection.current
                        Icon(
                            modifier = Modifier.graphicsLayer {
                                if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
                            },
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onBackground,
                        )
                    }
                },
                scrollBehavior = scroll,
            )
        }
    }) { padding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            Column(
                Modifier
                    .fillMaxSize()
                    .nestedScroll(scroll.nestedScrollConnection)
                    .verticalScroll(rememberScrollState())
                    .imePadding()
                    .padding(padding)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (s.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                MiuixVersionSection(R.string.version_spoof_section_info) {
                    Text(
                        text = stringResource(R.string.version_spoof_warning),
                        color = MiuixTheme.colorScheme.error,
                        style = textStyles.body2,
                    )
                    Text(
                        text = stringResource(R.string.version_spoof_compiled_target, version, uapi),
                        style = textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                MiuixVersionSection(R.string.version_spoof_section_fields) {
                    MiuixVersionField(
                        s.version, a.onVersion, R.string.version_spoof_code, s.originalVersion,
                        !s.busy && s.loaded, !validVersionNumber(s.version),
                    )
                    MiuixVersionField(
                        s.full, a.onFull, R.string.version_spoof_full, s.originalFull,
                        !s.busy && s.loaded,
                        s.full.toByteArray(Charsets.UTF_8).size > 254 || '\u0000' in s.full,
                    )
                    MiuixVersionField(
                        s.uapi, a.onUapi, R.string.version_spoof_uapi, s.originalUapi,
                        !s.busy && s.loaded, !validVersionNumber(s.uapi),
                    )
                    Text(
                        text = stringResource(R.string.version_spoof_hint),
                        style = textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    CheckboxPreference(
                        title = stringResource(R.string.version_spoof_ack),
                        checked = s.acknowledged,
                        onCheckedChange = a.onAcknowledge,
                        enabled = !s.busy,
                        // 水平内边距归零：勾选框与下面的按钮、上面的输入框对齐到同一条左边线。
                        insideMargin = PaddingValues(horizontal = 0.dp, vertical = 8.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = a.onSave,
                        enabled = s.canSave,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        cornerRadius = 16.dp,
                    ) {
                        Text(stringResource(R.string.susfs_save))
                    }
                    val feedback = s.error ?: stringResource(R.string.version_spoof_success).takeIf { s.success }
                    if (feedback != null) {
                        VersionFeedbackMiuix(success = s.error == null, message = feedback)
                    }
                    TextButton(
                        text = stringResource(R.string.version_spoof_reset),
                        onClick = a.onReset,
                        enabled = !s.busy && !s.warningBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                    )
                }
                MiuixVersionSection(R.string.version_spoof_section_recovery) {
                    SwitchPreference(
                        title = stringResource(R.string.version_spoof_hide_warning),
                        summary = stringResource(R.string.version_spoof_hide_warning_summary),
                        checked = s.hideWarning,
                        onCheckedChange = a.onHideWarning,
                        enabled = !s.busy && !s.warningBusy,
                        insideMargin = PaddingValues(horizontal = 0.dp, vertical = 8.dp),
                    )
                    SelectionContainer {
                        Text(
                            text = stringResource(R.string.version_spoof_recovery),
                            style = textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                if (!s.loaded && !s.busy) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(text = stringResource(R.string.refresh), onClick = a.onReload)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

/**
 * 保存结果提示：贴着卡片内容区的圆角色块，不再套一层卡片
 * （卡片里再嵌卡片会把 16dp 的内边距叠成 32dp，整行文字比按钮窄一截）。
 */
@Composable
private fun VersionFeedbackMiuix(success: Boolean, message: String) {
    val container = if (success) {
        if (isInDarkTheme()) UiSemanticColors.SuccessContainerDark else UiSemanticColors.SuccessContainerLight
    } else {
        MiuixTheme.colorScheme.errorContainer
    }
    val content = if (success) {
        if (isInDarkTheme()) UiSemanticColors.OnSuccessContainerDark else UiSemanticColors.OnSuccessContainerLight
    } else {
        MiuixTheme.colorScheme.error
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(container)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = if (success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = content,
        )
        Text(
            text = message,
            modifier = Modifier.weight(1f),
            style = textStyles.body2,
            color = content,
        )
    }
}

/** 区块卡片：标题 18sp 中性色 + 16dp 内边距 + 12dp 内部节奏，与 CPU 伪装页同一套口径。 */
@Composable
private fun MiuixVersionSection(title: Int, content: @Composable ColumnScope.() -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(title),
                style = textStyles.title4,
                color = MiuixTheme.colorScheme.onSurface,
            )
            content()
        }
    }
}

/** 一个版本字段：输入框 + 其下 13sp 的「内核编译时的原始值」，两级之间只留 6dp。 */
@Composable
private fun MiuixVersionField(value: String, change: (String) -> Unit, label: Int, original: String, enabled: Boolean, invalid: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TextField(
            value = value,
            onValueChange = change,
            label = stringResource(label),
            enabled = enabled,
            singleLine = true,
            // 与 Material 皮肤的 isError 对齐：非法输入时边框与原数值说明改成错误色。
            colors = if (invalid) {
                TextFieldDefaults.textFieldColors(borderColor = MiuixTheme.colorScheme.error)
            } else {
                TextFieldDefaults.textFieldColors()
            },
            modifier = Modifier.fillMaxWidth(),
        )
        SelectionContainer {
            Text(
                text = stringResource(R.string.version_spoof_original_value, original),
                style = textStyles.footnote1,
                color = if (invalid) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}