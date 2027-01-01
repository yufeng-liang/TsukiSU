package com.sukisu.ultra.ui.screen.safemoderescue

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.TonalCard
import com.sukisu.ultra.ui.component.material.TopBarBackButton
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import com.sukisu.ultra.ui.screen.rescue.rememberRescueIllustrationPalette
import com.sukisu.ultra.ui.util.stableSafeDrawing

/** 安全模式（救砖）说明页（Material 3 皮肤）。 */
@Composable
internal fun SafeModeRescueMaterial(onBack: () -> Unit) {
    val colorScheme = MaterialTheme.colorScheme
    val palette = rememberRescueIllustrationPalette(
        accent = colorScheme.primary,
        phoneScreen = colorScheme.surfaceContainerLowest,
        calloutSurface = colorScheme.surfaceContainerHigh,
        onSurface = colorScheme.onSurface,
        outline = colorScheme.outline,
    )
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val scrollState = rememberScrollState()
    val support = rememberSafeModeRescueSupport()

    ExpressiveScaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.safe_mode_rescue_title)) },
                navigationIcon = { TopBarBackButton(onBack) },
                colors = expressiveTopAppBarColors(),
                windowInsets = WindowInsets.stableSafeDrawing.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
        contentWindowInsets = WindowInsets.stableSafeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
        ),
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .verticalScroll(scrollState)
                .padding(bottom = 24.dp),
        ) {
            // 顶部主图（触发方式与结果已写在示意图里，不再重复文字说明）
            TonalCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 13.dp),
                shape = MaterialTheme.shapes.extraLarge,
            ) {
                SafeModeRescueIllustration(
                    palette = palette,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            RescueSectionTitle(stringResource(R.string.safe_mode_rescue_section_env_title))

            TonalCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 13.dp),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (support == null) {
                        Text(
                            text = stringResource(R.string.safe_mode_rescue_env_checking),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                        )
                    } else {
                        val allSupported = support.allSupported
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (allSupported) {
                                    Icons.Rounded.CheckCircle
                                } else {
                                    Icons.Rounded.ErrorOutline
                                },
                                contentDescription = null,
                                tint = if (allSupported) colorScheme.primary else colorScheme.error,
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (allSupported) {
                                            R.string.safe_mode_rescue_env_supported
                                        } else {
                                            R.string.safe_mode_rescue_env_unsupported
                                        },
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(
                                        if (allSupported) {
                                            R.string.safe_mode_rescue_env_supported_hint
                                        } else {
                                            R.string.safe_mode_rescue_env_unsupported_hint
                                        },
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        RescueStatusRow(
                            label = stringResource(R.string.safe_mode_rescue_check_status),
                            value = stringResource(
                                if (support.safeModeActive) {
                                    R.string.safe_mode_rescue_status_safe_mode
                                } else {
                                    R.string.safe_mode_rescue_status_normal
                                },
                            ),
                            active = support.safeModeActive,
                            activeColor = colorScheme.primary,
                            normalColor = colorScheme.onSurfaceVariant,
                        )
                        RescueCheckRow(
                            label = stringResource(R.string.safe_mode_rescue_check_runtime),
                            ok = support.runtimeOk,
                            okText = stringResource(R.string.safe_mode_rescue_runtime_normal),
                            failText = stringResource(R.string.safe_mode_rescue_runtime_late_load),
                            okColor = colorScheme.primary,
                            failColor = colorScheme.error,
                        )
                        RescueCheckRow(
                            label = stringResource(R.string.safe_mode_rescue_check_kernel),
                            ok = support.kernel,
                            okText = stringResource(R.string.safe_mode_rescue_state_supported),
                            failText = stringResource(R.string.safe_mode_rescue_state_update_kernel),
                            okColor = colorScheme.primary,
                            failColor = colorScheme.error,
                        )
                        RescueCheckRow(
                            label = stringResource(R.string.safe_mode_rescue_check_ksud),
                            ok = support.ksud,
                            okText = stringResource(R.string.safe_mode_rescue_state_supported),
                            failText = stringResource(R.string.safe_mode_rescue_state_update_ksud),
                            okColor = colorScheme.primary,
                            failColor = colorScheme.error,
                        )
                    }
                }
            }

            RescueSectionTitle(stringResource(R.string.safe_mode_rescue_section_how_title))

            TonalCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 13.dp),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    val steps = listOf(
                        stringResource(R.string.safe_mode_rescue_step_1),
                        stringResource(R.string.safe_mode_rescue_step_2),
                        stringResource(R.string.safe_mode_rescue_step_3),
                    )
                    steps.forEachIndexed { index, step ->
                        RescueStepRow(
                            number = index + 1,
                            text = step,
                            badgeColor = colorScheme.primary,
                            badgeContentColor = colorScheme.onPrimary,
                            textColor = colorScheme.onSurface,
                        )
                    }
                }
            }

            RescueSectionTitle(stringResource(R.string.safe_mode_rescue_section_use_title))

            TonalCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 13.dp),
            ) {
                Text(
                    text = stringResource(R.string.safe_mode_rescue_use_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurface,
                    modifier = Modifier.padding(20.dp),
                )
            }

            RescueSectionTitle(stringResource(R.string.safe_mode_rescue_section_notes_title))

            TonalCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 13.dp),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val notes = listOf(
                        stringResource(R.string.safe_mode_rescue_note_before_boot),
                        stringResource(R.string.safe_mode_rescue_note_disable_persists),
                        stringResource(R.string.safe_mode_rescue_note_late_load),
                        stringResource(R.string.safe_mode_rescue_note_volume_keys),
                    )
                    notes.forEach { note ->
                        Row(verticalAlignment = Alignment.Top) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 8.dp)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(colorScheme.primary),
                            )
                            Spacer(Modifier.size(10.dp))
                            Text(
                                text = note,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RescueSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 8.dp),
    )
}

@Composable
private fun RescueStatusRow(
    label: String,
    value: String,
    active: Boolean,
    activeColor: Color,
    normalColor: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) activeColor else normalColor,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun RescueCheckRow(
    label: String,
    ok: Boolean,
    okText: String,
    failText: String,
    okColor: Color,
    failColor: Color,
) {
    val tint = if (ok) okColor else failColor
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = if (ok) okText else failText,
            style = MaterialTheme.typography.labelMedium,
            color = if (ok) MaterialTheme.colorScheme.onSurfaceVariant else tint,
        )
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun RescueStepRow(
    number: Int,
    text: String,
    badgeColor: Color,
    badgeContentColor: Color,
    textColor: Color,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(badgeColor),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = badgeContentColor,
            )
        }
        Spacer(Modifier.size(12.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = textColor,
            modifier = Modifier.weight(1f),
        )
    }
}
