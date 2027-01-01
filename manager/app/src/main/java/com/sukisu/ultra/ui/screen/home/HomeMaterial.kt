package com.sukisu.ultra.ui.screen.home

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import com.sukisu.ultra.ui.component.material.TopBarActionIcon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import com.sukisu.ultra.data.column.ColumnProgressEntry
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.sukisu.ultra.ui.component.Storefront
import com.sukisu.ultra.ui.component.background.DynamicWallpaperBackground
import com.sukisu.ultra.ui.component.material.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.sukisu.ultra.KernelVersion
import com.sukisu.ultra.Natives
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.ModuleEcoBadge
import com.sukisu.ultra.ai.api.AiFeatureBridge
import com.sukisu.ultra.ai.api.UiSemanticColors
import com.sukisu.ultra.ui.component.HomeCardStickerOverlays
import com.sukisu.ultra.ui.component.WarningLevel
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.IconTile
import com.sukisu.ultra.ui.component.material.SegmentedColumn
import com.sukisu.ultra.ui.component.material.SegmentedListItem
import com.sukisu.ultra.ui.component.material.TonalCard
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import com.sukisu.ultra.ui.component.rebootlistpopup.RebootListPopup
import com.sukisu.ultra.ui.component.statustag.StatusTag
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.backgroundAwareColor
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.HomeLayout
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.drawPainterCover
import androidx.compose.ui.draw.alpha
import com.sukisu.ultra.ui.util.module.LatestVersionInfo
import com.sukisu.ultra.ui.theme.LocalDynamicWallpaperActive
import java.io.File
import com.sukisu.ultra.ui.util.stableNavigationBars
import com.sukisu.ultra.ui.util.stableSafeDrawing

private val HeroShape = RoundedCornerShape(28.dp)
private val TileCornerRadius = 22.dp
private val TileShape = RoundedCornerShape(TileCornerRadius)

@Composable
fun HomePagerMaterial(
    state: HomeUiState,
    actions: HomeActions,
    bottomInnerPadding: Dp,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()

    ExpressiveScaffold(
        containerColor = if (hasCustomBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
        topBar = { TopBar(scrollBehavior = scrollBehavior, onOpenModuleStore = actions.onOpenModuleStore) },
        contentWindowInsets = WindowInsets.stableSafeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .padding(innerPadding)
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "status") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatusCard(
                        state = state,
                        actions = actions,
                    )
                    // 发现新版与下载/校验/安装共用一个卡片槽位：同一高度、同一位置，
                    // 状态切换时不会让下方内容上下跳动；进度存在时优先展示进度卡。
                    // 与状态卡放在同一 item 内，才能用 RevealAnimatedVisibility 展开/收起，
                    // 同时避免隐藏时 LazyColumn 的 spacedBy 多留一条空白间距。
                    RevealAnimatedVisibility(
                        visible = state.updateProgress != null || state.showUpdateCard,
                    ) {
                        if (state.updateProgress != null) {
                            UpdateProgressCard(state)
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
                    AiFeatureBridge.HomeCard(onOpenChat = actions.onOpenAi)
                }
            }
            if (state.hideEnvCard != null) {
                item(key = "hideEnvCard") {
                    HideEnvCard(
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
                InfoCard(systemInfo = state.systemInfo, showFullStatus = state.showFullStatus)
            }
            item(key = "supportLinks") {
                SupportLinks(
                    onOpenUrl = actions.onOpenUrl,
                    onOpenDonate = actions.onOpenDonate,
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

@Composable
private fun PrereleaseUpdateBadge() {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = stringResource(R.string.update_card_prerelease_badge),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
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
    val containerColor = MaterialTheme.colorScheme.surfaceBright
    val contentColor = contentColorFor(containerColor)

    TonalCard(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = HomeUpdateCardHeight),
        containerColor = containerColor,
        contentColor = contentColor,
        shape = MaterialTheme.shapes.extraLarge,
        onClick = {
            actions.onReleaseUpdatePreload()
            updateDialog.showConfirm(
                title = changelogTitle,
                content = newVersion.changelog.ifEmpty { emptyChangelog },
                markdown = newVersion.changelog.isNotEmpty(),
                confirm = updateText,
            )
        },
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
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (newVersion.isPrerelease) {
                        PrereleaseUpdateBadge()
                    }
                }
                if (detail.isNotEmpty()) {
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = contentColor.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = stringResource(R.string.update_card_view_changelog),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.Update,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp),
            )
        }
    }
}

/**
 * Live self-update card under the status hero. It replaces the update prompt
 * while a download runs, then switches to install/restart wording. MD3
 * Expressive: tonal surface, extra-large shape, wavy determinate progress and
 * the expressive loading indicator when the size is unknown.
 */
@Composable
private fun UpdateProgressCard(state: HomeUiState) {
    val progress = state.updateProgress ?: return
    val failed = progress.stage == UpdateStage.FAILED
    val settled = progress.stage == UpdateStage.COMPLETED ||
        progress.stage == UpdateStage.AWAITING_USER
    val paused = progress.isPaused
    val showsFill = progress.stage == UpdateStage.DOWNLOADING || paused
    val containerColor = when {
        failed -> MaterialTheme.colorScheme.errorContainer
        settled -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceBright
    }
    val contentColor = contentColorFor(containerColor)
    val fillColor = if (paused) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
    }
    val targetFraction = if (showsFill && progress.percent != null) {
        (progress.percent ?: 0) / 100f
    } else {
        0f
    }
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        label = "UpdateCardFillMaterial",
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

    TonalCard(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = HomeUpdateCardHeight),
        containerColor = containerColor,
        contentColor = contentColor,
        shape = MaterialTheme.shapes.extraLarge,
        onClick = openChangelog,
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
                        // 填充前沿向内的渐隐高光，让进度边界更有动势。
                        if (showsFill && fraction < 1f) {
                            val edgeWidth = 20.dp.toPx().coerceAtMost(fillWidth)
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        fillColor.copy(alpha = (fillColor.alpha * 1.7f).coerceAtMost(0.36f)),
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
                        style = MaterialTheme.typography.titleMedium.copy(
                            lineHeightStyle = UpdateCardTopAlignedLineHeight,
                        ),
                        fontWeight = FontWeight.Bold,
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
                                Icons.Default.Error,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(24.dp),
                            )
                            settled -> Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (isInDarkTheme()) UiSemanticColors.SuccessDark else UiSemanticColors.SuccessLight,
                                modifier = Modifier.size(24.dp),
                            )
                            showsFill && progress.percent != null -> Text(
                                text = "${progress.percent}%",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    lineHeightStyle = UpdateCardTopAlignedLineHeight,
                                    fontSize = 22.sp,
                                ),
                                fontWeight = FontWeight.Bold,
                                color = if (paused) contentColor.copy(alpha = 0.7f) else MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                            )
                            progress.isRunning -> CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.5.dp,
                            )
                            else -> Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(24.dp))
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
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = contentColor.copy(alpha = 0.75f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            channelText?.let { channel ->
                                Text(
                                    text = channel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = contentColor.copy(alpha = 0.7f),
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
                                                painter = androidx.compose.ui.res.painterResource(R.drawable.ic_pause_24),
                                                contentDescription = stringResource(R.string.update_action_pause),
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
                                                Icons.Default.Delete,
                                                contentDescription = deleteLabel,
                                                tint = MaterialTheme.colorScheme.error,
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
                                                Icons.Default.PlayArrow,
                                                contentDescription = stringResource(R.string.update_action_resume),
                                                tint = MaterialTheme.colorScheme.primary,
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
                                                Icons.Default.Delete,
                                                contentDescription = deleteLabel,
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(22.dp).offset(y = 3.dp),
                                            )
                                        }
                                    }

                                    else -> {
                                        if (progress.canInstallManually) {
                                            Button(
                                                onClick = { ManagerUpdateController.retryInstall() },
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                            ) {
                                                Text(stringResource(R.string.install))
                                            }
                                        }
                                        if (progress.canDismiss) {
                                            IconButton(
                                                onClick = { ManagerUpdateController.dismiss() },
                                                modifier = Modifier.size(40.dp),
                                            ) {
                                                Icon(
                                                    Icons.Default.Close,
                                                    contentDescription = stringResource(R.string.close),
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
    scrollBehavior: TopAppBarScrollBehavior? = null,
    onOpenModuleStore: () -> Unit = {},
) {
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val displayTitle = customText(CustomTextKey.HOME_TITLE)
    LargeFlexibleTopAppBar(
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    modifier = Modifier.weight(1f, fill = false),
                    text = displayTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                ModuleEcoBadge()
            }
        },
        navigationIcon = {
            IconButton(onClick = onOpenModuleStore) {
                TopBarActionIcon(
                    imageVector = Icons.Rounded.Storefront,
                    contentDescription = customText(CustomTextKey.PAGE_MODULE_REPO),
                )
            }
        },
        actions = { RebootListPopup() },
        colors = expressiveTopAppBarColors(
            containerColor = if (hasCustomBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
            scrolledContainerColor = if (hasCustomBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
        ),
        windowInsets = WindowInsets.stableSafeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        scrollBehavior = scrollBehavior
    )
}

@Composable
private fun StatusCard(
    state: HomeUiState,
    actions: HomeActions,
) {
    val ksuActive = state.ksuVersion != null
    val onClick = {
        if (!state.isLateLoadMode) {
            actions.onInstallClick()
        }
    }
    if (ksuActive && state.homeLayout == HomeLayout.IMMERSIVE) {
        ImmersiveStatusCardMaterial(state = state, onClick = onClick)
    } else if (ksuActive) {
        ActiveStatusCard(state = state, onClick = onClick)
    } else {
        InactiveStatusCard(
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
    val containerColor = backgroundAwareColor(MaterialTheme.colorScheme.primary)
    val contentColor = MaterialTheme.colorScheme.onPrimary
    val workingMode = state.workingModeLabel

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
    val dynamicBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
    val hideCardDecoration = hasCardImage && state.hideHomeCardDecoration
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(HeroShape)
            .then(
                if (showingDynamicMedia) {
                    Modifier.border(1.dp, dynamicBorderColor, HeroShape)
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
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (dynamicCardPath == null && cardImagePainter != null) {
                        Modifier.drawPainterCover(cardImagePainter)
                    } else {
                        Modifier
                    }
                ),
            color = if (hasCardImage) Color.Transparent else containerColor,
            contentColor = contentColor,
            shape = HeroShape,
            onClick = onClick,
        ) {
        BoxWithConstraints(
            modifier = if (hideCardDecoration) {
                Modifier
            } else {
                Modifier.drawBehind { drawStatusRings(contentColor.copy(alpha = 0.18f)) }
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 188.dp)
                    .padding(22.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (workingMode.isNotEmpty()) {
                        StatusTag(
                            label = workingMode,
                            contentColor = containerColor,
                            backgroundColor = contentColor,
                        )
                    }
                    if (state.showCustomLkmBadge) {
                        StatusTag(
                            label = customText(CustomTextKey.HOME_TAG_LKM),
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            backgroundColor = MaterialTheme.colorScheme.tertiaryContainer,
                        )
                    }
                    if (state.isSafeMode) {
                        StatusTag(
                            label = customText(CustomTextKey.HOME_TAG_SAFEMODE),
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            backgroundColor = MaterialTheme.colorScheme.errorContainer,
                        )
                    }
                    if (state.isLateLoadMode) {
                        StatusTag(
                            label = stringResource(id = R.string.jailbreak_mode),
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            backgroundColor = MaterialTheme.colorScheme.errorContainer,
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!(hasCardImage && state.hideHomeCardStatusText)) {
                        Text(
                            text = customText(CustomTextKey.HOME_STATUS_WORKING),
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Black,
                        )
                        Text(
                            text = stringResource(R.string.home_working_version, "${state.ksuVersion}-${state.kernelUAPIVersion}"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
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
    val outlineColor = MaterialTheme.colorScheme.outline
    val accentColor = MaterialTheme.colorScheme.error

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = backgroundAwareColor(MaterialTheme.colorScheme.surfaceBright),
        shape = HeroShape,
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind { drawDashedBorder(outlineColor) }
                .heightIn(min = 188.dp)
                .padding(22.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (notInstalled) Icons.Rounded.Warning else Icons.Rounded.Block,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (notInstalled) {
                        customText(CustomTextKey.HOME_STATUS_INSTALL_HINT)
                    } else {
                        stringResource(R.string.home_unsupported_reason)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = accentColor,
                )
            }
            Text(
                text = stringResource(if (notInstalled) R.string.home_not_installed else R.string.home_unsupported),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Black,
            )
            if (notInstalled) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = actions.onInstallClick) {
                        Text(customText(CustomTextKey.HOME_BTN_INSTALL))
                    }
                    if (state.isSELinuxPermissive) {
                        OutlinedButton(onClick = actions.onJailbreakClick) {
                            Text(stringResource(R.string.home_jailbreak))
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawStatusRings(color: Color) {
    val center = Offset(size.width - 36.dp.toPx(), 32.dp.toPx())
    val stroke = 2.dp.toPx()
    drawCircle(color = color, radius = 112.dp.toPx(), center = center, style = Stroke(stroke))
    drawCircle(
        color = color,
        radius = 84.dp.toPx(),
        center = center,
        style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 8.dp.toPx()))),
    )
    drawCircle(color = color, radius = 56.dp.toPx(), center = center, style = Stroke(stroke))
    drawCircle(color = color, radius = 18.dp.toPx(), center = center)
}

private fun DrawScope.drawDashedBorder(color: Color) {
    val stroke = 2.dp.toPx()
    val radius = 28.dp.toPx() - stroke / 2
    drawRoundRect(
        color = color,
        topLeft = Offset(stroke / 2, stroke / 2),
        size = size.copy(width = size.width - stroke, height = size.height - stroke),
        cornerRadius = CornerRadius(radius, radius),
        style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))),
    )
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
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tiles.forEach { (count, label, onClick) ->
            val labelText = when (label) {
                R.string.superuser -> customText(CustomTextKey.HOME_STATS_SUPERUSER)
                R.string.module -> customText(CustomTextKey.HOME_STATS_MODULE)
                else -> stringResource(label)
            }
            StatTile(
                count = count,
                label = labelText,
                onClick = onClick,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatTile(
    count: Int,
    label: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val content = @Composable {
        Column(
            modifier = Modifier
                .height(88.dp)
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = TileShape,
            color = backgroundAwareColor(MaterialTheme.colorScheme.surfaceBright),
            content = content,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = TileShape,
            color = backgroundAwareColor(MaterialTheme.colorScheme.surfaceBright),
            content = content,
        )
    }
}

@Composable
private fun WarningCard(
    message: String,
    level: WarningLevel = WarningLevel.Error,
    onClick: (() -> Unit)? = null
) {
    val containerColor = when (level) {
        WarningLevel.Error -> MaterialTheme.colorScheme.errorContainer
        WarningLevel.Notice -> MaterialTheme.colorScheme.tertiaryContainer
    }
    val content = @Composable {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                // 警告卡统一「errorContainer 底 + 白字」，Notice 继续用容器对应的内容色。
                color = if (level == WarningLevel.Error) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.contentColorFor(containerColor)
                }
            )
        }
    }
    if (onClick != null) {
        TonalCard(containerColor = containerColor, onClick = onClick, content = content)
    } else {
        TonalCard(containerColor = containerColor, content = content)
    }
}

@Composable
private fun SupportLinks(
    onOpenUrl: (String) -> Unit,
    onOpenDonate: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val learnMoreUrl = stringResource(R.string.home_learn_kernelsu_url)

    SegmentedColumn(modifier = modifier.fillMaxWidth()) {
        item {
            SegmentedListItem(
                onClick = onOpenDonate,
                headlineContent = { Text(stringResource(R.string.home_support_developer)) },
                supportingContent = { Text(stringResource(R.string.home_support_developer_summary)) },
                leadingContent = {
                    IconTile(Icons.Filled.VolunteerActivism, stringResource(R.string.home_support_developer))
                },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
            )
        }
        item {
            SegmentedListItem(
                onClick = { onOpenUrl(learnMoreUrl) },
                headlineContent = { Text(stringResource(R.string.home_learn_kernelsu)) },
                supportingContent = { Text(stringResource(R.string.home_click_to_learn_kernelsu)) },
                leadingContent = {
                    IconTile(Icons.AutoMirrored.Filled.MenuBook, stringResource(R.string.home_learn_kernelsu))
                },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
            )
        }
    }
}

@Composable
private fun SpecSheet(
    rows: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = TileShape,
        color = backgroundAwareColor(MaterialTheme.colorScheme.surfaceBright),
    ) {
        // 行直接贴卡片边缘：按住的底色才能铺满整卡宽度，再由卡片圆角裁掉外侧
        Column {
            rows.forEachIndexed { index, (label, value) ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
                // 按住时整行高亮：这些行本来没有点击行为，但长按复制需要看得见的按压反馈
                var pressed by remember { mutableStateOf(false) }
                // 首行只圆上两角、末行只圆下两角，中间行直角，轮廓与卡片重合，高亮不会溢出卡片
                val rowShape = RoundedCornerShape(
                    topStart = if (index == 0) TileCornerRadius else 0.dp,
                    topEnd = if (index == 0) TileCornerRadius else 0.dp,
                    bottomEnd = if (index == rows.lastIndex) TileCornerRadius else 0.dp,
                    bottomStart = if (index == rows.lastIndex) TileCornerRadius else 0.dp,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .clip(rowShape)
                        .background(
                            if (pressed) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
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
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = value,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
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
    deviceModel = "Google Pixel 6 Pro",
    kernelFullVersion = "v4.1.2-abc1234@main",
    fingerprint = "google/raven/raven:14/AP1A.240305.019:user/release-keys",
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
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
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
            InfoCard(previewSystemInfo.copy(selinuxStatus = selinuxStatus), showFullStatus = true)
            SupportLinks(onOpenUrl = {})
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
 * 主页的「隐藏环境进行中」卡片。
 *
 * 只做一件事：告诉用户「上次做到第几步、下一步是什么」，点一下回到向导接着做。
 * 数据来自 ColumnProgressStore 的本地汇总，不进 root、不触发任何检测。
 */
@Composable
fun HideEnvCard(
    entry: ColumnProgressEntry,
    runningCount: Int,
    done: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fraction = (entry.settledSteps.toFloat() / entry.totalSteps.coerceAtLeast(1)).coerceIn(0f, 1f)
    // 和其它卡片同一套底：默认 surfaceBright、无描边，进度只体现在圆环和文案上。
    TonalCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        // 左右两栏：左边是圆环 + 标题 + 「下一步」，右边是「继续」胶囊。
        // 胶囊挂在整张卡的纵向中心，而不是只对齐标题那两行 —— 底部还多一行
        // 「下一步」文案，只居中在标题行会让它看着偏上。
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxSize(),
                            strokeWidth = 4.dp,
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                        Text(
                            text = "${(fraction * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                if (done) R.string.home_hide_env_done_title else R.string.home_hide_env_card_title,
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (done) {
                                stringResource(R.string.home_hide_env_done_summary)
                            } else {
                                entry.topicTitle
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                // 没有「下一步」也没有别的专题在跑时，底部这一行是空的，
                // 连同它上面的 10dp 间距一起省掉，别让文字和卡片下沿隔开。
                val hasNextStep = entry.nextStepTitle.isNotBlank()
                val hasRunningMore = runningCount > 1
                if (hasNextStep || hasRunningMore) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (hasNextStep) {
                            Text(
                                text = stringResource(R.string.home_hide_env_card_next, entry.nextStepTitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        if (hasRunningMore) {
                            Text(
                                text = stringResource(R.string.home_hide_env_card_more, runningCount - 1),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                }
            Spacer(Modifier.width(12.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = if (done) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
            ) {
                Text(
                    text = stringResource(
                        if (done) R.string.home_hide_env_done_title else R.string.home_hide_env_card_continue,
                    ),
                    // 和卡片标题同档的胶囊：字号 labelLarge、留白加大，
                    // 让它在这张卡里像个真正能按的按钮，而不是一枚小标签。
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    // 底色是 secondary 时字就得用 onSecondary，用 onPrimary 会在浅色主题下糊掉。
                    color = if (done) {
                        MaterialTheme.colorScheme.onSecondary
                    } else {
                        MaterialTheme.colorScheme.onPrimary
                    },
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp),
                )
            }
        }
    }
}
