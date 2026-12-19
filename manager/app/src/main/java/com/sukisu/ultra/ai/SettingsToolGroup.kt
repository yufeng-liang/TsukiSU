package com.sukisu.ultra.ai
import com.sukisu.ultra.R

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 管理器设置域的工具组。
 *
 * 五个工具全部落在 [com.sukisu.ultra.ai.api.AiSettingsService] 后面：工具组只负责
 * 「能力检查 → root 检查 → 弹卡确认 → 转调」这条固定流水线，具体键白名单、类型解析、
 * 钳制与回读都在 app 侧的 AiSettingsController 里，因为那边才拿得到 SettingsRepository。
 *
 * 权限顺序是硬约定，不许调换：
 * 1. [AiToolContext.requireCapability] 检查 SETTINGS（用户可以在设置里单独关掉「改设置」）；
 * 2. [AiToolContext.requireRoot] 检查 root —— 只对真正需要 root 的项加，见下；
 * 3. [AiToolContext.confirm] 弹卡。写操作一律 force = true、allowRemember = false：
 *    改设置是不可回滚的持久变更，不该出现「以后都别再问我」这种免打扰。
 *
 * root 为什么不放在统一入口：白名单里绝大多数键就是 SharedPreferences 的普通读写，
 * 不需要 root；只有 builtin_zygisk 走 ksud、设置动态壁纸（把选中文件搬进私有目录）才需要。
 * 清除动态壁纸只删私有目录里的文件和偏好键，同样不需要 root。
 * 放在入口的后果是无 root 时整个设置域都改不了，而界面侧照样能改——同一台设备上
 * 助手和用户看到两种能力，比多写几行判断更容易误导。所以 root 检查下移到具体分支。
 *
 * 读类工具（settings_keys / settings_read）只做第 1 步，不弹卡也不要 root。
 */
internal object SettingsToolGroup : AiToolGroup {

    private const val NO_SERVICE =
        "This manager build does not expose the settings service. Tell the user to update the manager app."

    /** 白名单里唯一需要 root 的键：它走 ksud 改内核侧状态，不落 prefs。 */
    private const val ROOT_ONLY_KEY = "builtin_zygisk"

    override val tools: List<AiToolSpec> = listOf(
        AiToolSpec(
            name = "settings_keys",
            description = "List every manager setting the assistant may change, each with its current value " +
                "and a one-line description. Call this before settings_write so you never guess a key name.",
            parameters = AiTools.objectSchema(),
        ),
        AiToolSpec(
            name = "settings_read",
            description = "Read the current value of manager settings. Omit keys to read every writable " +
                "setting. Tokens and passwords are never included.",
            parameters = AiTools.objectSchema(
                "keys" to AiTools.stringArraySchema(
                    "setting keys to read; omit or pass an empty array for all writable keys"
                ),
            ),
        ),
        AiToolSpec(
            name = "settings_write",
            description = "Change one manager setting. Needs the settings capability; root is required only " +
                "for the builtin_zygisk key, other keys are plain SharedPreferences writes. Always " +
                "asks the user first because the change persists. Returns the value read back after " +
                "writing, which may differ from the requested value when the manager clamps it.",
            parameters = AiTools.objectSchema(
                "key" to AiTools.stringSchema("setting key from settings_keys, for example use_soft_reboot"),
                "value" to AiTools.stringSchema(
                    "new value; booleans accept true/false/on/off/1/0, integers must be plain numbers, " +
                        "enumerations take the listed name"
                ),
                required = listOf("key", "value"),
            ),
        ),
        AiToolSpec(
            name = "settings_set_dynamic_wallpaper",
            description = "Set the animated wallpaper from an MP4 or animated WebP the user picks in the " +
                "file picker. Needs the settings capability, root and confirmation.",
            parameters = AiTools.objectSchema(
                "fps" to intSchema("playback frame rate, one of 0, 24, 30 or 60; 0 means the default"),
                "speed" to numberSchema("playback speed multiplier, clamped to 0.25-2"),
            ),
        ),
        AiToolSpec(
            name = "settings_clear_dynamic_wallpaper",
            description = "Remove the animated wallpaper and fall back to the static background. Needs the " +
                "settings capability and confirmation; it only deletes files in app-private storage, so no root is required.",
            parameters = AiTools.objectSchema(),
        ),
    )

    override suspend fun run(context: AiToolContext): String = when (context.name) {
        "settings_keys" -> keys(context)
        "settings_read" -> read(context)
        "settings_write" -> write(context)
        "settings_set_dynamic_wallpaper" -> setDynamicWallpaper(context)
        "settings_clear_dynamic_wallpaper" -> clearDynamicWallpaper(context)
        else -> error("SettingsToolGroup does not handle the tool " + context.name)
    }

    // ---------- 读：只查能力，不弹卡也不要 root ----------

    private suspend fun keys(context: AiToolContext): String {
        context.requireCapability(AiCapability.SETTINGS)
        val service = context.host.settings ?: return NO_SERVICE
        return service.keys()
    }

    private suspend fun read(context: AiToolContext): String {
        context.requireCapability(AiCapability.SETTINGS)
        val service = context.host.settings ?: return NO_SERVICE
        // 模型偶尔把数组写成 "a,b" 这种串，两种形态都收；空列表等于读全部。
        val keys = (context.args.stringList("keys") ?: context.args.string("keys")?.split(','))
            .orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return service.read(keys)
    }

    // ---------- 写：能力 → root → 弹卡 ----------

    private suspend fun write(context: AiToolContext): String {
        context.requireCapability(AiCapability.SETTINGS)
        val service = context.host.settings ?: return NO_SERVICE
        val key = context.args.requiredString("key").trim()
        // 只有走 ksud 的那一项需要 root；其余键都是 SharedPreferences 普通读写。
        // 判断写在读快照之前，免得为一次注定被拒的写入先跑一遍读。
        if (key == ROOT_ONLY_KEY) context.requireRoot()
        val value = context.args.requiredString("value").trim()
        // 未知键在弹卡之前就拦掉：不要为一个注定失败的写入去打扰用户。
        // 结构化判定走宿主的 isWritable，不再匹配回读文本里的自然语言报错，避免文案一改就漏判。
        if (!service.isWritable(key)) {
            return "Error: unknown setting key \"$key\". Call settings_keys to list the writable keys."
        }
        val snapshot = service.read(listOf(key))
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_setting),
            detail = writeDetail(key, snapshot, value),
            force = true,
            allowRemember = false,
            scope = "settings_write:" + key,
        )
        if (!approved) return context.denied()
        return service.write(key, value)
    }

    /** 弹卡正文必须写清「旧值 → 新值」和这个键的影响，用户才能判断要不要同意。 */
    private fun writeDetail(key: String, snapshot: String, value: String): String {
        val parts = snapshot.split(" | ", limit = 3)
        val current = parts.getOrNull(1)?.trim().orEmpty()
        val description = parts.getOrNull(2)?.trim().orEmpty()
        val lines = mutableListOf(key + ": " + current + " -> " + value)
        if (description.isNotEmpty()) lines += "What it changes: " + description
        lines += "This is a persistent manager setting; nothing is undone automatically."
        return lines.joinToString("\n")
    }

    // ---------- 动态壁纸：能力 → root → 选文件 → 弹卡 ----------

    private suspend fun setDynamicWallpaper(context: AiToolContext): String {
        context.requireCapability(AiCapability.SETTINGS)
        context.requireRoot()
        val service = context.host.settings ?: return NO_SERVICE
        val fpsText = context.args.string("fps")
        val fps = fpsText?.toIntOrNull() ?: 0
        if (fpsText != null && fpsText.toIntOrNull() == null) {
            return "Error: fps must be an integer, one of 0, 24, 30 or 60."
        }
        if (fps != 0 && fps != 24 && fps != 30 && fps != 60) {
            return "Error: fps must be one of 0, 24, 30 or 60, got " + fps + "."
        }
        // 越界的倍速不报错，夹到设置页允许的区间就行；但解析不出来的必须报错，
        // 否则 "fast" 会静默变成 1.0x，模型会以为它设的就是用户要的值。
        // NaN 也要挡：NaN.coerceIn(...) 仍是 NaN，写进 prefs 就是脏数据。
        val speedText = context.args.string("speed")?.trim()
        val speedParsed = speedText?.toFloatOrNull()
        if (speedText != null && (speedParsed == null || !speedParsed.isFinite())) {
            return "Error: speed must be a number, got '" + speedText + "'."
        }
        val speed = (speedParsed ?: 1f).coerceIn(0.25f, 2f)
        // 先选文件再弹卡：用户取消选文件时不该先看到一张审批卡。
        val uri = context.onPickFile(
            AiFilePickerMode.OPEN_FILE,
            aiContext.getString(R.string.ai_pick_file_title),
            "",
        ) ?: return "User cancelled the file picker."
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_setting),
            detail = "Set the animated wallpaper from " + uri + "? fps " + fps + ", speed " + speed +
                "x. The current animated wallpaper file is replaced.",
            force = true,
            allowRemember = false,
            scope = "settings_dynamic_wallpaper",
        )
        if (!approved) return context.denied()
        return service.setDynamicWallpaper(uri, fps, speed)
    }

    private suspend fun clearDynamicWallpaper(context: AiToolContext): String {
        context.requireCapability(AiCapability.SETTINGS)
        // 清除只删应用私有目录（filesDir/cacheDir）里的壁纸文件和偏好键，不碰 root shell，不需要 root。
        val service = context.host.settings ?: return NO_SERVICE
        val approved = context.confirm(
            title = aiContext.getString(R.string.ai_approval_setting),
            detail = "Remove the animated wallpaper and delete its file? The manager falls back to the " +
                "static background.",
            force = true,
            allowRemember = false,
            scope = "settings_clear_dynamic_wallpaper",
        )
        if (!approved) return context.denied()
        return service.clearDynamicWallpaper()
    }

    // ---------- 参数与 schema 辅助 ----------

    /** AiTools 里的 intSchema 是 private，这里补一份最小实现，避免改 AiTools.kt。 */
    private fun intSchema(description: String): JsonObject = JsonObject(
        mapOf(
            "type" to JsonPrimitive("integer"),
            "description" to JsonPrimitive(description),
        )
    )

    private fun numberSchema(description: String): JsonObject = JsonObject(
        mapOf(
            "type" to JsonPrimitive("number"),
            "description" to JsonPrimitive(description),
        )
    )
}
