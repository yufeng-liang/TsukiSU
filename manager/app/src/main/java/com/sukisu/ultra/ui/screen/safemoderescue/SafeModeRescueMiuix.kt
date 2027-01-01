package com.sukisu.ultra.ui.screen.safemoderescue

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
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
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.component.miuix.MiuixBackButton
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import com.sukisu.ultra.ui.screen.rescue.rememberRescueIllustrationPalette
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.miuixSuccessColor
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.stableNavigationBarsPadding
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** 安全模式（救砖）说明页（Miuix 皮肤）。 */
@Composable
internal fun SafeModeRescueMiuix(onBack: () -> Unit) {
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop(LocalEnableBlur.current)
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val translucentBar = backdrop != null || hasCustomBackground
    val barColor = if (translucentBar) Color.Transparent else colorScheme.surface
    val listState = rememberLazyListState()
    val support = rememberSafeModeRescueSupport()

    val palette = rememberRescueIllustrationPalette(
        accent = colorScheme.primary,
        phoneScreen = colorScheme.surface,
        calloutSurface = colorScheme.surfaceContainerHigh,
        onSurface = colorScheme.onSurface,
        outline = colorScheme.outline,
    )

    AppScaffold(
        containerColor = if (hasCustomBackground) Color.Transparent else colorScheme.surface,
        topBar = {
            BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
                TopAppBar(
                    color = barColor,
                    title = stringResource(R.string.safe_mode_rescue_title),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        MiuixBackButton(
                            onClick = onBack,
                            tint = colorScheme.onBackground,
                        )
                    },
                )
            }
        },
        popupHost = { },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents.only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxHeight()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = PaddingValues(top = innerPadding.calculateTopPadding() + 12.dp),
                overscrollEffect = null,
            ) {
                item(key = "safe-mode-rescue-hero") {
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(0.dp),
                    ) {
                        SafeModeRescueIllustration(
                            palette = palette,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                item(key = "safe-mode-rescue-env-title") {
                    SmallTitle(text = stringResource(R.string.safe_mode_rescue_section_env_title))
                }
                item(key = "safe-mode-rescue-env") {
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(16.dp),
                    ) {
                        Column(
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                        ) {
                            if (support == null) {
                                Text(
                                    text = stringResource(R.string.safe_mode_rescue_env_checking),
                                    style = MiuixTheme.textStyles.body2,
                                    color = colorScheme.onSurfaceContainerVariant,
                                )
                            } else {
                                val allSupported = support.allSupported
                                val successColor = miuixSuccessColor()
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (allSupported) {
                                            Icons.Rounded.CheckCircle
                                        } else {
                                            Icons.Rounded.ErrorOutline
                                        },
                                        contentDescription = null,
                                        tint = if (allSupported) successColor else colorScheme.error,
                                        modifier = Modifier.size(26.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (allSupported) {
                                                    R.string.safe_mode_rescue_env_supported
                                                } else {
                                                    R.string.safe_mode_rescue_env_unsupported
                                                },
                                            ),
                                            style = MiuixTheme.textStyles.title4,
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
                                            style = MiuixTheme.textStyles.body2,
                                            color = colorScheme.onSurfaceContainerVariant,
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
                                    normalColor = colorScheme.onSurfaceContainerVariant,
                                )
                                RescueCheckRow(
                                    label = stringResource(R.string.safe_mode_rescue_check_runtime),
                                    ok = support.runtimeOk,
                                    okText = stringResource(R.string.safe_mode_rescue_runtime_normal),
                                    failText = stringResource(R.string.safe_mode_rescue_runtime_late_load),
                                    okColor = successColor,
                                    failColor = colorScheme.error,
                                )
                                RescueCheckRow(
                                    label = stringResource(R.string.safe_mode_rescue_check_kernel),
                                    ok = support.kernel,
                                    okText = stringResource(R.string.safe_mode_rescue_state_supported),
                                    failText = stringResource(R.string.safe_mode_rescue_state_update_kernel),
                                    okColor = successColor,
                                    failColor = colorScheme.error,
                                )
                                RescueCheckRow(
                                    label = stringResource(R.string.safe_mode_rescue_check_ksud),
                                    ok = support.ksud,
                                    okText = stringResource(R.string.safe_mode_rescue_state_supported),
                                    failText = stringResource(R.string.safe_mode_rescue_state_update_ksud),
                                    okColor = successColor,
                                    failColor = colorScheme.error,
                                )
                            }
                        }
                    }
                }

                item(key = "safe-mode-rescue-how-title") {
                    SmallTitle(text = stringResource(R.string.safe_mode_rescue_section_how_title))
                }
                item(key = "safe-mode-rescue-steps") {
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(16.dp),
                    ) {
                        Column(
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp),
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
                                    badgeColor = colorScheme.primaryContainer,
                                    badgeContentColor = colorScheme.onPrimaryContainer,
                                    textColor = colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                item(key = "safe-mode-rescue-use-title") {
                    SmallTitle(text = stringResource(R.string.safe_mode_rescue_section_use_title))
                }
                item(key = "safe-mode-rescue-use") {
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(16.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.safe_mode_rescue_use_body),
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSurface,
                        )
                    }
                }

                item(key = "safe-mode-rescue-notes-title") {
                    SmallTitle(text = stringResource(R.string.safe_mode_rescue_section_notes_title))
                }
                item(key = "safe-mode-rescue-notes") {
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(16.dp),
                    ) {
                        Column(
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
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
                                    Spacer(Modifier.size(9.dp))
                                    Text(
                                        text = note,
                                        style = MiuixTheme.textStyles.body2,
                                        color = colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "safe-mode-rescue-bottom-spacer") {
                    Spacer(modifier = Modifier.height(24.dp).stableNavigationBarsPadding())
                }
            }
        }
    }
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
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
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
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = if (ok) okText else failText,
            style = MiuixTheme.textStyles.body2,
            color = if (ok) colorScheme.onSurfaceContainerVariant else tint,
            fontWeight = FontWeight.Medium,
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
                style = MiuixTheme.textStyles.body2,
                color = badgeContentColor,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.size(12.dp))
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2,
            color = textColor,
            modifier = Modifier.weight(1f),
        )
    }
}
