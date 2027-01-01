package com.sukisu.ultra.ui.screen.home

import androidx.compose.runtime.Immutable
import com.sukisu.ultra.KernelVersion
import com.sukisu.ultra.R
import com.sukisu.ultra.ksuApp
import com.sukisu.ultra.data.column.ColumnProgressEntry
import com.sukisu.ultra.ui.util.HomeCardSticker
import com.sukisu.ultra.ui.util.HomeCardImageStyle
import com.sukisu.ultra.ui.util.HomeLayout
import com.sukisu.ultra.ui.util.HomeStatusAlignment
import com.sukisu.ultra.ui.util.module.LatestVersionInfo
import com.sukisu.ultra.ui.component.background.DynamicWallpaperTransform

@Immutable
data class HomeLoadState(
    val content: HomeUiState? = null,
    val isRefreshing: Boolean = true,
    val error: String? = null,
)

enum class UpdateStage {
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    INSTALLING,
    COMPLETED,
    AWAITING_USER,
    FAILED,
}

/** Live state of a manager self-update, shown below the home status card. */
@Immutable
data class UpdateProgress(
    val isCi: Boolean,
    val stage: UpdateStage,
    /** 当前传输的是增量补丁（最终会还原出完整 APK），用于区分「增量补丁」与「完整包」文案。 */
    val isIncremental: Boolean = false,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val bytesPerSecond: Long = 0L,
    val error: String? = null,
    /** 已下载并校验通过的缓存 APK 路径，用于「安装」按钮手动重试安装。 */
    val apkPath: String? = null,
    /** 本次更新目标版本的 versionCode，重试安装时用于复核 APK。 */
    val targetVersionCode: Long = 0L,
    /** 本次更新资产的 sha256（可为空），重试安装缓存 APK 时用于复核内容完整性。 */
    val expectedSha256: String = "",
    /** 本次更新目标版本的更新日志快照：下载卡片点击时弹出查看。 */
    val targetChangelog: String = "",
    /** 当前下载线路名称（如 ghproxy.monkeyray.net 或「GitHub 直连」）。 */
    val channelLabel: String = "",
    /** 本次下载因低速自动切换过线路的次数。 */
    val autoSwitched: Int = 0,
) {
    val isRunning: Boolean
        get() = stage == UpdateStage.DOWNLOADING ||
            stage == UpdateStage.VERIFYING ||
            stage == UpdateStage.INSTALLING

    val isPaused: Boolean
        get() = stage == UpdateStage.PAUSED

    /** 下载中或已暂停：可以暂停/继续/删除。 */
    val canPause: Boolean
        get() = stage == UpdateStage.DOWNLOADING

    val canResume: Boolean
        get() = stage == UpdateStage.PAUSED

    /** Non-failed progress suppresses the matching update prompt and blocks new installs. */
    val isBlocking: Boolean
        get() = stage != UpdateStage.FAILED

    /** 安装失败或已提交系统安装器时，只要缓存 APK 还在就允许手动重试安装。 */
    val canInstallManually: Boolean
        get() = !apkPath.isNullOrBlank() &&
            (stage == UpdateStage.FAILED || stage == UpdateStage.AWAITING_USER)

    /** 非运行中的进度条允许用户关闭，避免失败/等待状态一直挂在顶栏。 */
    val canDismiss: Boolean
        get() = !isRunning

    val percent: Int?
        get() = if (totalBytes > 0L) {
            ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
        } else {
            null
        }
}

@Immutable
data class HomeUiState(
    val kernelVersion: KernelVersion,
    val ksuVersion: Int?,
    val managerUAPIVersion: Int,
    val kernelUAPIVersion: Int?,
    val lkmMode: Boolean?,
    val isLkmBundled: Boolean,
    val isManager: Boolean,
    val isManagerPrBuild: Boolean,
    val requiresNewKernel: Boolean,
    val requiresNewManager: Boolean,
    val isRootAvailable: Boolean,
    val isSafeMode: Boolean,
    val isLateLoadMode: Boolean,
    val checkUpdateEnabled: Boolean,
    val latestVersionInfo: LatestVersionInfo,
    // 正在进行的自更新进度；null 表示没有下载中的更新。
    val updateProgress: UpdateProgress? = null,
    val currentManagerVersionCode: Long,
    val systemInfo: SystemInfo,
    val showFullStatus: Boolean = true,
    val hideHomeWarnings: Boolean = false,
    // Root without a SukiSU kernel: pages are browsable but kernel features are unavailable.
    val isPreviewMode: Boolean = false,
    val hideVersionMismatchWarning: Boolean = false,
    // Whether the kernel supports the version-spoof extension. When false the
    // home warning card is meaningless (the user cannot spoof to resolve the mismatch).
    val isVersionSpoofSupported: Boolean = true,
    // Whether the user has actually set a spoofed version value. The home warning is only
    // meaningful when this is true; without a spoof the version mismatch simply means an
    // update is needed, not that the spoof is broken.
    val isVersionSpoofed: Boolean = false,
    // Null until loaded through the root shell; kpmCount stays null when KPM is unavailable.
    val superuserCount: Int? = null,
    val moduleCount: Int? = null,
    val kpmCount: Int? = null,
    // LKM 内容指纹，两侧都来自构建期 kernel/ 子树的 tree hash：
    // bundledLkmRev 是「本 APK 自带的 .ko」，kernelLkmRev 是「设备上正在跑的 .ko」
    // （内核把它编在完整版本串尾部，形如 v4.3.0-abcd1234@ci+lkm.b44da79c）。
    // 任一侧为空说明对端还不支持该指纹（旧内核 / tarball 构建），此时退回比版本号。
    val bundledLkmRev: String = "",
    val kernelLkmRev: String = "",
    val showAiHomeCard: Boolean = true,
    // 主页「隐藏环境进行中」卡片：进行中的专题（重启后回来时提示用户接着做）。
    // 数据来自 ColumnProgressStore 的汇总记录，不跑 root，纯本地读取。
    val hideEnvCard: ColumnProgressEntry? = null,
    /** 卡片上这条是进行中（false）还是刚完成（true，24 小时内出现过）。 */
    val hideEnvCardDone: Boolean = false,
    val hideEnvRunningCount: Int = 0,
    val customHomeTitle: String = "",
    val homeCardImagePath: String = "",
    val dynamicHomeCardPath: String = "",
    val dynamicHomeCardUpdatedAt: Long = 0L,
    val dynamicHomeCardTransform: DynamicWallpaperTransform = DynamicWallpaperTransform.Default,
    val dynamicPlaybackFps: Int = 0,
    val dynamicPlaybackSpeed: Float = 1f,
    val hideHomeCardStatusText: Boolean = false,
    val hideHomeCardDecoration: Boolean = false,
    val homeCardStickers: List<HomeCardSticker> = emptyList(),
    val homeLayout: HomeLayout = HomeLayout.CLASSIC,
    val homeStatusAlignment: HomeStatusAlignment = HomeStatusAlignment.START,
    val homeStatusScale: Float = 1f,
    val homePillScale: Float = 1f,
    val homeStatusWidthFraction: Float = 1f,
    val homeCardImageStyle: HomeCardImageStyle = HomeCardImageStyle.BANNER,
    val showHomeCardImageWithoutBackground: Boolean = false,
) {
    val isSELinuxPermissive: Boolean
        get() = systemInfo.selinuxStatus == "Permissive"

    val showGkiWarning: Boolean
        get() = ksuVersion != null && lkmMode == false

    val showLkmUpdate: Boolean
        get() = isManager &&
                lkmMode == true &&
                isLkmBundled &&
                kernelLkmOutdated &&
                // 收紧成「LKM 真的变了才提示」：只升级管理器（改 UI、改文案、改 CI）
                // 不会改变 kernel/ 子树的 hash，两侧指纹相同就说明这次 APK 里装的还是
                // 同一个 .ko，刷内核除了重启没有任何收益。
                lkmContentChanged &&
                !requiresNewKernel &&
                !requiresNewManager

    // 只有内核比管理器内附的 LKM 旧，才叫「有可用更新」。
    // 这里必须是「小于」而不是「不等于」：APK 里的 LKM 版本号与 versionCode 未必相等
    // （构建链路两处各算一次就会出现偏差），用 != 的话装完更新版本号依旧不等，
    // 横幅永远消不掉——用户会陷入「点了安装、提示还在」的死循环。
    private val kernelLkmOutdated: Boolean
        get() = ksuVersion?.toLong()?.let { it < currentManagerVersionCode } ?: false

    private val lkmContentChanged: Boolean
        get() = bundledLkmRev.isEmpty() || kernelLkmRev.isEmpty() || kernelLkmRev != bundledLkmRev

    // Jailbreak mode runs on locked bootloaders, so flashing a boot image would brick the device.
    val canInstallKernelUpdate: Boolean
        get() = lkmMode == true && !isLateLoadMode

    // 「需要更新内核」横幅的一键直刷：仅在安装页可走「直接安装」默认参数刷内置 LKM 时启用；
    // 非内置 LKM 仍回退到安装页手动选择。
    val canOneClickKernelUpdate: Boolean
        get() = canInstallKernelUpdate && isLkmBundled

    val showCustomLkmBadge: Boolean
        get() = lkmMode == true && !isLkmBundled

    /**
     * Working-mode tag on the home status card.
     *
     * LKM is a 5.10+ concept; a pre-5.10 kernel always runs the built-in
     * driver, so show "Built-in" there instead of leaving the tag blank.
     * On 5.10+ keep the original mapping: true = LKM, false = Built-in,
     * unknown (null) = no tag. With no active kernel (no root) there is
     * no mode to show either.
     */
    val workingModeLabel: String
        // 该 getter 不在组合期内，无法调用 stringResource；沿用仓库 ViewModel 层的做法，
        // 通过全局 Application 上下文解析 R.string，避免硬编码英文。
        get() = when {
            ksuVersion == null -> ""
            !kernelVersion.isGKI() -> ksuApp.getString(R.string.home_working_mode_builtin)
            lkmMode == true -> ksuApp.getString(R.string.home_working_mode_lkm)
            lkmMode == false -> ksuApp.getString(R.string.home_working_mode_builtin)
            else -> ""
        }

    val isVersionMismatch: Boolean
        get() = isManager && (kernelUAPIVersion != managerUAPIVersion || ksuVersion?.toUInt()?.toLong() != currentManagerVersionCode)

    val showVersionMismatchWarning: Boolean
        get() = isVersionMismatch && isVersionSpoofSupported && isVersionSpoofed &&
            !hideVersionMismatchWarning

    val showRootWarning: Boolean
        get() = ksuVersion != null && !isRootAvailable

    val showManagerPrBuildWarning: Boolean
        get() = isManager && isManagerPrBuild

    val hasUpdate: Boolean
        get() = latestVersionInfo.versionCode > currentManagerVersionCode

    val showCiUpdatePrompt: Boolean
        get() = updateProgress?.isBlocking != true

    val showReleaseUpdatePrompt: Boolean
        get() = updateProgress?.isBlocking != true

    /**
     * 主页「发现新版本」提示卡是否真的会有内容。
     *
     * 卡片内部靠 RevealAnimatedVisibility 控制显隐，不可见时不产生任何布局节点；
     * 如果外层 LazyColumn 仍然为它建一个 item，这个 0 高度条目照样会被 spacedBy
     * 在上下各加一段间距，把相邻卡片之间的距离撑成两倍。所以调用方要按这个值
     * 决定是否添加 item，而不是只判断 [checkUpdateEnabled]。
     */
    val showUpdateCard: Boolean
        get() = checkUpdateEnabled && hasUpdate && showReleaseUpdatePrompt

    /** 统计卡片行三项计数任一有值才有内容；全为 null 时不应生成该 item（理由同 [showUpdateCard]）。 */
    val hasStats: Boolean
        get() = superuserCount != null || moduleCount != null || kpmCount != null
}

@Immutable
data class HomeActions(
    val onInstallClick: () -> Unit,
    val onOpenUrl: (String) -> Unit,
    val onJailbreakClick: () -> Unit = {},
    val onSuperuserClick: () -> Unit = {},
    val onModuleClick: () -> Unit = {},
    val onKpmClick: () -> Unit = {},
    val onReleaseUpdateClick: () -> Unit = {},
    /** 点击「发现新版」卡片打开更新日志弹窗时调用，用于提前预热下载线路排序。 */
    val onReleaseUpdatePreload: () -> Unit = {},
    val onOpenVersionSpoof: () -> Unit = {},
    val onOpenAi: () -> Unit = {},
    val onOpenDonate: () -> Unit = {},
    val onOpenHideEnv: () -> Unit = {},
    // 主页左上角商店按钮：指模块商店（模块生态版的主入口），不再进主题商店。
    val onOpenModuleStore: () -> Unit = {},
    /** 点击「内嵌 LKM 有可用更新」横幅：默认走一键更新，条件不满足时由实现方回退到安装页。 */
    val onLkmUpdateClick: () -> Unit = onInstallClick,
)

private val LKM_REV_SUFFIX = Regex("""\+lkm\.([0-9a-fA-F]{6,40})\s*$""")

/**
 * 从内核完整版本串里取 LKM 指纹：`v4.3.0-abcd1234@ci+lkm.b44da79c` -> `b44da79c`。
 *
 * 取不到就返回空串（旧内核没有该后缀、无 .git 构建、或者用户开了版本伪装把整串换掉了），
 * 调用方据此退回「比版本号」的老逻辑，不会因为缺指纹就漏掉真正必要的更新提示。
 */
internal fun parseLkmRev(fullVersion: String?): String =
    fullVersion?.trim()?.let { LKM_REV_SUFFIX.find(it)?.groupValues?.get(1) }.orEmpty()
