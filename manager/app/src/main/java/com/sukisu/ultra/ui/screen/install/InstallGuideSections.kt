package com.sukisu.ultra.ui.screen.install

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.R

/** 安装说明页按本机内核类型筛选后的全部内容。 */
internal data class InstallGuideSections(
    val quickPairs: List<Pair<String, String>>,
    val methods: List<Pair<String, String>>,
    val glossary: List<Pair<String, String>>,
    val faq: List<Pair<String, String>>,
)

/**
 * 按当前设备的 GKI / 非 GKI 与 A/B 槽位能力生成安装说明内容，
 * 只展示与本机匹配的路径，避免同一个速查项里同时出现两类内核的说明。
 */
@Composable
internal fun installGuideSections(info: InstallGuideInfo): InstallGuideSections {
    val isGki = info.isGki
    val isAb = info.isAb

    val quickPairs = mutableListOf<Pair<String, String>>()
    quickPairs += stringResource(R.string.install_guide_quick_daily_scene) to stringResource(
        if (isGki) {
            R.string.install_guide_quick_daily_pick_gki
        } else {
            R.string.install_guide_quick_daily_pick_non_gki
        },
    )
    quickPairs += stringResource(R.string.install_guide_quick_no_root_scene) to stringResource(
        if (isGki) {
            R.string.install_guide_quick_no_root_pick_gki
        } else {
            R.string.install_guide_quick_no_root_pick_non_gki
        },
    )
    val otaPickRes = when {
        !isGki -> R.string.install_guide_quick_ota_pick_non_gki
        isAb -> R.string.install_guide_quick_ota_pick_gki_ab
        else -> R.string.install_guide_quick_ota_pick_gki_no_ab
    }
    quickPairs += stringResource(R.string.install_guide_quick_ota_scene) to stringResource(otaPickRes)
    if (isGki) {
        quickPairs += stringResource(R.string.install_guide_quick_image_scene) to stringResource(
            R.string.install_guide_quick_image_pick_gki,
        )
        quickPairs += stringResource(R.string.install_guide_quick_link_scene) to stringResource(
            R.string.install_guide_quick_link_pick_gki,
        )
    }
    quickPairs += stringResource(R.string.install_guide_quick_ak3_scene) to stringResource(
        R.string.install_guide_quick_ak3_pick,
    )
    quickPairs += stringResource(R.string.install_guide_quick_kpm_scene) to stringResource(
        R.string.install_guide_quick_kpm_pick,
    )

    val methods = mutableListOf<Pair<String, String>>()
    if (isGki) {
        methods += stringResource(R.string.direct_install) to stringResource(
            R.string.install_guide_method_direct_body,
        )
        methods += stringResource(R.string.install_method_select_file_title) to stringResource(
            R.string.install_guide_method_select_file_body,
        )
        methods += stringResource(R.string.install_method_download_file_title) to stringResource(
            R.string.install_guide_method_download_body,
        )
        if (isAb) {
            methods += stringResource(R.string.install_inactive_slot) to stringResource(
                R.string.install_guide_method_inactive_slot_body,
            )
        }
    }
    methods += stringResource(R.string.install_method_horizon_kernel_title) to stringResource(
        if (isGki) {
            R.string.install_guide_method_ak3_body_gki
        } else {
            R.string.install_guide_method_ak3_body_non_gki
        },
    )
    methods += stringResource(R.string.install_method_kpm_only_title) to stringResource(
        R.string.install_guide_method_kpm_only_body,
    )

    val glossary = mutableListOf<Pair<String, String>>()
    glossary += stringResource(R.string.install_guide_glossary_boot_term) to stringResource(
        R.string.install_guide_glossary_boot_desc,
    )
    if (isGki) {
        glossary += stringResource(R.string.install_guide_glossary_lkm_term) to stringResource(
            R.string.install_guide_glossary_lkm_desc,
        )
        glossary += stringResource(R.string.install_guide_glossary_gki_term) to stringResource(
            R.string.install_guide_glossary_gki_desc,
        )
        glossary += stringResource(R.string.install_guide_glossary_kmi_term) to stringResource(
            R.string.install_guide_glossary_kmi_desc,
        )
    }
    glossary += stringResource(R.string.install_guide_glossary_kpm_term) to stringResource(
        R.string.install_guide_glossary_kpm_desc,
    )
    glossary += stringResource(R.string.install_guide_glossary_ak3_term) to stringResource(
        R.string.install_guide_glossary_ak3_desc,
    )
    if (isAb) {
        glossary += stringResource(R.string.install_guide_glossary_slot_term) to stringResource(
            R.string.install_guide_glossary_slot_desc,
        )
    }
    val otaDescRes = when {
        !isGki -> R.string.install_guide_glossary_ota_desc_non_gki
        isAb -> R.string.install_guide_glossary_ota_desc_gki_ab
        else -> R.string.install_guide_glossary_ota_desc_gki_no_ab
    }
    glossary += stringResource(R.string.install_guide_glossary_ota_term) to stringResource(otaDescRes)

    val otaAnswerRes = when {
        !isGki -> R.string.install_guide_faq_ota_a_non_gki
        isAb -> R.string.install_guide_faq_ota_a_gki_ab
        else -> R.string.install_guide_faq_ota_a_gki_no_ab
    }
    val wrongAnswerRes = if (isGki) {
        R.string.install_guide_faq_wrong_a_gki
    } else {
        R.string.install_guide_faq_wrong_a_non_gki
    }
    val faq = listOf(
        stringResource(R.string.install_guide_faq_ota_q) to stringResource(otaAnswerRes),
        stringResource(R.string.install_guide_faq_wrong_q) to stringResource(wrongAnswerRes),
        stringResource(R.string.install_guide_faq_reboot_q) to stringResource(
            R.string.install_guide_faq_reboot_a,
        ),
        stringResource(R.string.install_guide_faq_data_q) to stringResource(
            R.string.install_guide_faq_data_a,
        ),
        stringResource(R.string.install_guide_faq_bootloop_q) to stringResource(
            R.string.install_guide_faq_bootloop_a,
        ),
    )

    return InstallGuideSections(
        quickPairs = quickPairs,
        methods = methods,
        glossary = glossary,
        faq = faq,
    )
}
