package com.sukisu.ultra.ui.screen.susfs.component.miuix

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import top.yukonga.miuix.kmp.squircle.squircleClip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.AppCard
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import com.sukisu.ultra.ui.component.miuix.LocalGlassBackdrop
import top.yukonga.miuix.kmp.glass.glassDialogSurface
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import com.sukisu.ultra.ui.component.miuix.rememberPageGlassBackdrop
import com.sukisu.ultra.ui.component.miuix.GlassDialogButtonOrFallback
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import com.sukisu.ultra.ui.component.miuix.GlassDropdownPreferenceOrFallback
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

sealed class DialogFieldMiuix {
    data class TextField(
        val value: String,
        val onValueChange: (String) -> Unit,
        val labelRes: Int,
        val enabled: Boolean = true,
        val modifier: Modifier = Modifier.fillMaxWidth()
    ) : DialogFieldMiuix()

    data class Dropdown(
        val titleRes: Int,
        val summary: String,
        val items: List<String>,
        val selectedIndex: Int,
        val onSelectedIndexChange: (Int) -> Unit,
        val enabled: Boolean = true
    ) : DialogFieldMiuix()

    data class CustomContent(
        val content: @Composable ColumnScope.() -> Unit
    ) : DialogFieldMiuix()
}

@Composable
fun UniversalDialogMiuix(
    showDialog: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Boolean,
    titleRes: Int,
    isLoading: Boolean = false,
    fields: List<DialogFieldMiuix>,
    confirmTextRes: Int = R.string.add,
    cancelTextRes: Int = R.string.cancel,
    isConfirmEnabled: Boolean = true,
    scrollable: Boolean = false,
    onReset: (() -> Unit)? = null,
    destructive: Boolean = false
) {
    val showDialogState = remember { mutableStateOf(showDialog) }

    LaunchedEffect(showDialog) {
        showDialogState.value = showDialog
    }

    // 这个弹窗里还可能嵌二级下拉，展开时全局层栈会变；在弹窗根部锁一次本页采样源，
    // 让弹窗表面和里面的下拉用同一个层，避免一半透明一半正常。
    val glassBackdrop = rememberPageGlassBackdrop()
        MiuixAnimatedOverlayDialog(
            surface = miuixGlassDialogSurface(glassBackdrop),
            motion = miuixGlassDialogMotion(),
            show = showDialogState.value,
            title = stringResource(titleRes),
            onDismissRequest = {
                onDismiss()
                onReset?.invoke()
            },
            content = { dismiss, dismissAfter ->
                // 左右留白由 OverlayDialog 自带的 insideMargin（24dp）提供；
                // 这里再补 24dp 会变成 60dp，输入框和按钮都比别的弹窗窄一圈。
                val contentModifier = if (scrollable) {
                    Modifier.verticalScroll(rememberScrollState())
                } else {
                    Modifier
                }

                Column(
                    modifier = contentModifier,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    fields.forEach { field ->
                        when (field) {
                            is DialogFieldMiuix.TextField -> {
                                AppFloatingTextField(
                                    glass = true,
                                    value = field.value,
                                    onValueChange = field.onValueChange,
                                    label = stringResource(field.labelRes),
                                    modifier = field.modifier,
                                    enabled = field.enabled && !isLoading,
                                    singleLine = true
                                )
                            }
                            is DialogFieldMiuix.Dropdown -> {
                                GlassDropdownPreferenceOrFallback(
                                    title = stringResource(field.titleRes),
                                    summary = field.summary,
                                    items = field.items,
                                    selectedIndex = field.selectedIndex,
                                    onSelectedIndexChange = field.onSelectedIndexChange,
                                    enabled = field.enabled && !isLoading,
                                    backdropOverride = glassBackdrop,
                                )
                            }
                            is DialogFieldMiuix.CustomContent -> {
                                field.content.invoke(this)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GlassDialogButtonOrFallback(
                            text = stringResource(cancelTextRes),
                            onClick = dismiss,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            role = GlassDialogButtonRole.Normal,
                        )
                        val confirmAction = {
                            if (onConfirm()) {
                                dismissAfter {
                                    onDismiss()
                                    onReset?.invoke()
                                }
                            }
                        }
                        val confirmModifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                        if (destructive) {
                            GlassDialogButtonOrFallback(
                                text = stringResource(confirmTextRes),
                                onClick = confirmAction,
                                modifier = confirmModifier,
                                enabled = isConfirmEnabled && !isLoading,
                                role = GlassDialogButtonRole.Destructive,
                            )
                        } else {
                            GlassDialogButtonOrFallback(
                                text = stringResource(confirmTextRes),
                                onClick = confirmAction,
                                enabled = isConfirmEnabled && !isLoading,
                                modifier = confirmModifier,
                                role = GlassDialogButtonRole.Primary,
                            )
                        }
                    }
                }
            }
        )
}

@Composable
fun DescriptionCardMiuix(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    warning: String? = null,
    additionalInfo: String? = null
) {
    AppCard(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(
            color = colorScheme.surfaceVariant.copy(alpha = 0.3f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface
            )
            Text(
                text = description,
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
                lineHeight = 16.sp
            )
            warning?.let {
                Text(
                    text = it,
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.secondary,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 16.sp
                )
            }
            additionalInfo?.let {
                Text(
                    text = it,
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onSurfaceVariantSummary.copy(alpha = 0.8f),
                )
            }
        }
    }
}

@Composable
fun ConfirmDialogMiuix(
    showDialog: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    titleRes: Int,
    messageRes: Int,
    isLoading: Boolean = false,
    destructive: Boolean = false
) {
    UniversalDialogMiuix(
        showDialog = showDialog,
        onDismiss = onDismiss,
        onConfirm = {
            onConfirm()
            true
        },
        titleRes = titleRes,
        isLoading = isLoading,
        fields = listOf(
            DialogFieldMiuix.CustomContent {
                Text(
                    text = stringResource(messageRes),
                    style = MiuixTheme.textStyles.body2
                )
            }
        ),
        confirmTextRes = R.string.confirm,
        cancelTextRes = R.string.cancel,
        isConfirmEnabled = !isLoading,
        destructive = destructive
    )
}

@Composable
fun EmptyStateCardMiuix(
    message: String,
    modifier: Modifier = Modifier
) {
    AppCard(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(
            color = colorScheme.surfaceVariant.copy(alpha = 0.15f)
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = message,
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun SectionHeaderMiuix(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    count: Int
) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(
            color = colorScheme.surfaceVariant.copy(alpha = 0.25f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                    color = colorScheme.onSurface
                )
                subtitle?.let {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = it,
                        style = MiuixTheme.textStyles.body2,
                        color = colorScheme.onSurfaceVariantSummary
                    )
                }
            }
            Box(
                modifier = Modifier
                    .squircleClip(12.dp)
                    .background(colorScheme.primaryContainer)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = count.toString(),
                    style = MiuixTheme.textStyles.footnote1,
                    color = colorScheme.onPrimaryContainer,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
