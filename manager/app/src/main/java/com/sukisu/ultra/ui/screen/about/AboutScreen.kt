package com.sukisu.ultra.ui.screen.about

import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import com.sukisu.ultra.ui.viewmodel.sharedSettingsViewModel
import com.sukisu.ultra.BuildConfig
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.LocalUiMode
import com.sukisu.ultra.ui.UiMode
import com.sukisu.ultra.ui.navigation3.LocalNavigator
import com.sukisu.ultra.ui.theme.Shapes
import com.sukisu.ultra.ui.theme.ThemeController
import com.sukisu.ultra.ui.theme.Typography
import com.sukisu.ultra.ui.theme.animateAsState
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.theme.rememberKernelSUColorScheme
import com.sukisu.ultra.ui.util.BuiltinAppIcons
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.viewmodel.SettingsViewModel
import com.sukisu.ultra.ui.navigation3.Route

// Miuix's own default accent, used when the Miuix skin runs without Monet or a custom key color.
private val MiuixDefaultSeed = Color(0xFF3482FF)

private const val REPO_URL = "https://github.com/yufeng-liang/TsukiSU"
private const val COOL_MODULE_URL = "https://cool-module.pages.dev"

@Composable
fun AboutScreen() {
    val navigator = LocalNavigator.current
    val uriHandler = LocalUriHandler.current
    val viewModel = sharedSettingsViewModel()
    val settingsState by viewModel.uiState.collectAsStateWithLifecycle()
    // 关于页只留仓库入口（Telegram 频道那一行已删）；地址本身在列表行下面用小字补出来
    val htmlString = stringResource(
        id = R.string.about_source_code,
        "<b><a href=\"$REPO_URL\">GitHub</a></b>",
    )
    val issueUrl = "$REPO_URL/issues"
    val state = AboutUiState(
        title = customText(CustomTextKey.PAGE_ABOUT),
        appName = stringResource(R.string.app_name),
        // 版本名本身就带构建类型和版本号（"mod-debug (41284)" / "mod-release (41284)"），这里原样显示。
        versionName = BuildConfig.VERSION_NAME,
        buildTime = formatBuildTime(BuildConfig.BUILD_TIME_EPOCH_MS),
        icon = BuiltinAppIcons.find(settingsState.appIconId),
        links = extractLinks(htmlString, AboutLinkIcon.SourceCode) + listOf(
            LinkInfo(
                fullText = stringResource(R.string.about_issue_feedback),
                url = issueUrl,
                icon = AboutLinkIcon.IssueFeedback,
            ),
            LinkInfo(
                fullText = stringResource(R.string.about_module_upload_site),
                url = COOL_MODULE_URL,
                icon = AboutLinkIcon.ModuleUpload,
            ),
        ),
        checkUpdate = settingsState.checkUpdate,
        checkPrereleaseUpdate = settingsState.checkPrereleaseUpdate,
        showPrereleaseOption = settingsState.prereleaseCheckUnlocked,
        checkModuleUpdate = settingsState.checkModuleUpdate,
        autoDeleteUpdateApk = settingsState.autoDeleteUpdateApk,
    )
    val actions = AboutScreenActions(
        onBack = dropUnlessResumed { navigator.pop() },
        onOpenLink = uriHandler::openUri,
        onSetCheckUpdate = viewModel::setCheckUpdate,
        onSetCheckPrereleaseUpdate = viewModel::setCheckPrereleaseUpdate,
        onUnlockPrereleaseCheck = viewModel::unlockPrereleaseCheck,
        onSetCheckModuleUpdate = viewModel::setCheckModuleUpdate,
        onSetAutoDeleteUpdateApk = viewModel::setAutoDeleteUpdateApk,
    )

    when (LocalUiMode.current) {
        UiMode.Material -> AboutScreenMaterial(state, actions)
        // Miuix 皮肤有自己的关于页：动态背景 + logo 视差淡出 + 磨砂卡片。
        // 上游 59d4a58f 曾把它删掉、改用「Material 页套 MiuixSkinMaterialTheme」顶替，
        // 结果 Miuix 皮肤下既丢了动态背景，也丢了更新检查开关的入口。
        UiMode.Miuix -> AboutScreenMiuix(state, actions)
    }
}

/**
 * 把 Material 组件包进 Miuix 皮肤的配色里。
 *
 * 贡献者墙、名字墙这些是从 Material 关于页里抽出来的共用组件，它们读
 * [MaterialTheme] 的 shapes / colorScheme / typography。Miuix 关于页要用它们，
 * 就必须先套一层这里，否则取到的是 Material 默认配色，跟 Miuix 的深色底对不上。
 */
@Composable
internal fun MiuixSkinMaterialTheme(content: @Composable () -> Unit) {
    val appSettings = remember { ThemeController.getAppSettings() }
    val colorMode = appSettings.colorMode
    // 与全应用统一使用 isInDarkTheme()（读取 LocalColorMode），避免强制暗色/浅色时与外壳判断不一致。
    val darkTheme = isInDarkTheme()
    val seedColor = when {
        appSettings.keyColor != 0 -> Color(appSettings.keyColor)
        colorMode.isMonet -> Color.Unspecified
        else -> MiuixDefaultSeed
    }
    val colorScheme = rememberKernelSUColorScheme(
        seedColor = seedColor,
        isDark = darkTheme,
        isAmoled = colorMode.isAmoled,
        paletteStyle = appSettings.paletteStyle,
        colorSpec = appSettings.colorSpec,
    )

    MaterialExpressiveTheme(
        colorScheme = colorScheme.animateAsState(),
        motionScheme = MotionScheme.expressive(),
        shapes = Shapes,
        typography = Typography,
        content = content,
    )
}
