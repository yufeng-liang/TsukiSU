package com.sukisu.ultra.ui.screen.install

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.material.IconTile
import com.sukisu.ultra.ui.component.material.TonalCard
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Processor
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 安装页与安装说明页共用的「本机信息」条。
 *
 * 上半部分是图标 + 本机信息标题 + 内核类型主标题，下半部分是两格指标面板
 * （KMI / 当前槽位）；非 GKI 设备通过 [supportingText] 展示受限能力说明。
 */
@Composable
internal fun InstallDeviceInfoCardMiuix(
    isGki: Boolean,
    kmi: String,
    slot: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
) {
    val colorScheme = MiuixTheme.colorScheme
    val statusText = stringResource(
        if (isGki) R.string.install_device_badge_gki else R.string.install_device_badge_non_gki,
    )
    AppCard(
        modifier = modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Processor),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = colorScheme.onSecondaryContainer,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    MiuixText(
                        text = stringResource(R.string.install_device_info_title),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    MiuixText(
                        text = statusText,
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isGki) {
                DeviceMetricPanelMiuix(
                    kmi = kmi.ifBlank { "—" },
                    slot = slot.takeIf { it.isNotBlank() },
                )
            } else if (!supportingText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(backgroundAwareColor(colorScheme.surfaceContainerHighest))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    MiuixText(
                        text = supportingText,
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceContainerVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceMetricPanelMiuix(kmi: String, slot: String?) {
    val colorScheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundAwareColor(colorScheme.surfaceContainerHighest)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DeviceMetricCellMiuix(
            label = stringResource(R.string.install_device_kmi_label),
            value = kmi,
            modifier = Modifier.weight(1f),
        )
        if (slot != null) {
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(28.dp)
                    .background(colorScheme.onSurface.copy(alpha = 0.12f)),
            )
            DeviceMetricCellMiuix(
                label = stringResource(R.string.install_device_slot_label),
                value = slot,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DeviceMetricCellMiuix(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    Column(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        MiuixText(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
        MiuixText(
            text = value,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun InstallDeviceInfoCardMaterial(
    isGki: Boolean,
    kmi: String,
    slot: String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val statusText = stringResource(
        if (isGki) R.string.install_device_badge_gki else R.string.install_device_badge_non_gki,
    )
    TonalCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconTile(
                    icon = Icons.Rounded.Memory,
                    contentDescription = null,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = stringResource(R.string.install_device_info_title),
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isGki) {
                DeviceMetricPanelMaterial(
                    kmi = kmi.ifBlank { "—" },
                    slot = slot.takeIf { it.isNotBlank() },
                )
            } else if (!supportingText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(backgroundAwareColor(colorScheme.surfaceContainerHigh))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = supportingText,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceMetricPanelMaterial(kmi: String, slot: String?) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundAwareColor(colorScheme.surfaceContainerHigh)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DeviceMetricCellMaterial(
            label = stringResource(R.string.install_device_kmi_label),
            value = kmi,
            modifier = Modifier.weight(1f),
        )
        if (slot != null) {
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(28.dp)
                    .background(colorScheme.outlineVariant.copy(alpha = 0.7f)),
            )
            DeviceMetricCellMaterial(
                label = stringResource(R.string.install_device_slot_label),
                value = slot,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DeviceMetricCellMaterial(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
