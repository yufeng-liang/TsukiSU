package com.sukisu.ultra.ui.screen.modulerepo

import androidx.annotation.StringRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.sukisu.ultra.R
import com.sukisu.ultra.data.model.AutoCheckInfo
import com.sukisu.ultra.data.model.RepoModule
import kotlinx.parcelize.Parcelize
import android.os.Parcelable

/**
 * 详情页导航参数里的「自动检查」摘要（来自官方索引的 autoCheck 字段）。
 * 体积很小，只带界面要用的风险等级、能力标签与检查时间。
 */
@Parcelize
data class AutoCheckArg(
    val risk: String = "",
    val features: List<String> = emptyList(),
    val checkedAt: Long = 0L,
) : Parcelable {
    val isEmpty: Boolean get() = risk.isEmpty() || checkedAt <= 0L
}

/**
 * 只有受信源（官方内置源 / 酷安社区索引）的 autoCheck 才展示；
 * 第三方自定义源完全可以在自己的索引里伪造字段，不能把自报当自动检查结论。
 */
internal fun RepoModule.autoCheckArg(): AutoCheckArg? {
    if (!isTrustedRepoSource(sourceId)) return null
    val info = autoCheck ?: return null
    if (info.checkedAt <= 0L || info.risk !in AutoCheckInfo.RISKS) return null
    return AutoCheckArg(
        risk = info.risk,
        features = AutoCheckInfo.FEATURE_KEYS.filter { it in info.features },
        checkedAt = info.checkedAt,
    )
}

@StringRes
internal fun autoCheckRiskLabel(risk: String): Int = when (risk) {
    "high" -> R.string.module_auto_check_risk_high
    "medium" -> R.string.module_auto_check_risk_medium
    else -> R.string.module_auto_check_risk_low
}

@StringRes
internal fun autoCheckRiskHint(risk: String): Int = when (risk) {
    "high" -> R.string.module_auto_check_risk_high_hint
    "medium" -> R.string.module_auto_check_risk_medium_hint
    else -> R.string.module_auto_check_risk_low_hint
}

@StringRes
internal fun autoCheckFeatureLabel(feature: String): Int? = when (feature) {
    "network" -> R.string.module_auto_check_feature_network
    "exec" -> R.string.module_auto_check_feature_exec
    "binary" -> R.string.module_auto_check_feature_binary
    "system" -> R.string.module_auto_check_feature_system
    "delete" -> R.string.module_auto_check_feature_delete
    "privacy" -> R.string.module_auto_check_feature_privacy
    "partial" -> R.string.module_auto_check_feature_partial
    else -> null
}

@StringRes
internal fun autoCheckFeatureDescription(feature: String): Int? = when (feature) {
    "network" -> R.string.module_auto_check_feature_network_desc
    "exec" -> R.string.module_auto_check_feature_exec_desc
    "binary" -> R.string.module_auto_check_feature_binary_desc
    "system" -> R.string.module_auto_check_feature_system_desc
    "delete" -> R.string.module_auto_check_feature_delete_desc
    "privacy" -> R.string.module_auto_check_feature_privacy_desc
    "partial" -> R.string.module_auto_check_feature_partial_desc
    else -> null
}

/** 过滤掉不认识的标签键，避免索引给了奇怪值时界面画出空行。 */
internal fun AutoCheckArg.knownFeatures(): List<String> =
    AutoCheckInfo.FEATURE_KEYS.filter { it in features }

@Composable
internal fun autoCheckRiskColor(risk: String): Color {
    val dark = isSystemInDarkTheme()
    return when (risk) {
        "high" -> if (dark) Color(0xFFFFB4AB) else Color(0xFFB3261E)
        "medium" -> if (dark) Color(0xFFFFB951) else Color(0xFF9A5B00)
        else -> if (dark) Color(0xFF8CD98C) else Color(0xFF2E7D32)
    }
}