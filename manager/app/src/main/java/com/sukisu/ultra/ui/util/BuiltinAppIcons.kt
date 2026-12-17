package com.sukisu.ultra.ui.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.MainActivity

@Immutable
data class BuiltinAppIcon(
    val id: String,
    @param:StringRes val nameRes: Int,
    @param:DrawableRes val iconRes: Int,
    @param:DrawableRes val foregroundRes: Int,
    
    val aliasClassName: String?,
)


object BuiltinAppIcons {
    const val DEFAULT_ID = "default"
    const val KERNELSU_ID = "kernelsu"

    private const val TAG = "BuiltinAppIcons"
    private val mainActivityName = MainActivity::class.java.name

    // 已下架的内置图标（TsukiSU 标志 / 线稿）：不再出现在选择列表里，但清单里的 alias 还在，
    // 老用户如果之前选过它们，切换图标时仍要把这些 alias 关掉，否则桌面会多出一枚图标。
    private val legacyAliasClassNames = listOf(
        mainActivityName + "AliasLogo",
        mainActivityName + "AliasLogoStatic",
        mainActivityName + "AliasZako",
        mainActivityName + "AliasZakoStatic",
    )

    val all: List<BuiltinAppIcon> = listOf(
        BuiltinAppIcon(
            id = DEFAULT_ID,
            nameRes = R.string.app_icon_builtin_default,
            iconRes = R.mipmap.ic_launcher,
            foregroundRes = R.drawable.ic_launcher_foreground,
            aliasClassName = mainActivityName + "AliasDefault",
        ),
        BuiltinAppIcon(
            id = KERNELSU_ID,
            nameRes = R.string.app_icon_builtin_kernelsu,
            iconRes = R.mipmap.ic_launcher_alt,
            foregroundRes = R.drawable.ic_launcher_foreground_alt,
            aliasClassName = mainActivityName + "Alias",
        ),
    )

    fun find(id: String?): BuiltinAppIcon = all.firstOrNull { it.id == id } ?: all.first()

    
    fun apply(
        context: Context,
        icon: BuiltinAppIcon,
        dynamicColor: Boolean = false,
    ) {
        val pm = context.packageManager
        val main = ComponentName(context, mainActivityName)
        val selectedClass = componentClassName(icon, dynamicColor)
        val target = ComponentName(context, selectedClass)

        setEnabled(pm, main, true)
        setEnabled(pm, target, true)
        allAliasClassNames()
            .filter { it != selectedClass }
            .forEach { setEnabled(pm, ComponentName(context, it), false) }
    }

    /**
     * Applies [icon] only when the component states do not already match it.
     *
     * Startup must not re-apply an unchanged icon: switching launcher components while the
     * process is starting can make the system restart it, which is why the first launch after
     * an update used to be killed.
     */
    fun applyIfNeeded(
        context: Context,
        icon: BuiltinAppIcon,
        dynamicColor: Boolean = false,
    ) {
        if (!isApplied(context, icon, dynamicColor)) {
            apply(context, icon, dynamicColor)
        }
    }

    fun isApplied(
        context: Context,
        icon: BuiltinAppIcon,
        dynamicColor: Boolean = false,
    ): Boolean {
        val pm = context.packageManager
        if (!isComponentEnabled(pm, ComponentName(context, mainActivityName))) {
            return false
        }
        val selectedClass = componentClassName(icon, dynamicColor)
        if (!isComponentEnabled(pm, ComponentName(context, selectedClass))) {
            return false
        }
        return allAliasClassNames()
            .filter { it != selectedClass }
            .none { isComponentEnabled(pm, ComponentName(context, it)) }
    }

    private fun isComponentEnabled(pm: PackageManager, component: ComponentName): Boolean {
        val state = try {
            pm.getComponentEnabledSetting(component)
        } catch (t: Throwable) {
            Log.w(TAG, "Cannot read the enabled state of $component", t)
            return false
        }
        return when (state) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
            else -> try {
                pm.getActivityInfo(component, 0).enabled
            } catch (t: Throwable) {
                false
            }
        }
    }

    private fun componentClassName(
        icon: BuiltinAppIcon,
        dynamicColor: Boolean,
    ): String {
        if (dynamicColor) {
            return icon.aliasClassName ?: (mainActivityName + "AliasDefault")
        }
        return mainActivityName + "Alias" + aliasSuffix(icon) + "Static"
    }

    private fun allAliasClassNames(): List<String> = buildList {
        all.forEach { icon ->
            val base = mainActivityName + "Alias" + aliasSuffix(icon)
            add(icon.aliasClassName ?: (mainActivityName + "AliasDefault"))
            add(base + "Static")
        }
        addAll(legacyAliasClassNames)
    }

    private fun aliasSuffix(icon: BuiltinAppIcon): String = when (icon.id) {
        DEFAULT_ID -> "Default"
        KERNELSU_ID -> ""
        else -> "Default"
    }

    private fun setEnabled(pm: PackageManager, component: ComponentName, enabled: Boolean) {
        try {
            pm.setComponentEnabledSetting(
                component,
                if (enabled) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                },
                PackageManager.DONT_KILL_APP,
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Cannot change the enabled state of $component", t)
        }
    }
}
