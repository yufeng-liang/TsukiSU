package com.sukisu.ultra.ui.screen.install

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.TonalCard
import com.sukisu.ultra.ui.component.material.TopBarBackButton
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import com.sukisu.ultra.ui.util.stableSafeDrawing

/** 安装说明页（Material 3 皮肤）。 */
@Composable
internal fun InstallGuideMaterial(
    info: InstallGuideInfo?,
    onBack: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val scrollState = rememberScrollState()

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

    ExpressiveScaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.install_guide_title)) },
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
            // 顶部本机推荐提示（探测完成后再显示，避免误报非 GKI）
            val guideInfo = info
            if (guideInfo != null) {
                TonalCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 13.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(
                                when {
                                    !guideInfo.isGki -> R.string.install_guide_hint_non_gki
                                    guideInfo.isAb -> R.string.install_guide_hint_gki_ab
                                    else -> R.string.install_guide_hint_gki
                                }
                            ),
                            style = MaterialTheme.typography.bodyMedium,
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
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            GuideSectionTitle(stringResource(R.string.install_guide_section_quick_title))
            GuideTonalCard {
                quickPairs.forEach { (scene, pick) ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = scene,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = pick,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.primary,
                        )
                    }
                }
            }

            GuideSectionTitle(stringResource(R.string.install_guide_section_methods_title))
            GuideTonalCard {
                methods.forEach { (title, body) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            GuideSectionTitle(stringResource(R.string.install_guide_section_glossary_title))
            GuideTonalCard {
                glossary.forEach { (term, desc) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = term,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            GuideSectionTitle(stringResource(R.string.install_guide_section_faq_title))
            GuideTonalCard {
                faq.forEach { (q, a) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = q,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onSurface,
                        )
                        Text(
                            text = a,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 8.dp),
    )
}

@Composable
private fun GuideTonalCard(content: @Composable ColumnScope.() -> Unit) {
    TonalCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 13.dp),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}
