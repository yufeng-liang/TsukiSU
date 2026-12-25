package com.sukisu.ultra.data.repository

import com.sukisu.ultra.ui.util.NavTransitionStyle

/**
 * 「转场风格」偏好的 key 与旧版一镜到底开关迁移规则（纯 Kotlin，方便在 JVM 单测里锁住）。
 *
 * 旧版 UI 把「转场风格（MIUIX/AOSP）」和「一镜到底（boolean）」拆成两个设置，并且旧版默认是
 * AOSP（1）+ 一镜到底开（true）。新版把一镜到底收进转场风格枚举（ONE_SHOT = 2），所以首次读取时
 * 要一次性把旧选择折成新枚举：
 * - 旧开关开（或没存过，沿用旧默认 true）→ 迁到 ONE_SHOT；
 * - 旧开关明确关掉 → 保留旧转场风格（没存过按旧默认 AOSP）。
 * 迁移后删掉旧 `enable_one_shot_transition`，后续读写只认 `nav_transition_style`。
 */
internal object NavTransitionPrefs {
    const val PREFS_NAME = "settings"
    const val KEY_STYLE = "nav_transition_style"
    const val KEY_LEGACY_ONE_SHOT = "enable_one_shot_transition"
    const val KEY_MIGRATED = "nav_transition_style_unified_v1"

    /**
     * 判断一份设置备份快照是否来自「统一转场风格之前」的旧版本。
     *
     * 新版本导出会带上 [KEY_MIGRATED]；旧版本没有这个标记，但可能带旧风格或旧开关。
     * 恢复这种旧快照时，如果直接合并进已经迁移过的新版本 prefs，本机已有的
     * `KEY_MIGRATED=true` 会让 [resolve] 的快路径跳过迁移，旧备份里的值就会被误读。
     * 因此恢复侧需要先清掉本机标记（和可能残留的旧开关），让首次读取重新迁移。
     */
    fun isLegacyBackupSnapshot(files: Map<String, Map<String, Any>>): Boolean {
        val settings = files[PREFS_NAME] ?: return false
        // 只有真正完成过迁移（marker == true）的新快照才走新格式快路径；marker 缺失或为 false
        // 都按旧快照处理，让恢复后的首次读取重新执行迁移。
        if (settings[KEY_MIGRATED] == true) return false
        return KEY_STYLE in settings || KEY_LEGACY_ONE_SHOT in settings
    }

    /** 新安装默认：实验分支的主效果，一镜到底。 */
    val DEFAULT_STYLE: Int = NavTransitionStyle.ONE_SHOT.value

    /** 旧版 `nav_transition_style` 未写入时的默认值（仓库旧约定）。 */
    val LEGACY_DEFAULT_STYLE: Int = NavTransitionStyle.AOSP.value

    /** 旧版 `enable_one_shot_transition` 未写入时的默认值（仓库旧约定）。 */
    const val LEGACY_DEFAULT_ONE_SHOT: Boolean = true

    /** 把任意整数收敛到合法枚举值；越界退回 MIUIX。 */
    fun normalize(value: Int): Int = NavTransitionStyle.fromValue(value).value

    /**
     * 计算迁移后的转场风格。
     *
     * @param storedStyle 旧/新 `nav_transition_style` 的原始值，key 不存在传 null。
     * @param legacyOneShot 旧 `enable_one_shot_transition` 的原始值，key 不存在传 null。
     * @param alreadyMigrated 是否已经完成过统一迁移。
     */
    fun resolve(
        storedStyle: Int?,
        legacyOneShot: Boolean?,
        alreadyMigrated: Boolean,
    ): Int {
        if (alreadyMigrated) {
            return normalize(storedStyle ?: DEFAULT_STYLE)
        }
        // 防御「已写入新值但迁移标记还没落盘」的中间态：合法 ONE_SHOT 直接保留。
        if (storedStyle != null && NavTransitionStyle.fromValue(storedStyle) == NavTransitionStyle.ONE_SHOT) {
            return NavTransitionStyle.ONE_SHOT.value
        }
        val baseStyle = storedStyle?.let(::normalize) ?: LEGACY_DEFAULT_STYLE
        val oneShotEnabled = legacyOneShot ?: LEGACY_DEFAULT_ONE_SHOT
        return if (oneShotEnabled) NavTransitionStyle.ONE_SHOT.value else baseStyle
    }
}