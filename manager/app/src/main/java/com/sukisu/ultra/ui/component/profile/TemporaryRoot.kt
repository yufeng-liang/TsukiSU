package com.sukisu.ultra.ui.component.profile

import android.os.Process
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.Natives
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.getRootShell
import com.sukisu.ultra.ui.util.getKsuDaemonPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect

object TemporaryRoot {
    private const val PREFS = "temporary_root"

    // 偏好键：自定义授权时长（分钟）。
    private const val PREF_MINUTES_KEY = "minutes"

    // 自定义时长允许的分钟上下限：1 分钟 ~ 7 天（10080 分钟）。
    internal const val MIN_CUSTOM_MINUTES = 1
    internal const val MAX_CUSTOM_MINUTES = 10080

    // 自定义时长输入最多 5 位数字。
    internal const val MAX_CUSTOM_DIGITS = 5

    // 时长下拉里的常用候选档位（分钟）。
    internal val DEFAULT_DURATION_CHOICES = listOf(5, 10, 30, 60)

    // 秒与分钟的换算系数。
    internal const val SECONDS_PER_MINUTE = 60L

    // 临时授权档位（秒）：10 秒测试档、10 分钟档；0 秒表示持续到重启。
    internal const val TEST_GRANT_SECONDS = 10L
    internal const val TEN_MINUTES_SECONDS = 600L
    internal const val UNTIL_REBOOT_SECONDS = 0L

    // 未自定义时的默认时长（分钟）。
    internal const val DEFAULT_DURATION_MINUTES = 10

    private val profileJson = kotlinx.serialization.json.Json { encodeDefaults = true }
    fun defaultMinutes(context: android.content.Context) =
        context.getSharedPreferences(PREFS, 0).getInt(PREF_MINUTES_KEY, DEFAULT_DURATION_MINUTES)
            .coerceIn(MIN_CUSTOM_MINUTES, MAX_CUSTOM_MINUTES)

    fun setDefaultMinutes(context: android.content.Context, minutes: Int) {
        context.getSharedPreferences(PREFS, 0).edit().putInt(PREF_MINUTES_KEY, minutes).apply()
    }

    suspend fun status(uid: Int): String = withContext(Dispatchers.IO) {
        val result = getRootShell().newJob()
            .add("'${getKsuDaemonPath()}' temporary-root status $uid").exec()
        if (result.isSuccess) result.out.lastOrNull()?.trim() ?: "unknown" else "unknown"
    }

    
    suspend fun saveProfile(
        profile: Natives.Profile,
        expectedRoot: Boolean,
        updateLease: Boolean,
        seconds: Long?,
    ): Boolean = withContext(Dispatchers.IO) {
        fun quote(value: String) = "'" + value.replace("'", "'\\''") + "'"
        val mode = if (!updateLease) "keep" else seconds?.toString() ?: "permanent"
        val json = profileJson.encodeToString(Natives.Profile.serializer(), profile)
        getRootShell().newJob().add(
            "${quote(getKsuDaemonPath())} temporary-root apply ${Process.myUid()} " +
                "$mode $expectedRoot ${quote(json)}"
        ).exec().isSuccess
    }
}

@Composable
fun TemporaryRootPreferences() {
    val context = LocalContext.current
    var minutes by remember { mutableIntStateOf(TemporaryRoot.defaultMinutes(context)) }
    val durations = (TemporaryRoot.DEFAULT_DURATION_CHOICES + minutes).distinct().sorted()
    var showCustom by rememberSaveable { mutableStateOf(false) }
    val labels = durations.map { stringResource(R.string.temporary_root_minutes, it) } +
        stringResource(R.string.temporary_root_custom_duration)
    val onSelect: (Int) -> Unit = { index ->
        if (index == durations.size) {
            showCustom = true
        } else {
            minutes = durations[index]
            TemporaryRoot.setDefaultMinutes(context, minutes)
        }
    }
    var hasShownCustom by rememberSaveable { mutableStateOf(false) }
    if (showCustom) hasShownCustom = true
    if (hasShownCustom) {
        var input by rememberSaveable(stateSaver = TextFieldValue.Saver) {
            val text = minutes.toString()
            mutableStateOf(TextFieldValue(text, selection = TextRange(text.length)))
        }
        LaunchedEffect(showCustom) {
            if (showCustom) {
                val text = minutes.toString()
                input = TextFieldValue(text, selection = TextRange(text.length))
            }
        }
        val valid = input.text.toIntOrNull()?.let { it in TemporaryRoot.MIN_CUSTOM_MINUTES..TemporaryRoot.MAX_CUSTOM_MINUTES } == true
        val onInput: (TextFieldValue) -> Unit = { value ->
            // Keep selection-only and IME composition updates, not just text.
            if (value.text.length <= TemporaryRoot.MAX_CUSTOM_DIGITS && value.text.all { it in '0'..'9' }) input = value
        }
        val onConfirm: () -> Unit = {
            if (valid) {
                minutes = input.text.toInt()
                TemporaryRoot.setDefaultMinutes(context, minutes)
                showCustom = false
            }
        }
        when (LocalUiMode.current) {
            UiMode.Miuix -> TemporaryRootCustomDurationMiuix(showCustom, input, valid, onInput, { showCustom = false }, onConfirm)
            UiMode.Material -> if (showCustom) {
                TemporaryRootCustomDurationMaterial(input, valid, onInput, { showCustom = false }, onConfirm)
            }
        }
    }
    when (LocalUiMode.current) {
        UiMode.Miuix -> TemporaryRootPreferencesMiuix(labels, durations.indexOf(minutes), onSelect)
        UiMode.Material -> TemporaryRootPreferencesMaterial(labels, durations.indexOf(minutes), onSelect)
    }
}

internal data class RootGrantOption(val seconds: Long?, val label: String)

@Composable
internal fun temporaryRootOptions(includePermanent: Boolean): List<RootGrantOption> {
    val minutes = TemporaryRoot.defaultMinutes(LocalContext.current)
    return buildList {
        if (includePermanent) add(RootGrantOption(null, stringResource(R.string.temporary_root_permanent)))
        add(RootGrantOption(TemporaryRoot.TEST_GRANT_SECONDS, stringResource(R.string.temporary_root_allow_seconds_test, 10)))
        add(RootGrantOption(TemporaryRoot.TEN_MINUTES_SECONDS, stringResource(R.string.temporary_root_allow_minutes, 10)))
        if (minutes != TemporaryRoot.DEFAULT_DURATION_MINUTES) add(RootGrantOption(minutes * TemporaryRoot.SECONDS_PER_MINUTE, stringResource(R.string.temporary_root_allow_minutes, minutes)))
        add(RootGrantOption(TemporaryRoot.UNTIL_REBOOT_SECONDS, stringResource(R.string.temporary_root_until_reboot)))
    }
}

@Composable
fun TemporaryRootControls(enabled: Boolean, granted: Boolean, onEnabledChange: (Boolean) -> Unit, onChoose: (Long?) -> Unit) {
    val options = temporaryRootOptions(includePermanent = false)
    when (LocalUiMode.current) {
        UiMode.Miuix -> TemporaryRootControlsMiuix(enabled, granted, options, onEnabledChange, onChoose)
        UiMode.Material -> TemporaryRootControlsMaterial(enabled, granted, options, onEnabledChange, onChoose)
    }
}

@Composable
fun TemporaryRootGrantDialog(onDismiss: () -> Unit, onChoose: (Long?) -> Unit) {
    val options = temporaryRootOptions(includePermanent = true)
    when (LocalUiMode.current) {
        UiMode.Miuix -> TemporaryRootGrantDialogMiuix(options, onDismiss, onChoose)
        UiMode.Material -> TemporaryRootGrantDialogMaterial(options, onDismiss, onChoose)
    }
}
