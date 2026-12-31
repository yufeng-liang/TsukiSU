package com.sukisu.ultra.ui.screen.install

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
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
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.stableNavigationBarsPadding
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** 安装说明页（Miuix 皮肤）。 */
@Composable
internal fun InstallGuideMiuix(
    info: InstallGuideInfo?,
    onBack: () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop(LocalEnableBlur.current)
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val translucentBar = backdrop != null || hasCustomBackground
    val barColor = if (translucentBar) Color.Transparent else colorScheme.surface

    val quickPairs = listOf(
        stringResource(R.string.install_guide_quick_daily_scene) to
            stringResource(R.string.install_guide_quick_daily_pick),
        stringResource(R.string.install_guide_quick_ota_scene) to
            stringResource(R.string.install_guide_quick_ota_pick),
        stringResource(R.string.install_guide_quick_image_scene) to
            stringResource(R.string.install_guide_quick_image_pick),
        stringResource(R.string.install_guide_quick_link_scene) to
            stringResource(R.string.install_guide_quick_link_pick),
        stringResource(R.string.install_guide_quick_ak3_scene) to
            stringResource(R.string.install_guide_quick_ak3_pick),
        stringResource(R.string.install_guide_quick_kpm_scene) to
            stringResource(R.string.install_guide_quick_kpm_pick),
    )
    val methods = listOf(
        stringResource(R.string.direct_install) to
            stringResource(R.string.install_guide_method_direct_body),
        stringResource(R.string.install_method_select_file_title) to
            stringResource(R.string.install_guide_method_select_file_body),
        stringResource(R.string.install_method_download_file_title) to
            stringResource(R.string.install_guide_method_download_body),
        stringResource(R.string.install_inactive_slot) to
            stringResource(R.string.install_guide_method_inactive_slot_body),
        stringResource(R.string.install_method_horizon_kernel_title) to
            stringResource(R.string.install_guide_method_ak3_body),
        stringResource(R.string.install_method_kpm_only_title) to
            stringResource(R.string.install_guide_method_kpm_only_body),
    )
    val glossary = listOf(
        stringResource(R.string.install_guide_glossary_boot_term) to
            stringResource(R.string.install_guide_glossary_boot_desc),
        stringResource(R.string.install_guide_glossary_lkm_term) to
            stringResource(R.string.install_guide_glossary_lkm_desc),
        stringResource(R.string.install_guide_glossary_gki_term) to
            stringResource(R.string.install_guide_glossary_gki_desc),
        stringResource(R.string.install_guide_glossary_kmi_term) to
            stringResource(R.string.install_guide_glossary_kmi_desc),
        stringResource(R.string.install_guide_glossary_kpm_term) to
            stringResource(R.string.install_guide_glossary_kpm_desc),
        stringResource(R.string.install_guide_glossary_ak3_term) to
            stringResource(R.string.install_guide_glossary_ak3_desc),
        stringResource(R.string.install_guide_glossary_slot_term) to
            stringResource(R.string.install_guide_glossary_slot_desc),
        stringResource(R.string.install_guide_glossary_ota_term) to
            stringResource(R.string.install_guide_glossary_ota_desc),
    )
    val faq = listOf(
        stringResource(R.string.install_guide_faq_ota_q) to
            stringResource(R.string.install_guide_faq_ota_a),
        stringResource(R.string.install_guide_faq_wrong_q) to
            stringResource(R.string.install_guide_faq_wrong_a),
        stringResource(R.string.install_guide_faq_reboot_q) to
            stringResource(R.string.install_guide_faq_reboot_a),
        stringResource(R.string.install_guide_faq_data_q) to
            stringResource(R.string.install_guide_faq_data_a),
        stringResource(R.string.install_guide_faq_bootloop_q) to
            stringResource(R.string.install_guide_faq_bootloop_a),
    )

    AppScaffold(
        containerColor = if (hasCustomBackground) Color.Transparent else colorScheme.surface,
        topBar = {
            BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
                TopAppBar(
                    color = barColor,
                    title = stringResource(R.string.install_guide_title),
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
                modifier = Modifier
                    .fillMaxHeight()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = PaddingValues(top = innerPadding.calculateTopPadding() + 12.dp),
                overscrollEffect = null,
            ) {
                item(key = "guide-hint") {
                    val guideInfo = info
                    if (guideInfo != null) GuideCard {
                        Text(
                            text = stringResource(
                                when {
                                    !guideInfo.isGki -> R.string.install_guide_hint_non_gki
                                    guideInfo.isAb -> R.string.install_guide_hint_gki_ab
                                    else -> R.string.install_guide_hint_gki
                                }
                            ),
                            style = MiuixTheme.textStyles.body2,
                            color = colorScheme.onSurface,
                        )
                        if (guideInfo.isGki) {
                            val kmi = guideInfo.kmi.ifBlank { "—" }
                            Text(
                                text = if (guideInfo.isAb && guideInfo.slot.isNotBlank()) {
                                    stringResource(R.string.install_device_status_gki, kmi, guideInfo.slot)
                                } else {
                                    stringResource(R.string.install_device_status_gki_no_slot, kmi)
                                },
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }

                item(key = "guide-quick-title") {
                    SmallTitle(text = stringResource(R.string.install_guide_section_quick_title))
                }
                item(key = "guide-quick") {
                    GuideCard {
                        quickPairs.forEach { (scene, pick) ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = scene,
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.Medium,
                                    color = colorScheme.onSurface,
                                )
                                Text(
                                    text = pick,
                                    style = MiuixTheme.textStyles.body2,
                                    color = colorScheme.primary,
                                )
                            }
                        }
                    }
                }

                item(key = "guide-methods-title") {
                    SmallTitle(text = stringResource(R.string.install_guide_section_methods_title))
                }
                item(key = "guide-methods") {
                    GuideCard {
                        methods.forEach { (title, body) ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = title,
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface,
                                )
                                Text(
                                    text = body,
                                    style = MiuixTheme.textStyles.body2,
                                    color = colorScheme.onSurfaceContainerVariant,
                                )
                            }
                        }
                    }
                }

                item(key = "guide-glossary-title") {
                    SmallTitle(text = stringResource(R.string.install_guide_section_glossary_title))
                }
                item(key = "guide-glossary") {
                    GuideCard {
                        glossary.forEach { (term, desc) ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = term,
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface,
                                )
                                Text(
                                    text = desc,
                                    style = MiuixTheme.textStyles.body2,
                                    color = colorScheme.onSurfaceContainerVariant,
                                )
                            }
                        }
                    }
                }

                item(key = "guide-faq-title") {
                    SmallTitle(text = stringResource(R.string.install_guide_section_faq_title))
                }
                item(key = "guide-faq") {
                    GuideCard {
                        faq.forEach { (q, a) ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = q,
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.Bold,
                                    color = colorScheme.onSurface,
                                )
                                Text(
                                    text = a,
                                    style = MiuixTheme.textStyles.body2,
                                    color = colorScheme.onSurfaceContainerVariant,
                                )
                            }
                        }
                    }
                }

                item(key = "guide-bottom") {
                    Spacer(modifier = Modifier.height(24.dp).stableNavigationBarsPadding())
                }
            }
        }
    }
}

@Composable
private fun GuideCard(content: @Composable ColumnScope.() -> Unit) {
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
        insideMargin = PaddingValues(16.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}
