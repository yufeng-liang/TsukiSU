package com.sukisu.ultra.ui.screen.home

import androidx.compose.ui.platform.LocalConfiguration
import com.sukisu.ultra.data.column.ColumnProgressEntry
import androidx.compose.foundation.background
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import java.io.File
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.KernelVersion
import com.sukisu.ultra.Natives
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.ModuleEcoBadge
import com.sukisu.ultra.ui.component.WarningLevel
import com.sukisu.ultra.ui.component.HomeCardStickerOverlays
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.component.miuix.WarningCard
import com.sukisu.ultra.ui.component.rebootlistpopup.RebootListPopupMiuix
import com.sukisu.ultra.ui.component.statustag.StatusTag
import com.sukisu.ultra.ai.api.AiFeatureBridge
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ai.api.UiSemanticColors
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.backgroundAwareCardColors
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.HomeLayout
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.drawPainterCover
import com.sukisu.ultra.ui.util.module.LatestVersionInfo
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import androidx.compose.ui.draw.alpha
import com.sukisu.ultra.ui.component.background.DynamicWallpaperBackground
import com.sukisu.ultra.ui.theme.AiAssistantMaterialTheme
import com.sukisu.ultra.ui.theme.LocalDynamicWallpaperActive
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import com.sukisu.ultra.ui.component.miuix.TopBarIconButton
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.isDynamicColor
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.sukisu.ultra.ui.util.stableSystemBars
import com.sukisu.ultra.ui.util.stableNavigationBars
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents

@Composable
fun HomePagerMiuix(
    state: HomeUiState,
    actions: HomeActions,
    bottomInnerPadding: Dp,
    isCurrentPage: Boolean = true,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val enableBlur = LocalEnableBlur.current
    val backdrop = rememberBlurBackdrop(enableBlur, registerForOverlays = isCurrentPage)
    val blurActive = backdrop != null
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val barColor = if (blurActive || hasCustomBackground) Color.Transparent else colorScheme.surface
    AppScaffold(
        containerColor = if (hasCustomBackground) Color.Transparent else colorScheme.surface,
        topBar = {
            TopBar(
                title = customText(CustomTextKey.HOME_TITLE),
                scrollBehavior = scrollBehavior,
                backdrop = backdrop,
                barColor = barColor,
                onOpenModuleStore = actions.onOpenModuleStore,
            )
        },
        popupHost = { },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents.only(WindowInsetsSides.Horizontal)
    ) { innerPadding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxHeight()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .padding(horizontal = 12.dp),
                contentPadding = innerPadding,
                overscrollEffect = null,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item(key = "status") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(modifier = Modifier.padding(top = 12.dp)) {
                            StatusCard(
                                state = state,
                                actions = actions,
                            )
                        }
                        // 发现新版与下载/校验/安装共用一个卡片槽位：同一高度、同一位置，
                        // 状态切换时不会让下方内容上下跳动；进度存在时优先展示进度卡。
                        // 与状态卡放在同一 item 内，才能用 RevealAnimatedVisibility 展开/收起，
                        // 同时避免隐藏时 LazyColumn 的 spacedBy 多留一条空白间距。
                        RevealAnimatedVisibility(
                            visible = state.updateProgress != null || state.showUpdateCard,
                        ) {
                            if (state.updateProgress != null) {
                                UpdateProgressCard(state = state)
                            } else {
                                UpdateCard(state = state, actions = actions)
                            }
                        }
                    }
                }
                if (state.showVersionMismatchWarning) {
                    item(key = "warnVersionSpoof") {
                        WarningCard(
                            customText(CustomTextKey.HOME_WARN_VERSION_SPOOF),
                            onClick = actions.onOpenVersionSpoof,
                        )
                    }
                }
                if (!state.hideHomeWarnings) {
                    if (state.showManagerPrBuildWarning && state.showFullStatus) {
                        item(key = "warnPrBuild") {
                            WarningCard(customText(CustomTextKey.HOME_WARN_PR_BUILD), level = WarningLevel.Notice)
                        }
                    }
                    if (state.requiresNewKernel && state.showFullStatus) {
                        item(key = "warnRequireKernel") {
                            WarningCard(
                                customText(
                                    when {
                                        state.canOneClickKernelUpdate -> CustomTextKey.HOME_WARN_REQUIRE_KERNEL_ONE_CLICK
                                        state.canInstallKernelUpdate -> CustomTextKey.HOME_WARN_REQUIRE_KERNEL
                                        else -> CustomTextKey.HOME_WARN_REQUIRE_KERNEL_GKI
                                    }
                                ),
                                onClick = when {
                                    state.canOneClickKernelUpdate -> actions.onLkmUpdateClick
                                    state.canInstallKernelUpdate -> actions.onInstallClick
                                    else -> null
                                }
                            )
                        }
                    }
                    if (state.requiresNewManager) {
                        item(key = "warnRequireManager") {
                            WarningCard(
                                customText(CustomTextKey.HOME_WARN_REQUIRE_MANAGER)
                            )
                        }
                    }
                    if (state.showLkmUpdate && state.showFullStatus) {
                        item(key = "warnLkmUpdate") {
                            WarningCard(
                                message = customText(CustomTextKey.HOME_WARN_LKM_UPDATE),
                                level = WarningLevel.Notice,
                                onClick = actions.onLkmUpdateClick,
                            )
                        }
                    }
                }
                if (state.showRootWarning) {
                    item(key = "warnRootFailed") {
                        WarningCard(customText(CustomTextKey.HOME_WARN_ROOT_FAILED))
                    }
                }
                if (state.isPreviewMode && !state.hideHomeWarnings) {
                    item(key = "warnPreviewMode") {
                        WarningCard(customText(CustomTextKey.HOME_WARN_PREVIEW_MODE), level = WarningLevel.Notice)
                    }
                }
                if (state.showAiHomeCard && AiFeatureBridge.isAvailable) {
                    item(key = "aiHomeCard") {
                        // Miuix 页面用 Miuix 变体：卡片圆角、底色、按钮都跟随 MiuixTheme。
                        AiFeatureBridge.HomeCardMiuix(onOpenChat = actions.onOpenAi)
                    }
                }
                if (state.hideEnvCard != null) {
                    item(key = "hideEnvCard") {
                        // Miuix 专属实现：外壳用 AppCard（跟其它 miuix 卡片同一套圆角与底色），
                        // 文字与进度条用 miuix 的颜色令牌，不再借用 MD3 卡片。
                        HideEnvCardMiuix(
                            entry = state.hideEnvCard,
                            runningCount = state.hideEnvRunningCount,
                            done = state.hideEnvCardDone,
                            onClick = actions.onOpenHideEnv,
                        )
                    }
                }
                if (state.hasStats) {
                    item(key = "statsRow") {
                        StatsRow(state = state, actions = actions)
                    }
                }
                item(key = "infoCard") {
                    InfoCard(
                        systemInfo = state.systemInfo,
                        showFullStatus = state.showFullStatus,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item(key = "supportLinks") {
                    SupportLinks(
                        onOpenUrl = actions.onOpenUrl,
                        onOpenDonate = actions.onOpenDonate,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item(key = "bottomSpacer") {
                    Spacer(
                        Modifier.height(
                            bottomInnerPadding + if (!Natives.isFullFeatured())
                                WindowInsets.stableNavigationBars.asPaddingValues().calculateBottomPadding() else 0.dp
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateCard(
    state: HomeUiState,
    actions: HomeActions,
) {
    val newVersion = state.latestVersionInfo
    val changelogTitle = stringResource(id = R.string.module_changelog)
    val updateText = stringResource(id = R.string.module_update)
    val emptyChangelog = stringResource(id = R.string.update_progress_empty_changelog)
    val detail = LocalContext.current.updateFoundDetailText(newVersion)
    val updateDialog = rememberConfirmDialog(onConfirm = { actions.onReleaseUpdateClick() })

    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = HomeUpdateCardHeight),
        cornerRadius = CardDefaults.CornerRadius,
        insideMargin = PaddingValues(0.dp),
        colors = backgroundAwareCardColors(),
        onClick = {
            actions.onReleaseUpdatePreload()
            updateDialog.showConfirm(
                title = changelogTitle,
                content = newVersion.changelog.ifEmpty { emptyChangelog },
                markdown = newVersion.changelog.isNotEmpty(),
                confirm = updateText,
            )
        },
        showIndication = true,
        pressFeedbackType = PressFeedbackType.Sink,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = HomeUpdateCardHeight)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.update_card_found_version, newVersion.versionCode),
                        modifier = Modifier.weight(1f, fill = false),
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurfaceContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (newVersion.isPrerelease) {
                        Box(
                            modifier = Modifier
                                .background(colorScheme.secondaryContainer, RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.update_card_prerelease_badge),
                                style = MiuixTheme.textStyles.footnote2,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSecondaryContainer,
                                maxLines = 1,
                            )
                        }
                    }
                }
                if (detail.isNotEmpty()) {
                    Text(
                        text = detail,
                        style = MiuixTheme.textStyles.footnote1,
                        fontFamily = FontFamily.Monospace,
                        color = colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = stringResource(R.string.update_card_view_changelog),
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Update),
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(34.dp),
            )
        }
    }
}

/**
 * Live self-update card under the status hero. It replaces the update prompt
 * while a download runs, then switches to install/restart wording. Miuix:
 * standard AppCard surface, 16 dp content padding and the library's own
 * progress indicators.
 */
@Composable
private fun UpdateProgressCard(state: HomeUiState) {
    val progress = state.updateProgress ?: return
    val failed = progress.stage == UpdateStage.FAILED
    val settled = progress.stage == UpdateStage.COMPLETED ||
        progress.stage == UpdateStage.AWAITING_USER
    val paused = progress.isPaused
    val showsFill = progress.stage == UpdateStage.DOWNLOADING || paused
    val titleColor = when {
        failed -> colorScheme.error
        settled -> colorScheme.onSecondaryContainer
        else -> colorScheme.onSurfaceContainer
    }
    val detailColor = when {
        failed -> colorScheme.error
        settled -> colorScheme.onSecondaryContainer.copy(alpha = 0.75f)
        else -> colorScheme.onSurfaceVariantSummary
    }
    val cardColors = when {
        failed -> backgroundAwareCardColors(
            color = colorScheme.errorContainer,
            contentColor = colorScheme.onErrorContainer,
        )

        settled -> backgroundAwareCardColors(
            color = colorScheme.secondaryContainer,
            contentColor = colorScheme.onSecondaryContainer,
        )

        else -> backgroundAwareCardColors()
    }
    val fillColor = if (paused) {
        colorScheme.primary.copy(alpha = 0.10f)
    } else {
        colorScheme.primary.copy(alpha = 0.18f)
    }
    val targetFraction = if (showsFill && progress.percent != null) {
        (progress.percent ?: 0) / 100f
    } else {
        0f
    }
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        label = "UpdateCardFillMiuix",
    )
    val emptyChangelog = stringResource(R.string.update_progress_empty_changelog)
    val changelogTitle = stringResource(R.string.module_changelog)
    val closeText = stringResource(R.string.close)
    val changelogDialog = rememberConfirmDialog()
    val deleteTitle = stringResource(R.string.update_delete_confirm_title)
    val deleteContent = stringResource(R.string.update_delete_confirm_content)
    val deleteLabel = stringResource(R.string.update_action_delete)
    val deleteDialog = rememberConfirmDialog(onConfirm = { ManagerUpdateController.delete() })
    val openChangelog: () -> Unit = {
        val log = progress.targetChangelog.trim()
        changelogDialog.showConfirm(
            title = changelogTitle,
            content = log.ifEmpty { emptyChangelog },
            markdown = log.isNotEmpty(),
            confirm = closeText,
            hideDismiss = true,
        )
    }
    val hasActions = progress.canPause || progress.canResume || progress.canInstallManually || progress.canDismiss
    val detailText = updateProgressDetail(progress)
    val channelText = updateProgressChannelLine(progress)

    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = HomeUpdateCardHeight),
        cornerRadius = CardDefaults.CornerRadius,
        insideMargin = PaddingValues(0.dp),
        colors = cardColors,
        onClick = openChangelog,
        showIndication = true,
        pressFeedbackType = PressFeedbackType.Sink,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = HomeUpdateCardHeight)
                .drawBehind {
                    val fraction = animatedFraction.coerceIn(0f, 1f)
                    val fillWidth = size.width * fraction
                    if (fillWidth > 0f) {
                        drawRect(
                            color = fillColor,
                            size = Size(fillWidth, size.height),
                        )
                        // 填充前沿留一段向内的柔和高光，让进度边界更有速度感，而不是生硬的色块。
                        if (showsFill && fraction < 1f) {
                            val edgeWidth = 20.dp.toPx().coerceAtMost(fillWidth)
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        fillColor.copy(alpha = (fillColor.alpha * 1.7f).coerceAtMost(0.34f)),
                                    ),
                                    startX = fillWidth - edgeWidth,
                                    endX = fillWidth,
                                ),
                                topLeft = Offset(fillWidth - edgeWidth, 0f),
                                size = Size(edgeWidth, size.height),
                            )
                        }
                    }
                },
            propagateMinConstraints = true,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = updateProgressTitle(progress),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = UpdateCardActionSlotWidth + 8.dp),
                        style = MiuixTheme.textStyles.body1.copy(
                            lineHeightStyle = UpdateCardTopAlignedLineHeight,
                        ),
                        fontWeight = FontWeight.Medium,
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.matchParentSize(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(UpdateCardActionSlotWidth)
                                .wrapContentHeight(unbounded = true, align = Alignment.Top),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                        when {
                            failed -> Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.ErrorBold),
                                contentDescription = null,
                                tint = colorScheme.error,
                                modifier = Modifier.size(24.dp),
                            )

                            settled -> Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.CheckCircle),
                                contentDescription = null,
                                tint = if (isInDarkTheme()) UiSemanticColors.SuccessDark else UiSemanticColors.SuccessLight,
                                modifier = Modifier.size(24.dp),
                            )

                            showsFill && progress.percent != null -> Text(
                                text = "${progress.percent}%",
                                style = MiuixTheme.textStyles.body1.copy(
                                    lineHeightStyle = UpdateCardTopAlignedLineHeight,
                                    fontSize = 22.sp,
                                ),
                                fontWeight = FontWeight.Bold,
                                color = if (paused) detailColor else colorScheme.primary,
                                maxLines = 1,
                            )

                            // 校验、安装以及总量未知的下载阶段没有百分比，给一个持续转动的指示器，
                            // 避免用户看着静态图标以为任务卡住了。
                            progress.isRunning -> InfiniteProgressIndicator(
                                size = 24.dp,
                                color = colorScheme.primary,
                            )

                            else -> Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Download),
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
                }
                if (detailText != null || channelText != null || hasActions) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            detailText?.let { detail ->
                                Text(
                                    text = detail,
                                    style = MiuixTheme.textStyles.footnote1,
                                    fontFamily = FontFamily.Monospace,
                                    color = detailColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            channelText?.let { channel ->
                                Text(
                                    text = channel,
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = detailColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (hasActions) {
                            Row(
                                modifier = Modifier.widthIn(min = UpdateCardActionSlotWidth),
                                horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                when {
                                    progress.canPause -> {
                                        IconButton(
                                            onClick = { ManagerUpdateController.pause() },
                                            modifier = Modifier.size(40.dp),
                                        ) {
                                            Icon(
                                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Pause),
                                                contentDescription = stringResource(R.string.update_action_pause),
                                                tint = colorScheme.onSurfaceContainer,
                                                modifier = Modifier.size(22.dp).offset(y = 3.dp),
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                deleteDialog.showConfirm(
                                                    title = deleteTitle,
                                                    content = deleteContent,
                                                    confirm = deleteLabel,
                                                    destructive = true,
                                                )
                                            },
                                            modifier = Modifier.size(40.dp),
                                        ) {
                                            Icon(
                                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                                                contentDescription = deleteLabel,
                                                tint = colorScheme.error,
                                                modifier = Modifier.size(22.dp).offset(y = 3.dp),
                                            )
                                        }
                                    }

                                    progress.canResume -> {
                                        IconButton(
                                            onClick = { ManagerUpdateController.resume() },
                                            modifier = Modifier.size(40.dp),
                                        ) {
                                            Icon(
                                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                                                contentDescription = stringResource(R.string.update_action_resume),
                                                tint = colorScheme.primary,
                                                modifier = Modifier.size(22.dp).offset(y = 3.dp),
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                deleteDialog.showConfirm(
                                                    title = deleteTitle,
                                                    content = deleteContent,
                                                    confirm = deleteLabel,
                                                    destructive = true,
                                                )
                                            },
                                            modifier = Modifier.size(40.dp),
                                        ) {
                                            Icon(
                                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Delete),
                                                contentDescription = deleteLabel,
                                                tint = colorScheme.error,
                                                modifier = Modifier.size(22.dp).offset(y = 3.dp),
                                            )
                                        }
                                    }

                                    else -> {
                                        if (progress.canInstallManually) {
                                            // 安装是这里唯一会跳出「查看进度」语义的关键动作，保留文字按钮，
                                            // 暂停/继续/删除仍保持纯图标。
                                            TextButton(
                                                text = stringResource(R.string.install),
                                                onClick = { ManagerUpdateController.retryInstall() },
                                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                            )
                                        }
                                        if (progress.canDismiss) {
                                            IconButton(
                                                onClick = { ManagerUpdateController.dismiss() },
                                                modifier = Modifier.size(40.dp),
                                            ) {
                                                Icon(
                                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Close),
                                                    contentDescription = stringResource(R.string.close),
                                                    tint = detailColor,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBar(
    title: String,
    scrollBehavior: ScrollBehavior,
    backdrop: LayerBackdrop?,
    barColor: Color,
    onOpenModuleStore: () -> Unit = {},
) {
    val barColor = if (backdrop != null || LocalBackgroundImagePath.current.isNotEmpty()) {
        Color.Transparent
    } else {
        colorScheme.surface
    }
    BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
        TopAppBar(
            color = barColor,
            title = customText(CustomTextKey.HOME_TITLE),
            navigationIcon = {
                TopBarIconButton(onClick = onOpenModuleStore) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Store),
                        contentDescription = customText(CustomTextKey.PAGE_MODULE_REPO),
                        tint = colorScheme.onBackground
                    )
                }
            },
            actions = {
                RebootListPopupMiuix(backdrop = backdrop)
            },
            scrollBehavior = scrollBehavior
        )
        EcoBadgeOverlay(scrollBehavior)
    }
}

/**
 * 大标题「SukiSU」右侧的「模块生态版」标签。
 *
 * miuix 的 TopAppBar 标题槽只收 String（0.9.4），塞不进 composable，所以用覆盖层贴在
 * 大标题结尾：摆放复刻 miuix 的布局约定（TopAppBarDefaults 公开常量：水平 [TopAppBarDefaults.TitlePadding]
 * 起、顶部 [TopAppBarDefaults.CollapsedHeight] 起），滚动时跟随大标题的位移与淡出曲线；
 * 折叠后顶栏改用居中的小标题，标签随之完全隐藏。升级 miuix 时需核对这几条布局约定。
 */
@Composable
private fun EcoBadgeOverlay(scrollBehavior: ScrollBehavior) {
    val appName = stringResource(R.string.app_name)
    val textMeasurer = rememberTextMeasurer()
    val titleStyle = MiuixTheme.textStyles.title1
    val titleLayout = remember(appName, titleStyle) {
        textMeasurer.measure(AnnotatedString(appName), titleStyle)
    }
    val density = LocalDensity.current
    val badgeOffsetX = with(density) {
        TopAppBarDefaults.TitlePadding + titleLayout.size.width.toDp() + 10.dp
    }
    val badgeOffsetY = with(density) {
        // TopAppBar 自己吃掉了 systemBars 顶部 inset，大标题顶 = 状态栏高 + CollapsedHeight；
        // 徽标在大标题行内垂直居中，徽标实高约 27dp（14sp 字号 + 上下 4dp 内边距）。
        WindowInsets.stableSystemBars.asPaddingValues().calculateTopPadding() +
                TopAppBarDefaults.CollapsedHeight +
                ((titleLayout.size.height.toDp() - 27.dp).coerceAtLeast(0.dp) / 2)
    }
    ModuleEcoBadge(
        modifier = Modifier
            .offset(x = badgeOffsetX, y = badgeOffsetY)
            .graphicsLayer {
                alpha = 1f - ((scrollBehavior.state.collapsedFraction * 3f).coerceIn(0f, 1f))
                translationY = scrollBehavior.state.heightOffset
            },
    )
}

@Composable
private fun StatusCard(
    state: HomeUiState,
    actions: HomeActions,
) {
    val onClick = {
        if (!state.isLateLoadMode) {
            actions.onInstallClick()
        }
    }
    when {
        state.ksuVersion != null && state.homeLayout == HomeLayout.IMMERSIVE -> ImmersiveStatusCardMiuix(
            state = state,
            onClick = onClick,
        )

        state.ksuVersion != null -> ActiveStatusCard(state = state, onClick = onClick)
        else -> InactiveStatusCard(
            state = state,
            actions = actions,
            notInstalled = state.kernelVersion.isSupported(),
            onClick = onClick,
        )
    }
}

@Composable
private fun ActiveStatusCard(
    state: HomeUiState,
    onClick: () -> Unit,
) {
    val isDark = isInDarkTheme()
    val accentColor = if (isDark) UiSemanticColors.SuccessDark else UiSemanticColors.SuccessLight
    val tagBackground = if (isDark) UiSemanticColors.SuccessTagDark else UiSemanticColors.SuccessTagLight
    val tagContent = if (isDark) UiSemanticColors.OnSuccessTagDark else UiSemanticColors.OnSuccessTagLight
    // 工作模式标签（LKM / 内置）：浅色模式与模块生态版徽标、自定义 LKM 标签一样用白字，深色模式保留墨绿字。
    val accentTagContent = if (isDark) UiSemanticColors.SuccessContent else UiSemanticColors.OnSuccessTagLight
    val workingMode = state.workingModeLabel.takeIf { it.isNotEmpty() }

    val heroConfiguration = LocalConfiguration.current
    val heroDensity = LocalDensity.current
    val heroMaxWidthPx = with(heroDensity) {
        heroConfiguration.screenWidthDp.dp.roundToPx().coerceAtLeast(1)
    }
    val heroMaxHeightPx = with(heroDensity) {
        heroConfiguration.screenHeightDp.dp.roundToPx().coerceAtLeast(1)
    }
    val cardImagePainter = state.homeCardImagePath.takeIf { it.isNotEmpty() }?.let { path ->
        val context = LocalContext.current
        val request = remember(context, path, heroMaxWidthPx, heroMaxHeightPx) {
            ImageRequest.Builder(context)
                .data(File(path))
                .crossfade(true)
                .size(heroMaxWidthPx, heroMaxHeightPx)
                .build()
        }
        rememberAsyncImagePainter(
            model = request,
            contentScale = ContentScale.Crop,
        )
    }

    var dynamicCardFailed by remember(
        state.dynamicHomeCardPath,
        state.dynamicHomeCardUpdatedAt,
    ) { mutableStateOf(false) }
    val dynamicCardPath = state.dynamicHomeCardPath.takeIf { it.isNotEmpty() && !dynamicCardFailed }
    val hasCardImage = dynamicCardPath != null || cardImagePainter != null
    val showingDynamicMedia = dynamicCardPath != null || LocalDynamicWallpaperActive.current
    val dynamicBorderColor = if (isDark) {
        Color.White.copy(alpha = 0.28f)
    } else {
        colorScheme.onSurface.copy(alpha = 0.12f)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .squircleClip(cornerRadius = CardDefaults.CornerRadius)
            .then(
                if (showingDynamicMedia) {
                    Modifier.squircleBorder(
                        width = 1.dp,
                        color = dynamicBorderColor,
                        cornerRadius = CardDefaults.CornerRadius,
                    )
                } else {
                    Modifier
                }
            )
    ) {
        if (dynamicCardPath != null) {
            key(dynamicCardPath, state.dynamicHomeCardUpdatedAt) {
                DynamicWallpaperBackground(
                    path = dynamicCardPath,
                    muted = true,
                    transform = state.dynamicHomeCardTransform,
                    fps = state.dynamicPlaybackFps,
                    speed = state.dynamicPlaybackSpeed,
                    modifier = Modifier.matchParentSize(),
                    onError = { dynamicCardFailed = true },
                )
            }
        }
        AppCard(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (dynamicCardPath == null && cardImagePainter != null) {
                        Modifier.drawPainterCover(cardImagePainter)
                    } else {
                        Modifier
                    }
                ),
            colors = CardDefaults.defaultColors(
                color = if (hasCardImage) {
                    Color.Transparent
                } else {
                    backgroundAwareColor(
                        when {
                            isDynamicColor -> colorScheme.secondaryContainerVariant
                            isDark -> UiSemanticColors.SuccessContainerDark
                            else -> UiSemanticColors.SuccessContainerLight
                        }
                    )
                }
            ),
            onClick = onClick,
            showIndication = !state.isLateLoadMode,
            pressFeedbackType = PressFeedbackType.Tilt
        ) {
        BoxWithConstraints {
            if (!(hasCardImage && state.hideHomeCardDecoration)) {
                Icon(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(27.dp, 31.dp)
                        .size(150.dp),
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.CheckCircle),
                    tint = accentColor,
                    contentDescription = null
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 188.dp)
                    .padding(22.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (workingMode != null) {
                        StatusTag(
                            label = workingMode,
                            contentColor = accentTagContent,
                            backgroundColor = accentColor,
                        )
                    }
                    if (state.showCustomLkmBadge) {
                        StatusTag(
                            label = customText(CustomTextKey.HOME_TAG_LKM),
                            contentColor = tagContent,
                            backgroundColor = tagBackground,
                        )
                    }
                    if (state.isSafeMode) {
                        StatusTag(
                            label = customText(CustomTextKey.HOME_TAG_SAFEMODE),
                            contentColor = colorScheme.onErrorContainer,
                            backgroundColor = colorScheme.errorContainer,
                        )
                    }
                    if (state.isLateLoadMode) {
                        StatusTag(
                            label = stringResource(id = R.string.jailbreak_mode),
                            contentColor = colorScheme.onErrorContainer,
                            backgroundColor = colorScheme.errorContainer,
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!(hasCardImage && state.hideHomeCardStatusText)) {
                        Text(
                            text = customText(CustomTextKey.HOME_STATUS_WORKING),
                            fontSize = 36.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = stringResource(
                                R.string.home_working_version,
                                "${state.ksuVersion}-${state.kernelUAPIVersion}"
                            ),
                            style = MiuixTheme.textStyles.body2,
                            fontFamily = FontFamily.Monospace,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            HomeCardStickerOverlays(
                stickers = state.homeCardStickers,
                cardWidth = maxWidth,
            )
        }
    }
    }
}

@Composable
private fun InactiveStatusCard(
    state: HomeUiState,
    actions: HomeActions,
    notInstalled: Boolean,
    onClick: () -> Unit,
) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        // 未安装/未激活是一張需要被看见的卡：动态取色下用错误色容器，静态主题保持原样。
        colors = if (isDynamicColor) {
            backgroundAwareCardColors(
                color = colorScheme.errorContainer,
                contentColor = colorScheme.onErrorContainer,
            )
        } else {
            backgroundAwareCardColors()
        },
        onClick = onClick,
        showIndication = !state.isLateLoadMode,
        pressFeedbackType = PressFeedbackType.Tilt
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 188.dp)
                .padding(22.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.ErrorBold),
                    contentDescription = null,
                    tint = colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (notInstalled) {
                        customText(CustomTextKey.HOME_STATUS_INSTALL_HINT)
                    } else {
                        stringResource(R.string.home_unsupported_reason)
                    },
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.error,
                )
            }
            Text(
                text = stringResource(if (notInstalled) R.string.home_not_installed else R.string.home_unsupported),
                modifier = Modifier.padding(vertical = 12.dp),
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
            )
            if (notInstalled) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(
                        text = customText(CustomTextKey.HOME_BTN_INSTALL),
                        onClick = actions.onInstallClick,
                        colors = ButtonDefaults.textButtonColorsPrimary()
                    )
                    if (state.isSELinuxPermissive) {
                        TextButton(
                            text = stringResource(R.string.home_jailbreak),
                            onClick = actions.onJailbreakClick,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsRow(
    state: HomeUiState,
    actions: HomeActions,
) {
    val tiles = buildList {
        state.superuserCount?.let { add(Triple(it, R.string.superuser, actions.onSuperuserClick)) }
        state.moduleCount?.let { add(Triple(it, R.string.module, actions.onModuleClick)) }
        state.kpmCount?.let { add(Triple(it, R.string.kpm_title, actions.onKpmClick)) }
    }
    if (tiles.isEmpty()) return

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        tiles.forEach { (count, label, onClick) ->
            AppCard(
                modifier = Modifier.weight(1f),
                colors = backgroundAwareCardColors(),
                onClick = onClick,
                showIndication = true,
                pressFeedbackType = PressFeedbackType.Sink
            ) {
                Column(
                    modifier = Modifier
                        .height(88.dp)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = count.toString(),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurface,
                    )
                    val labelText = when (label) {
                        R.string.superuser -> customText(CustomTextKey.HOME_STATS_SUPERUSER)
                        R.string.module -> customText(CustomTextKey.HOME_STATS_MODULE)
                        else -> stringResource(label)
                    }
                    Text(
                        text = labelText,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                        color = colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SupportLinks(
    onOpenUrl: (String) -> Unit,
    onOpenDonate: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val learnMoreUrl = stringResource(R.string.home_learn_kernelsu_url)

    AppCard(
        modifier = modifier,
        colors = backgroundAwareCardColors(),
    ) {
        ArrowPreference(
            title = stringResource(R.string.home_support_developer),
            summary = stringResource(R.string.home_support_developer_summary),
            startAction = {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.FavoritesFill),
                    contentDescription = stringResource(R.string.home_support_developer),
                    modifier = Modifier.padding(end = 6.dp),
                    tint = colorScheme.onBackground,
                )
            },
            onClick = onOpenDonate,
        )
        ArrowPreference(
            title = stringResource(R.string.home_learn_kernelsu),
            summary = stringResource(R.string.home_click_to_learn_kernelsu),
            startAction = {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Book),
                    contentDescription = stringResource(R.string.home_learn_kernelsu),
                    modifier = Modifier.padding(end = 6.dp),
                    tint = colorScheme.onBackground,
                )
            },
            onClick = { onOpenUrl(learnMoreUrl) },
        )
    }
}

@Composable
private fun SpecSheet(
    rows: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    AppCard(
        modifier = modifier.fillMaxWidth(),
        colors = backgroundAwareCardColors(),
    ) {
        // 行直接贴卡片边缘：按住的底色才能铺满整卡宽度，再由卡片圆角裁掉外侧
        Column {
            rows.forEachIndexed { index, (label, value) ->
                if (index > 0) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
                // 按住时整行高亮：这些行本来没有点击行为，但长按复制需要看得见的按压反馈
                var pressed by remember { mutableStateOf(false) }
                // 首行只圆上两角、末行只圆下两角，中间行直角，轮廓与卡片重合，高亮不会溢出卡片
                val rowShape = RoundedCornerShape(
                    topStart = if (index == 0) CardDefaults.CornerRadius else 0.dp,
                    topEnd = if (index == 0) CardDefaults.CornerRadius else 0.dp,
                    bottomEnd = if (index == rows.lastIndex) CardDefaults.CornerRadius else 0.dp,
                    bottomStart = if (index == rows.lastIndex) CardDefaults.CornerRadius else 0.dp,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(rowShape)
                        .background(
                            if (pressed) colorScheme.onSurface.copy(alpha = 0.10f)
                            else Color.Transparent
                        )
                        // 长按整行把那行的值复制到剪贴板，排障时直接贴出来
                        .pointerInput(value) {
                            detectTapGestures(
                                onPress = {
                                    pressed = true
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        pressed = false
                                    }
                                },
                                onLongPress = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    copySystemInfoValue(context, value)
                                },
                            )
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = label,
                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurface,
                    )
                    Text(
                        text = value,
                        modifier = Modifier.weight(1f),
                        style = MiuixTheme.textStyles.footnote1,
                        fontFamily = FontFamily.Monospace,
                        color = colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoCard(
    systemInfo: SystemInfo,
    modifier: Modifier = Modifier,
    showFullStatus: Boolean = true,
) {
    val selinuxDisplay = when (systemInfo.selinuxStatus) {
        "Enforcing" -> stringResource(R.string.selinux_status_enforcing)
        "Permissive" -> stringResource(R.string.selinux_status_permissive)
        "Disabled" -> stringResource(R.string.selinux_status_disabled)
        else -> stringResource(R.string.selinux_status_unknown)
    }
    val seccompDisplay = when (systemInfo.seccompStatus) {
        -1 -> stringResource(R.string.seccomp_status_not_supported)
        0 -> stringResource(R.string.seccomp_status_disabled)
        1 -> stringResource(R.string.seccomp_status_strict)
        2 -> stringResource(R.string.seccomp_status_filter)
        else -> stringResource(R.string.seccomp_status_unknown)
    }

    val manualHookText = stringResource(R.string.manual_hook)
    val inlineHookText = stringResource(R.string.inline_hook)
    val tracepointHookText = stringResource(R.string.tracepoint_hook)
    val unknownHookText = stringResource(R.string.selinux_status_unknown)
    val susfsInfo = rememberSusfsInfo(manualHookText, inlineHookText)
    val isSusfsSupported = susfsInfo.status == SusfsStatus.Supported
    val hookTypeLabel = rememberHookTypeLabel(manualHookText, inlineHookText, tracepointHookText, unknownHookText)

    val systemRows = buildList {
        add(customText(CustomTextKey.HOME_INFO_MANAGER_VERSION) to systemInfo.managerVersion)
        add(customText(CustomTextKey.HOME_INFO_MANAGER_PACKAGE) to systemInfo.managerPackageName)
        add(customText(CustomTextKey.HOME_INFO_KERNEL) to systemInfo.kernelVersion)
        if (showFullStatus) {
            if (!systemInfo.kernelFullVersion.isNullOrBlank()) {
                add(customText(CustomTextKey.HOME_INFO_KERNEL_FULL) to systemInfo.kernelFullVersion)
            }
            if (isSusfsSupported) {
                add(stringResource(R.string.home_susfs_version) to susfsInfo.detail)
            } else if (!hookTypeLabel.isNullOrBlank()) {
                add(customText(CustomTextKey.HOME_INFO_HOOK_TYPE) to hookTypeLabel)
            }
            if (!systemInfo.zygiskImplementation.isNullOrBlank()) {
                add(customText(CustomTextKey.HOME_INFO_ZYGISK) to systemInfo.zygiskImplementation)
            }
        }
        add(customText(CustomTextKey.HOME_INFO_DEVICE_MODEL) to systemInfo.deviceModel)
        add(customText(CustomTextKey.HOME_INFO_FINGERPRINT) to systemInfo.fingerprint)
    }
    val securityRows = listOf(
        customText(CustomTextKey.HOME_INFO_SELINUX) to selinuxDisplay,
        customText(CustomTextKey.HOME_INFO_SECCOMP) to seccompDisplay,
    )

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SpecSheet(rows = systemRows)
        SpecSheet(rows = securityRows)
    }
}

@Preview(name = "Activated")
@Composable
private fun StatusCardActivatedPreview() {
    StatusCard(
        state = previewHomeScreenState(ksuVersion = 12345, lkmMode = true),
        actions = HomeActions({}, {})
    )
}

@Preview(name = "Not Activated")
@Composable
private fun StatusCardNotActivatedPreview() {
    StatusCard(state = previewHomeScreenState(ksuVersion = null, lkmMode = null), actions = HomeActions({}, {}))
}

@Preview(name = "Permissive")
@Composable
private fun StatusCardPermissivePreview() {
    StatusCard(
        state = previewHomeScreenState(ksuVersion = null, lkmMode = null, selinuxStatus = "Permissive"),
        actions = HomeActions({}, {})
    )
}

@Preview(name = "Jailbreak")
@Composable
private fun StatusCardJailbreakPreview() {
    StatusCard(
        state = previewHomeScreenState(ksuVersion = 12345, lkmMode = true, isLateLoadMode = true),
        actions = HomeActions({}, {})
    )
}

private val previewSystemInfo = SystemInfo(
    kernelVersion = "6.1.0-android14-0-g1234567",
    managerVersion = "1.0.0 (10000)",
    managerPackageName = "com.sukisu.ultra",
    deviceModel = "Xiaomi 17 Pro Max",
    fingerprint = "Xiaomi/popsicle/popsicle:16/BQ2A.250705.001-BP2A.250605.031.A3/OS3.0.313.0.WPBCNXM:user/release-keys",
    kernelFullVersion = "v4.1.2-abc1234@main",
    selinuxStatus = "Enforcing",
    seccompStatus = 2
)

private val previewUriHandler = object : UriHandler {
    override fun openUri(uri: String) {}
}

@Composable
private fun HomeScreenPreviewContent(
    ksuVersion: Int?,
    lkmMode: Boolean?,
    isSafeMode: Boolean = false,
    isLateLoadMode: Boolean = false,
    selinuxStatus: String = "Enforcing",
) {
    CompositionLocalProvider(LocalUriHandler provides previewUriHandler) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val actions = HomeActions({}, {})
            StatusCard(
                state = previewHomeScreenState(
                    ksuVersion = ksuVersion,
                    lkmMode = lkmMode,
                    isSafeMode = isSafeMode,
                    isLateLoadMode = isLateLoadMode,
                    selinuxStatus = selinuxStatus,
                ),
                actions = actions
            )
            InfoCard(
                systemInfo = previewSystemInfo.copy(selinuxStatus = selinuxStatus),
                showFullStatus = true,
                modifier = Modifier.fillMaxWidth(),
            )
            SupportLinks(
                onOpenUrl = {},
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Preview(name = "Home Activated", showBackground = true)
@Composable
private fun HomeScreenActivatedPreview() {
    HomeScreenPreviewContent(ksuVersion = 12345, lkmMode = true)
}

@Preview(name = "Home Not Activated", showBackground = true)
@Composable
private fun HomeScreenNotActivatedPreview() {
    HomeScreenPreviewContent(ksuVersion = null, lkmMode = null)
}

@Preview(name = "Home Permissive", showBackground = true)
@Composable
private fun HomeScreenPermissivePreview() {
    HomeScreenPreviewContent(ksuVersion = null, lkmMode = null, selinuxStatus = "Permissive")
}

@Preview(name = "Home Jailbreak", showBackground = true)
@Composable
private fun HomeScreenJailbreakPreview() {
    HomeScreenPreviewContent(ksuVersion = 12345, lkmMode = true, isLateLoadMode = true)
}

private fun previewHomeScreenState(
    ksuVersion: Int?,
    lkmMode: Boolean?,
    isSafeMode: Boolean = false,
    isLateLoadMode: Boolean = false,
    selinuxStatus: String = "Enforcing",
) = HomeUiState(
    kernelVersion = KernelVersion(6, 1, 0),
    ksuVersion = ksuVersion,
    lkmMode = lkmMode,
    isLkmBundled = lkmMode == true,
    isManager = true,
    isManagerPrBuild = false,
    requiresNewKernel = false,
    requiresNewManager = false,
    isRootAvailable = ksuVersion != null,
    isSafeMode = isSafeMode,
    isLateLoadMode = isLateLoadMode,
    checkUpdateEnabled = false,
    showFullStatus = true,
    latestVersionInfo = LatestVersionInfo(),
    currentManagerVersionCode = 10000,
    systemInfo = previewSystemInfo.copy(selinuxStatus = selinuxStatus),
    kernelUAPIVersion = 1,
    managerUAPIVersion = 1,
)

/**
 * 主页「隐藏环境进行中」卡片的 Miuix 实现。
 *
 * 与 Material 版信息结构一致（进度 → 专题 → 下一步），但外壳用 miuix 的 AppCard、
 * 颜色全部来自 MiuixTheme，不再在 miuix 页面里嵌一张 MD3 卡片。
 */
@Composable
private fun HideEnvCardMiuix(
    entry: ColumnProgressEntry,
    runningCount: Int,
    done: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fraction = (entry.settledSteps.toFloat() / entry.totalSteps.coerceAtLeast(1)).coerceIn(0f, 1f)
    AppCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            if (done) R.string.home_hide_env_done_title else R.string.home_hide_env_card_title,
                        ),
                        color = MiuixTheme.colorScheme.onSurface,
                        style = MiuixTheme.textStyles.main,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (done) {
                            stringResource(R.string.home_hide_env_done_summary)
                        } else {
                            entry.topicTitle
                        },
                        color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                        style = MiuixTheme.textStyles.body2,
                    )
                }
                Text(
                    text = stringResource(
                        R.string.home_hide_env_card_progress,
                        entry.settledSteps,
                        entry.totalSteps,
                    ),
                    color = MiuixTheme.colorScheme.primary,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                )
            }
            // 进度条只在未完成时出现；完成态下如果又没有「下一步」，底部这一整块
            // （间距 + 空行）都不要画，否则最后一行字会和卡片下边框隔开 18dp。
            val hasNextStep = entry.nextStepTitle.isNotBlank()
            val hasRunningMore = runningCount > 1
            if (!done) {
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .squircleClip(2.dp)
                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.10f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(4.dp)
                            .background(MiuixTheme.colorScheme.primary),
                    )
                }
                Spacer(Modifier.height(8.dp))
            } else if (hasNextStep || hasRunningMore) {
                Spacer(Modifier.height(10.dp))
            }
            if (hasNextStep || hasRunningMore) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasNextStep) {
                        Text(
                            text = stringResource(R.string.home_hide_env_card_next, entry.nextStepTitle),
                            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                            style = MiuixTheme.textStyles.footnote1,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    if (hasRunningMore) {
                        Text(
                            text = stringResource(R.string.home_hide_env_card_more, runningCount - 1),
                            color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                            style = MiuixTheme.textStyles.footnote1,
                        )
                    }
                }
            }
        }
    }
}
