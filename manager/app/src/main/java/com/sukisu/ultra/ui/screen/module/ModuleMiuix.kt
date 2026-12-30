package com.sukisu.ultra.ui.screen.module

import com.sukisu.ultra.ui.component.miuix.MiuixAnimatedOverlayDialog

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import android.annotation.SuppressLint
import android.app.Activity.RESULT_OK
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.sukisu.ultra.ui.component.RevealAnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.rotate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.FixedScale
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.util.CustomTextKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import com.sukisu.ultra.R
import com.sukisu.ultra.data.model.Module
import com.sukisu.ultra.data.model.ModuleUpdateInfo
import com.sukisu.ultra.data.repository.isSoftRebootPreferred
import com.sukisu.ultra.ui.component.ListPopupDefaults
import com.sukisu.ultra.ui.component.ObserveAsEvents
import com.sukisu.ultra.ui.component.ProgressFillCapsule
import com.sukisu.ultra.ui.component.ScrollToTopOnChange
import com.sukisu.ultra.ui.component.SearchEmptyHintMiuix
import com.sukisu.ultra.ui.component.SearchStatus
import com.sukisu.ultra.ui.screen.settings.zygisknext.ZygiskNextCallbacks
import com.sukisu.ultra.ui.screen.settings.zygisknext.ZygiskNextCardMiuix
import com.sukisu.ultra.ui.screen.settings.zygisknext.shouldShowZygiskNextCard
import com.sukisu.ultra.ui.viewmodel.ZygiskNextUiState
import com.sukisu.ultra.ui.component.dialog.rememberConfirmDialog
import com.sukisu.ultra.ui.component.dialog.rememberLoadingDialog
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.component.miuix.GlassActionMenuOrFallback
import com.sukisu.ultra.ui.component.miuix.GlassPopupAnchorIcon
import com.sukisu.ultra.ui.component.miuix.LocalTopBarPopupAnchor
import com.sukisu.ultra.ui.component.miuix.isAppGlassEffectAvailable
import com.sukisu.ultra.ui.component.miuix.progressiveGlassTopBarEnabled
import com.sukisu.ultra.ui.component.miuix.rememberPageGlassBackdrop
import com.sukisu.ultra.ui.component.miuix.SearchBarFake
import com.sukisu.ultra.ui.component.miuix.SearchBox
import com.sukisu.ultra.ui.component.miuix.SearchPager
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.LocalModuleDescriptionMaxLines
import com.sukisu.ultra.ui.theme.backgroundAwareCardColors
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.horizontalOnly
import com.sukisu.ultra.ui.util.verticalOnly
import com.sukisu.ultra.ui.util.reboot
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.expandTopBar
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.DropdownItem as GlassDropdownItem
import com.sukisu.ultra.ui.component.miuix.FloatingActionButton
import top.yukonga.miuix.kmp.basic.FloatingActionButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.SnackbarDuration
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.SnackbarResult
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop






import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.squircle.squircleClip
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogSurface
import com.sukisu.ultra.ui.component.miuix.miuixGlassDialogMotion
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import com.sukisu.ultra.ui.component.miuix.registerGlassBackdrop
import com.sukisu.ultra.ui.component.miuix.TopBarIconButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@SuppressLint("StringFormatInvalid", "LocalContextGetResourceValueCall")
@Composable
fun ModulePagerMiuix(
    uiState: ModuleUiState,
    confirmDialogState: ModuleConfirmDialogState?,
    moduleEvent: Flow<ModuleEffect>,
    actions: ModuleActions,
    contribution: ModuleContributionController,
    bottomInnerPadding: Dp,
    updatingModuleId: String? = null,
    updateProgress: Int = 0,
    isCurrentPage: Boolean = true,
    zygiskNextState: ZygiskNextUiState,
    zygiskNextCallbacks: ZygiskNextCallbacks,
) {
    val modules = uiState.moduleList
    val searchStatus = uiState.searchStatus.copy(label = stringResource(R.string.module_upload_search_hint))
    val enabledModuleCount = remember(modules) { modules.count { it.enabled } }
    val updatableModuleCount = remember(uiState.updateInfo) {
        uiState.updateInfo.count { it.value.downloadUrl.isNotBlank() }
    }

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val density = LocalDensity.current
    val enableBlur = LocalEnableBlur.current

    val confirmDialog = rememberConfirmDialog(
        onConfirm = {
            when (val request = confirmDialogState?.request) {
                is ModuleConfirmRequest.Uninstall -> {
                    actions.onUninstallModule(request.module)
                }

                is ModuleConfirmRequest.Update -> {
                    actions.onConfirmUpdate(request)
                }

                null -> Unit
            }
        },
        onDismiss = actions.onDismissConfirmRequest,
    )

    val scrollBehavior = MiuixScrollBehavior()
    val dynamicTopPadding by remember {
        derivedStateOf { 12.dp * (1f - scrollBehavior.state.collapsedFraction) }
    }

    val shortcutState = rememberModuleShortcutState(context)
    val showShortcutDialog = remember { mutableStateOf(false) }
    // 模块信息弹窗：长按模块卡片记录要查看的模块 id
    var infoModuleId by rememberSaveable { mutableStateOf<String?>(null) }

    val pickShortcutIconLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        shortcutState.updateIconUri(uri?.toString())
    }

    LaunchedEffect(confirmDialogState) {
        confirmDialogState?.let {
            confirmDialog.showConfirm(
                title = it.title,
                content = it.content,
                markdown = it.markdown,
                html = it.html,
                confirm = it.confirm,
                dismiss = it.dismiss,
                restricted = it.restricted,
                destructive = it.request is ModuleConfirmRequest.Uninstall,
                loading = it.loading,
            )
        }
    }

    val scope = rememberCoroutineScope()
    val snackbarJob = remember { mutableStateOf<Job?>(null) }
    ObserveAsEvents(moduleEvent) { event ->
        when (event) {
            is ModuleEffect.Toast -> {
                Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
            }

            is ModuleEffect.SnackBar -> {
                // Cancel the previous reboot snackbar so a new one replaces it instead of queueing
                snackbarJob.value?.cancel()
                snackbarHostState.newestSnackbarData()?.dismiss()
                // Soft reboot keeps the jailbreak and still applies module changes
                val softReboot = isSoftRebootPreferred()
                snackbarJob.value = scope.launch {
                    val result = snackbarHostState.showSnackbar(
                        message = event.message,
                        actionLabel = context.getString(if (softReboot) R.string.reboot_soft else R.string.reboot),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        reboot(if (softReboot) "soft_reboot" else "")
                    }
                }
            }
        }
    }

    // 本地 zip 装完、且查出来是个新模块时的「分享这个模块吗？」
    // 只有 CheckStatus.NEW 会走到这里；查不出来、版本更新、已收录都静默。
    ObserveSharePrompt(
        contribution = contribution,
        snackbar = { text, label ->
            snackbarJob.value?.cancel()
            snackbarHostState.newestSnackbarData()?.dismiss()
            snackbarHostState.showSnackbar(
                message = text,
                actionLabel = label,
                duration = SnackbarDuration.Long,
            ) == SnackbarResult.ActionPerformed
        },
        message = stringResource(R.string.module_contribution_snackbar),
        actionLabel = stringResource(R.string.module_contribution_action),
    )

    // 长按模块卡片：记录要查看的模块 id，交给页面末尾的信息弹窗
    fun onShowInfo(module: Module) {
        infoModuleId = module.id
    }

    fun onModuleAddShortcut(module: Module, type: ShortcutType) {
        shortcutState.bindModule(module)
        shortcutState.selectType(type)
        showShortcutDialog.value = true
    }

    val listState = rememberLazyListState()
    val refreshTick = remember { mutableIntStateOf(0) }
    var fanOpen by remember { mutableStateOf(false) }
    // 悬浮按钮的 ZIP 选择器：一个直接刷入，多个先弹批量安装确认（与 Material 分支一致）
    var fanZipUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    val fanConfirmDialog = rememberConfirmDialog(
        onConfirm = {
            actions.onOpenFlash(fanZipUris)
        }
    )
    val selectZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        val uris = mutableListOf<Uri>()
        if (activityResult.resultCode != RESULT_OK) {
            return@rememberLauncherForActivityResult
        }
        val data = activityResult.data ?: return@rememberLauncherForActivityResult
        val clipData = data.clipData
        if (clipData != null) {
            for (i in 0 until clipData.itemCount) {
                clipData.getItemAt(i)?.uri?.let { uris.add(it) }
            }
        } else {
            data.data?.let { uris.add(it) }
        }
        if (uris.size == 1) {
            actions.onOpenFlash(listOf(uris.first()))
        } else if (uris.size > 1) {
            fanZipUris = uris
            fanConfirmDialog.showConfirm(
                title = context.getString(R.string.module_batch_install_confirm_title, uris.size),
                content = context.getString(R.string.module_batch_install_confirm_message),
                destructive = true,
            )
        }
    }
    val pickZipForInstall: () -> Unit = {
        // 写权限：装完之后管理器要能删掉被选中的 ZIP
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        selectZipLauncher.launch(intent)
    }

    val backdrop = rememberBlurBackdrop(enableBlur, registerForOverlays = isCurrentPage)
    val blurActive = backdrop != null
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    // 供弹窗采样的整页录制层：弹窗叠在窗口外，能看到整页内容（含 FAB 与顶栏）。
    // 原来的 list 采样层继续给顶栏/FAB 自己用：rc06 会跳过“被采样层祖先包住”的消费者，
    // 若把 FAB 包进它自己采样的层里，FAB 的玻璃会被跳过而退化成实心。
    val overlayBackdrop = if (backdrop != null) {
        rememberLayerBackdrop(
            backgroundColor = if (hasCustomBackground) Color.Unspecified else colorScheme.surface,
        )
    } else {
        null
    }
    // 与官方 GlassPage 一致：整页录制层只在浮层可见时挂载，平时不产生任何整页录制开销。
    val pageBackdropActive by remember(confirmDialog, fanConfirmDialog) {
        derivedStateOf {
            confirmDialog.isShown ||
                fanConfirmDialog.isShown ||
                infoModuleId != null ||
                showShortcutDialog.value
        }
    }
    registerGlassBackdrop(overlayBackdrop, enabled = isCurrentPage && pageBackdropActive)
    val barColor = if (blurActive || hasCustomBackground) Color.Transparent else colorScheme.surface
    val filterMenuAnchor = rememberGlassPopupAnchor()
    val showFilterMenu = remember { mutableStateOf(false) }
    // 菜单和 FAB 都使用当前页面自己的录制层：多个页面同时存活时，全局 holder
    // 可能指向别的页面；自定义背景下再叠加应用背景，避免玻璃采成透明。
    val appGlassBackdrop = rememberPageGlassBackdrop(backdrop)
    // 与顶栏本身的选择保持一致：渐进式模糊关闭时顶栏会退回普通/悬浮栏，
    // 此时也不能走直接挂在页面根上的玻璃菜单分支。
    val useGlassFilterMenu = progressiveGlassTopBarEnabled() &&
        isAppGlassEffectAvailable(appGlassBackdrop)
    val filterSortItems = listOf(
        Triple(stringResource(R.string.module_sort_enabled_first), uiState.sortEnabledFirst) {
            actions.onToggleSortEnabledFirst()
        },
        Triple(stringResource(R.string.module_sort_metamodule_first), uiState.sortMetamoduleFirst) {
            actions.onToggleSortMetamoduleFirst()
        },
        Triple(stringResource(R.string.module_sort_zygisk_first), uiState.sortZygiskFirst) {
            actions.onToggleSortZygiskFirst()
        },
        Triple(stringResource(R.string.module_sort_webui_first), uiState.sortWebUiFirst) {
            actions.onToggleSortWebUiFirst()
        },
        Triple(stringResource(R.string.module_sort_action_first), uiState.sortActionFirst) {
            actions.onToggleSortActionFirst()
        },
        Triple(stringResource(R.string.module_sort_name_asc), uiState.sortNameOrder == ModuleNameSort.ASCENDING) {
            actions.onSetSortNameOrder(ModuleNameSort.ASCENDING)
        },
        Triple(stringResource(R.string.module_sort_name_desc), uiState.sortNameOrder == ModuleNameSort.DESCENDING) {
            actions.onSetSortNameOrder(ModuleNameSort.DESCENDING)
        },
        Triple(stringResource(R.string.module_sort_manual), uiState.sortManual) {
            actions.onToggleSortManual()
        },
    )
    val filterGlassEntries = listOf(
        DropdownEntry(
            items = filterSortItems.map { (text, selected, action) ->
                GlassDropdownItem(
                    text = text,
                    selected = selected,
                    onClick = {
                        action()
                        showFilterMenu.value = false
                    },
                )
            },
        ),
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (overlayBackdrop != null && pageBackdropActive) {
                    Modifier.layerBackdrop(overlayBackdrop)
                } else {
                    Modifier
                }
            ),
    ) {
    AppScaffold(
        containerColor = if (hasCustomBackground) Color.Transparent else colorScheme.surface,
        // The expanded search pager already paints its own scrim; hiding the bar keeps its
        // surface and blur band from showing through the scrim as a dark rectangle.
        // 收起搜索时先让顶栏参与官方 400ms 过渡，再随页面淡入；只在完全收起时显示会吞掉这段动画。
        topBarVisible = !searchStatus.shouldExpand(),
        topBar = {
            BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
                searchStatus.TopAppBarAnim(backgroundColor = barColor) {
                    TopAppBar(
                        color = barColor,
                        title = customText(CustomTextKey.PAGE_MODULES),
                        actions = {
                            TopBarIconButton(
                                onClick = actions.onOpenKernelModules,
                            ) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Processor),
                                    tint = colorScheme.onSurface,
                                    contentDescription = stringResource(R.string.kmod_title),
                                )
                            }
                            Box {
                                if (useGlassFilterMenu) {
                                    // 玻璃菜单必须挂在页面根 BoxScope 下，才能覆盖整屏；
                                    // 放在顶栏 actions 的窄 Box 里，弹层会被裁成按钮大小。
                                    // 通过 CompositionLocal 把锚点交给 TopBarIconButton，由它挂到
                                    // 官方 GlassIconButton 自身和图标内容标记上（与官方 demo 一致）。
                                    CompositionLocalProvider(LocalTopBarPopupAnchor provides filterMenuAnchor) {
                                        TopBarIconButton(
                                            onClick = { showFilterMenu.value = true },
                                            holdDownState = showFilterMenu.value,
                                        ) {
                                            Icon(
                                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                                                tint = colorScheme.onSurface,
                                                contentDescription = stringResource(R.string.action_filter),
                                            )
                                        }
                                    }
                                } else {
                                    GlassActionMenuOrFallback(
                                        show = showFilterMenu.value,
                                        onDismissRequest = { showFilterMenu.value = false },
                                        anchorContent = {
                                            TopBarIconButton(
                                                onClick = { showFilterMenu.value = true },
                                                holdDownState = showFilterMenu.value,
                                            ) {
                                                Icon(
                                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                                                    tint = colorScheme.onSurface,
                                                    contentDescription = stringResource(R.string.action_filter),
                                                )
                                            }
                                        },
                                        glassAnchorIcon = {
                                            GlassPopupAnchorIcon(
                                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                                                contentDescription = stringResource(R.string.action_filter),
                                                tint = colorScheme.onSurface,
                                            )
                                        },
                                        glassEntries = filterGlassEntries,
                                        fallbackColumn = {
                                            filterSortItems.forEachIndexed { index, (text, selected, action) ->
                                                DropdownImpl(
                                                    text = text,
                                                    optionSize = filterSortItems.size,
                                                    isSelected = selected,
                                                    onSelectedIndexChange = {
                                                        action()
                                                        showFilterMenu.value = false
                                                    },
                                                    index = index,
                                                )
                                            }
                                        },
                                        backdrop = backdrop,
                                        fallbackAlignment = PopupPositionProvider.Align.TopEnd,
                                    )
                                }
                            }
                        },
                        navigationIcon = {
                            TopBarIconButton(
                                onClick = actions.onOpenRepo,
                            ) {
                                Icon(
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Store),
                                    tint = colorScheme.onSurface,
                                    contentDescription = stringResource(R.string.module_upload_store_open)
                                )
                            }
                        },
                        scrollBehavior = scrollBehavior,
                        bottomContent = {
                            Box(
                                modifier = Modifier
                                    .onGloballyPositioned { coordinates ->
                                        with(density) {
                                            val newOffsetY = coordinates.positionInWindow().y.toDp()
                                            if (searchStatus.offsetY != newOffsetY) {
                                                actions.onSearchStatusChange(searchStatus.copy(offsetY = newOffsetY))
                                            }
                                        }
                                    }
                                    .then(
                                        if (searchStatus.isCollapsed()) {
                                            Modifier.pointerInput(Unit) {
                                                detectTapGestures {
                                                    actions.onSearchStatusChange(searchStatus.copy(current = SearchStatus.Status.EXPANDING))
                                                }
                                            }
                                        } else Modifier,
                                    ),
                            ) {
                                SearchBarFake(searchStatus.label, dynamicTopPadding, backdrop)
                            }
                        }
                    )
                }
            }
        },
        floatingActionButton = {},
        popupHost = {
            val searchResultListState = rememberLazyListState()
            searchStatus.SearchPager(
                onSearchStatusChange = actions.onSearchStatusChange,
                resultListState = searchResultListState,
                defaultResult = {},
                searchBarTopPadding = dynamicTopPadding,
            ) {
                val imeBottomPadding = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
                if (uiState.searchResults.isEmpty()) {
                    if (uiState.searchStatus.searchText.isNotEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            SearchEmptyHintMiuix(
                                text = stringResource(
                                    R.string.search_no_results,
                                    uiState.searchStatus.searchText,
                                ),
                            )
                        }
                    }
                } else {
                    ModuleList(
                        listState = searchResultListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .overScrollVertical(),
                        modules = uiState.searchResults,
                        updateInfoMap = uiState.updateInfo,
                        actions = actions,
                        onModuleAddShortcut = ::onModuleAddShortcut,
                        onShowInfo = { onShowInfo(it) },
                        contentPadding = PaddingValues(
                            top = 6.dp,
                            start = 0.dp,
                            end = 0.dp,
                            bottom = maxOf(bottomInnerPadding, imeBottomPadding),
                        ),
                        updatingModuleId = updatingModuleId,
                        updateProgress = updateProgress,
                    )
                }
            }
        },
        snackbarHost = {
            SnackbarHost(
                state = snackbarHostState,
                modifier = Modifier.padding(
                    // 扇人类悬浮按钮画在 AppScaffold 之外，Scaffold 不知道它占了多高：
                    // 必须自己把 Snackbar 抬到悬浮按钮和底部导航栏之上。
                    bottom = if (uiState.installButtonVisible && !searchStatus.shouldExpand()) {
                        bottomInnerPadding + 20.dp + 56.dp + 12.dp
                    } else {
                        bottomInnerPadding + 20.dp
                    },
                ),
            )
        },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents.only(WindowInsetsSides.Horizontal)
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
        if (uiState.magiskInstalled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 冲突提示也是整页空态，顶栏玻璃同样需要一层可采样的页面图层。
                    .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(R.string.module_magisk_conflict),
                    textAlign = TextAlign.Center,
                )
            }
            return@AppScaffold
        }
        val verticalPadding = innerPadding.verticalOnly()
        searchStatus.SearchBox {
            val pullToRefreshState = rememberPullToRefreshState()
            val refreshTexts = listOf(
                stringResource(R.string.refresh_pulling),
                stringResource(R.string.refresh_release),
                stringResource(R.string.refresh_refresh),
                stringResource(R.string.refresh_complete),
            )
            val contentPadding = PaddingValues(
                top = verticalPadding.calculateTopPadding() + 6.dp,
                bottom = bottomInnerPadding + FloatingActionButtonDefaults.MinHeight + 20.dp + 12.dp,
            )
            Box(modifier = Modifier.fillMaxSize().then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)) {
            PullToRefresh(
                modifier = Modifier.padding(innerPadding.horizontalOnly()),
                isRefreshing = uiState.isRefreshing,
                pullToRefreshState = pullToRefreshState,
                onRefresh = {
                    actions.onRefresh()
                    refreshTick.intValue++
                },
                refreshTexts = refreshTexts,
                contentPadding = contentPadding,
            ) {
                if (modules.isEmpty()) {
                    // 页面采样层由外层 PullToRefresh 外的 layerBackdrop 统一录制，空态
                    // 也在那棵子树里；这里不能再挂同一个 backdrop，嵌套录制会崩溃。
                    // 空态推荐卡只在列表加载完成后才出现；已生效/已装类似模块时不再展示。
                    val showZygiskNextCard = shouldShowZygiskNextCard(
                        hasLoaded = uiState.hasLoaded,
                        moduleListEmpty = modules.isEmpty(),
                        stage = zygiskNextState.stage,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = verticalPadding.calculateTopPadding() + 6.dp,
                                bottom = bottomInnerPadding
                            ),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        if (showZygiskNextCard) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                                ZygiskNextCardMiuix(
                                    state = zygiskNextState,
                                    onDownload = zygiskNextCallbacks.onDownload,
                                    onRetryRelease = zygiskNextCallbacks.onRetryRelease,
                                    onInstall = zygiskNextCallbacks.onInstall,
                                    onReboot = zygiskNextCallbacks.onReboot,
                                    onCancelDownload = zygiskNextCallbacks.onCancelDownload,
                                )
                            }
                        } else if (uiState.hasLoaded) {
                            // The refresh indicator doubles as the first-load hint;
                            // only announce emptiness once loading has finished.
                            Text(
                                stringResource(R.string.module_empty),
                                textAlign = TextAlign.Center,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                } else {
                    val latestModules = rememberUpdatedState(modules)
                    val latestRefreshing = rememberUpdatedState(uiState.isRefreshing)
                    ScrollToTopOnChange(
                        listState,
                        uiState.sortEnabledFirst,
                        uiState.sortActionFirst,
                        uiState.sortWebUiFirst,
                        uiState.sortZygiskFirst,
                        uiState.sortMetamoduleFirst,
                        uiState.sortNameOrder,
                        uiState.sortManual,
                        refreshTick.intValue,
                        isBusy = { latestRefreshing.value },
                        onBeforeJump = { scrollBehavior.expandTopBar() },
                    ) { latestModules.value }
                    Box {
                        ModuleList(
                            modifier = Modifier
                                // 同上：列表为空时不能让录制层按内容宽度收缩，否则顶栏玻璃采样越界。
                                .fillMaxWidth()
                                .fillMaxHeight()
                                .scrollEndHaptic()
                                .nestedScroll(scrollBehavior.nestedScrollConnection),
                            modules = modules,
                            updateInfoMap = uiState.updateInfo,
                            actions = actions,
                            onModuleAddShortcut = { module, type ->
                                onModuleAddShortcut(module, type)
                            },
                            onShowInfo = { onShowInfo(it) },
                            contentPadding = contentPadding,
                            listState = listState,
                            reorderEnabled = uiState.sortManual,
                            updatingModuleId = updatingModuleId,
                            updateProgress = updateProgress,
                            summary = if (uiState.moduleList.isEmpty()) null else stringResource(
                                R.string.module_summary,
                                enabledModuleCount,
                                updatableModuleCount,
                            ),
                        )
                    }
                }
            }
            }
        }
        }
    }
        if (useGlassFilterMenu) {
            GlassIconDropdownMenu(
                show = showFilterMenu.value,
                onDismissRequest = { showFilterMenu.value = false },
                anchor = filterMenuAnchor,
                anchorContent = {
                    GlassPopupAnchorIcon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                        contentDescription = stringResource(R.string.action_filter),
                        tint = colorScheme.onSurface,
                    )
                },
                entries = filterGlassEntries,
                backdrop = appGlassBackdrop,
                horizontalAlignment = Alignment.End,
            )
        }
        if (uiState.installButtonVisible && !searchStatus.shouldExpand()) {
            ModuleFanFabHost(
                expanded = fanOpen,
                installLabel = stringResource(R.string.module_fab_install),
                uploadLabel = stringResource(R.string.module_fab_upload),
                installAngle = 117f,
                uploadAngle = 168f,
                radius = 114.dp,
                onToggle = { fanOpen = !fanOpen },
                onDismiss = { fanOpen = false },
                onInstall = pickZipForInstall,
                onUpload = { actions.onOpenUpload() },
                bottomPadding = bottomInnerPadding + 20.dp,
                endPadding = 20.dp,
                itemContainerColor = colorScheme.surface,
                itemContentColor = colorScheme.onSurface,
                iconTint = colorScheme.primary,
                fabContainerColor = colorScheme.primary,
                fabContentColor = colorScheme.onPrimary,
                fabIcon = rememberSymbolPainter(MiuixIcons.Symbol.Add),
                installIcon = rememberSymbolPainter(MiuixIcons.Symbol.Download),
                uploadIcon = rememberSymbolPainter(MiuixIcons.Symbol.UploadCloud),
                glassFab = true,
                glassItems = true,
                // 这里必须传原始页面录制层：GlassFab 内部会统一按背景合成一次。
                // 若传 appGlassBackdrop（已合成），GlassFab 会再合成一遍，导致玻璃发灰/性能浪费。
                glassBackdrop = backdrop,
            )
        }
    }
    // 模块信息弹窗：长按模块卡片打开（横幅可编辑）
    val infoDialogModule = infoModuleId?.let { id ->
        (uiState.moduleList + uiState.searchResults).firstOrNull { it.id == id }
    }
    var lastInfoDialogModule by remember { mutableStateOf(infoDialogModule) }
    if (infoDialogModule != null) lastInfoDialogModule = infoDialogModule
    lastInfoDialogModule?.let { infoModule ->
        ModuleInfoDialogMiuix(
            show = infoDialogModule != null,
            module = infoModule,
            updateInfo = uiState.updateInfo[infoModule.id],
            onDismiss = { infoModuleId = null },
            onBannerChanged = { actions.onRefresh() },
        )
    }

    ModuleShortcutDialog(
        show = showShortcutDialog.value,
        onDismissRequest = { showShortcutDialog.value = false },
        shortcutState = shortcutState,
        onPickShortcutIcon = { pickShortcutIconLauncher.launch("image/*") },
        onDeleteShortcut = {
            shortcutState.deleteShortcut(context)
            showShortcutDialog.value = false
        },
        onConfirmShortcut = {
            shortcutState.createShortcut(context)
            showShortcutDialog.value = false
        },
    )
}

@Composable
private fun ModuleShortcutDialog(
    show: Boolean,
    onDismissRequest: () -> Unit,
    shortcutState: ModuleShortcutState,
    onPickShortcutIcon: () -> Unit,
    onDeleteShortcut: () -> Unit,
    onConfirmShortcut: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current

    fun copyShortcutUrl() {
        val url = shortcutState.buildShortcutUrl() ?: return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("SukiSU deep link", url))
        Toast.makeText(context, resources.getString(R.string.module_shortcut_scheme_copied), Toast.LENGTH_SHORT).show()
    }

    MiuixAnimatedOverlayDialog(surface = miuixGlassDialogSurface(), 
    motion = miuixGlassDialogMotion(),
        show = show,
        title = stringResource(R.string.module_shortcut_title),
        onDismissRequest = onDismissRequest,
        content = { onDismissRequest, dismissAfter ->
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .padding(vertical = 16.dp)
                        .size(100.dp)
                        .squircleClip(cornerRadius = 25.dp)
                ) {
                    val preview = shortcutState.previewIcon
                    if (preview != null) {
                        Image(
                            bitmap = preview,
                            modifier = Modifier.size(100.dp),
                            contentDescription = null,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(100.dp)
                                .background(Color.White)
                        )
                        Image(
                            painter = painterResource(id = R.drawable.ic_launcher_foreground),
                            contentDescription = null,
                            contentScale = FixedScale(1.5f)
                        )
                    }
                }
                Row {
                    TextButton(
                        modifier = Modifier.weight(1f),
                        text = stringResource(id = R.string.module_shortcut_icon_pick),
                        onClick = onPickShortcutIcon,
                    )
                    RevealAnimatedVisibility(
                        visible = shortcutState.iconUri != shortcutState.defaultShortcutIconUri,
                        enter = expandHorizontally() + slideInHorizontally(initialOffsetX = { it }),
                        exit = shrinkHorizontally() + slideOutHorizontally(targetOffsetX = { it }),
                        modifier = Modifier.align(Alignment.CenterVertically),
                    ) {
                        IconButton(
                            onClick = shortcutState::resetIconToDefault,
                            modifier = Modifier.padding(start = 12.dp)
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Undo),
                                contentDescription = null,
                                tint = colorScheme.onSurface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    }
                }
                AppFloatingTextField(
                    glass = true,
                    value = shortcutState.name,
                    onValueChange = shortcutState::updateName,
                    label = stringResource(id = R.string.module_shortcut_name_label),
                    singleLine = true
                )
                if (shortcutState.hasExistingShortcut) {
                    TextButton(
                        text = stringResource(id = R.string.module_shortcut_delete),
                        onClick = onDeleteShortcut,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TextButton(
                    text = stringResource(id = R.string.module_shortcut_copy_scheme),
                    onClick = ::copyShortcutUrl,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        text = stringResource(id = android.R.string.cancel),
                        onClick = onDismissRequest,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = if (shortcutState.hasExistingShortcut) {
                            stringResource(id = R.string.module_update)
                        } else {
                            stringResource(id = android.R.string.ok)
                        },
                        onClick = onConfirmShortcut,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    )
}

@Composable
private fun ModuleList(
    modifier: Modifier = Modifier,
    modules: List<Module>,
    updateInfoMap: Map<String, ModuleUpdateInfo>,
    actions: ModuleActions,
    onModuleAddShortcut: (Module, ShortcutType) -> Unit,
    onShowInfo: (Module) -> Unit,
    contentPadding: PaddingValues,
    listState: LazyListState = rememberLazyListState(),
    reorderEnabled: Boolean = false,
    summary: String? = null,
    updatingModuleId: String? = null,
    updateProgress: Int = 0,
) {
    val loadingDialog = rememberLoadingDialog()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val reorderableState = rememberReorderableLazyListState(listState) { from, to ->
        val fromModule = modules.firstOrNull { it.id == from.key }
        val toModule = modules.firstOrNull { it.id == to.key }
        if (fromModule != null && toModule != null) {
            actions.onMoveModule(fromModule, toModule)
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxHeight(),
        contentPadding = contentPadding,
        overscrollEffect = null,
    ) {
        if (summary != null) {
            item(key = "summary", contentType = "summary") {
                Text(
                    text = summary,
                    modifier = Modifier.padding(start = 28.dp, end = 16.dp, bottom = 10.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        items(
            items = modules,
            key = { it.id },
            contentType = { "module" }
        ) { module ->
            val currentModuleState = rememberUpdatedState(module)
            val moduleUpdateInfo = updateInfoMap[module.id] ?: ModuleUpdateInfo.Empty

            ReorderableItem(
                state = reorderableState,
                key = module.id,
                enabled = reorderEnabled,
            ) { _ ->
                ModuleItem(
                    module = module,
                    updateUrl = moduleUpdateInfo.downloadUrl,
                    onUninstall = {
                        actions.onRequestUninstallConfirmation(currentModuleState.value)
                    },
                    onUndoUninstall = {
                        scope.launch {
                            loadingDialog.withLoading { actions.onUndoUninstallModule(module) }
                        }
                    },
                    onCheckChanged = { _: Boolean ->
                        scope.launch {
                            loadingDialog.withLoading {
                                actions.onToggleModule(module)
                            }
                        }
                    },
                    onUpdate = {
                        scope.launch {
                            loadingDialog.withLoading {
                                actions.onRequestUpdateConfirmation(currentModuleState.value, moduleUpdateInfo)
                            }
                        }
                    },
                    onExecuteAction = {
                        actions.onExecuteModuleAction(currentModuleState.value)
                    },
                    onAddActionShortcut = { type: ShortcutType ->
                        onModuleAddShortcut(currentModuleState.value, type)
                    },
                    onShowInfo = { onShowInfo(currentModuleState.value) },
                    onOpenWebUi = {
                        if (module.hasWebUi) {
                            actions.onOpenWebUi(module)
                        }
                    },
                    updatingModuleId = updatingModuleId,
                    updateProgress = updateProgress,
                    dragHandleModifier = if (reorderEnabled) {
                        Modifier.draggableHandle(
                            onDragStarted = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            },
                            onDragStopped = {
                                actions.onCommitManualOrder()
                            },
                        )
                    } else {
                        null
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ModuleItem(
    module: Module,
    updateUrl: String,
    onUndoUninstall: () -> Unit,
    onUninstall: () -> Unit,
    onCheckChanged: (Boolean) -> Unit,
    onUpdate: () -> Unit,
    onExecuteAction: () -> Unit,
    onAddActionShortcut: (ShortcutType) -> Unit,
    onShowInfo: () -> Unit,
    onOpenWebUi: () -> Unit,
    updatingModuleId: String? = null,
    updateProgress: Int = 0,
    dragHandleModifier: Modifier? = null,
) {
    val secondaryContainer = colorScheme.secondaryContainer.copy(alpha = 0.8f)
    // 正在下载这个模块时，更新按钮换成不可点的百分比胶囊。
    val updating = updatingModuleId == module.id
    // 这一格不再需要收录状态：模块页的「分享此模块」入口已去掉（收录与否改在上传页看），
    // 于是也不必为了一个不存在的按钮，给每个渲染到的模块发一次 /check 请求。
    val actionIconTint = colorScheme.onSurface.copy(alpha = if (isInDarkTheme()) 0.7f else 0.9f)
    val updateBg = colorScheme.tertiaryContainer.copy(alpha = 0.6f)
    val updateTint = colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
    val hasUpdate = updateUrl.isNotEmpty()
    val textDecoration = if (module.remove) TextDecoration.LineThrough else null
    val hasDescription = module.description.isNotBlank()
    val maxLinesLimit = LocalModuleDescriptionMaxLines.current
    var expanded by rememberSaveable(module.id) { mutableStateOf(false) }
    val dragHandleInteractionSource = remember { MutableInteractionSource() }
    val banner = rememberModuleBanner(module.id, module.bannerPath)

    AppCard(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
        insideMargin = PaddingValues(0.dp),
        colors = backgroundAwareCardColors(),
        onClick = if (hasDescription) {
            { expanded = !expanded }
        } else null,
        onLongPress = onShowInfo,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .alpha(if (module.enabled || module.remove) 1f else 0.6f)
                .moduleBanner(banner, colorScheme.surfaceContainer)
                .padding(16.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 4.dp)
                ) {
                    SubcomposeLayout { constraints ->
                        val spacingPx = 6.dp.roundToPx()
                        var nameTextLayout: TextLayoutResult? = null
                        val tagsPlaceable = if (module.metamodule || module.zygisk) {
                            subcompose("tags") {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (module.metamodule) {
                                        Text(
                                            text = stringResource(R.string.module_card_tag_meta),
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = updateTint,
                                            modifier = Modifier
                                                .squircleClip(6.dp)
                                                .background(updateBg)
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    if (module.zygisk) {
                                        Text(
                                            text = stringResource(R.string.module_card_tag_zygisk),
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = updateTint,
                                            modifier = Modifier
                                                .squircleClip(6.dp)
                                                .background(updateBg)
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }.first().measure(Constraints(0, constraints.maxWidth, 0, constraints.maxHeight))
                        } else null

                        val reserved = (tagsPlaceable?.width ?: 0) + if (tagsPlaceable != null) spacingPx else 0
                        val nameMax = (constraints.maxWidth - reserved).coerceAtLeast(0)
                        val namePlaceable = subcompose("name") {
                            Text(
                                text = module.name,
                                style = MiuixTheme.textStyles.main,
                                fontWeight = FontWeight.Medium,
                                color = colorScheme.onSurface,
                                textDecoration = textDecoration,
                                onTextLayout = { nameTextLayout = it }
                            )
                        }.first().measure(Constraints(constraints.minWidth, nameMax, constraints.minHeight, constraints.maxHeight))

                        val width = (namePlaceable.width + reserved).coerceIn(constraints.minWidth, constraints.maxWidth)
                        val height = maxOf(namePlaceable.height, tagsPlaceable?.height ?: 0)

                        layout(width, height) {
                            namePlaceable.placeRelative(0, 0)
                            val endX = nameTextLayout?.let { layoutRes ->
                                val last = (layoutRes.lineCount - 1).coerceAtLeast(0)
                                layoutRes.getLineRight(last).toInt()
                            } ?: namePlaceable.width
                            tagsPlaceable?.placeRelative(endX + spacingPx, (height - (tagsPlaceable.height)) / 2)
                        }
                    }
                    Text(
                        text = "${module.version}, ${module.author}",
                        style = MiuixTheme.textStyles.footnote1,
                        modifier = Modifier.padding(top = 2.dp, bottom = 1.dp),
                        fontFamily = FontFamily.Monospace,
                        color = colorScheme.onSurfaceVariantSummary,
                        textDecoration = textDecoration
                    )
                    module.preinitWarning()?.let {
                        Text(
                            text = stringResource(it),
                            style = MiuixTheme.textStyles.footnote1,
                            modifier = Modifier.padding(bottom = 1.dp),
                            fontWeight = FontWeight.Medium,
                            color = colorScheme.error
                        )
                    }
                }
                Switch(
                    enabled = !module.update,
                    checked = module.enabled,
                    onCheckedChange = {
                        if (it != module.enabled) onCheckChanged(it)
                    }
                )

                if (dragHandleModifier != null) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .then(dragHandleModifier)
                            .clickable(
                                interactionSource = dragHandleInteractionSource,
                                indication = null,
                                onClick = {},
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.DrawerListHandle),
                            tint = colorScheme.onSurfaceVariantSummary,
                            contentDescription = stringResource(R.string.module_sort_manual_drag),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }

            if (hasDescription) {
                ExpandableDescriptionText(
                    text = module.description,
                    expanded = expanded,
                    maxLinesLimit = maxLinesLimit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    fontSize = 14.sp,
                    color = colorScheme.onSurfaceVariantSummary,
                    textDecoration = textDecoration
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                thickness = 0.5.dp,
                color = colorScheme.outline.copy(alpha = 0.5f)
            )

            Row {
                RevealAnimatedVisibility(
                    visible = module.enabled && !module.remove && !module.update,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (module.hasActionScript) {
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 35.dp)
                                    .widthIn(min = 35.dp)
                                    .clip(CircleShape)
                                    .background(secondaryContainer)
                                    .combinedClickable(
                                        onClick = onExecuteAction,
                                        onLongClick = { onAddActionShortcut(ShortcutType.Action) }
                                    )
                                    .padding(
                                        start = if (!module.hasWebUi && !hasUpdate) 6.dp else 0.dp,
                                        end = if (!module.hasWebUi && !hasUpdate) 8.dp else 0.dp,
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    modifier = Modifier.size(24.dp),
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Play),
                                    tint = actionIconTint,
                                    contentDescription = stringResource(R.string.action)
                                )
                                if (!module.hasWebUi && !hasUpdate) {
                                    Text(
                                        modifier = Modifier.padding(start = 3.dp, end = 4.dp),
                                        text = stringResource(R.string.action),
                                        color = actionIconTint,
                                        fontWeight = FontWeight.Medium,
                                        style = MiuixTheme.textStyles.body1,
                                    )
                                }
                            }
                        }
                        if (module.hasWebUi) {
                            Row(
                                modifier = Modifier
                                    .heightIn(min = 35.dp)
                                    .widthIn(min = 35.dp)
                                    .clip(CircleShape)
                                    .background(secondaryContainer)
                                    .combinedClickable(
                                        onClick = onOpenWebUi,
                                        onLongClick = { onAddActionShortcut(ShortcutType.WebUI) }
                                    )
                                    .padding(horizontal = if (!module.hasActionScript && !hasUpdate) 10.dp else 0.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    modifier = Modifier.size(22.dp),
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Link),
                                    tint = actionIconTint,
                                    contentDescription = stringResource(R.string.open)
                                )
                                if (!module.hasActionScript && !hasUpdate) {
                                    Text(
                                        modifier = Modifier.padding(start = 4.dp, end = 2.dp),
                                        text = stringResource(R.string.open),
                                        color = actionIconTint,
                                        fontWeight = FontWeight.Medium,
                                        style = MiuixTheme.textStyles.body1,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.weight(1f))

                RevealAnimatedVisibility(
                    visible = hasUpdate || updating,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(modifier = Modifier.padding(end = 8.dp)) {
                        IconButton(
                            modifier = Modifier.alpha(if (updating) 0f else 1f),
                            backgroundColor = updateBg,
                            enabled = !updating && !module.remove,
                            minHeight = 35.dp,
                            minWidth = 35.dp,
                            onClick = onUpdate,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(
                                    modifier = Modifier.size(20.dp),
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.FileDownloads),
                                    tint = updateTint,
                                    contentDescription = stringResource(R.string.module_update),
                                )
                                Text(
                                    modifier = Modifier.padding(start = 4.dp, end = 3.dp),
                                    text = stringResource(R.string.module_update),
                                    color = updateTint,
                                    fontWeight = FontWeight.Medium,
                                    style = MiuixTheme.textStyles.body1,
                                )
                            }
                        }
                        if (updating) {
                            // 进度胶囊按内容自适应大小，只显示下载图标和进度百分比；填充色更明显。
                            ProgressFillCapsule(
                                progress = updateProgress / 100f,
                                trackColor = updateBg,
                                fillColor = updateTint,
                                contentColor = updateTint,
                                stableContent = { pillContentColor ->
                                    Row(
                                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            modifier = Modifier.size(20.dp),
                                            painter = rememberSymbolPainter(MiuixIcons.Symbol.FileDownloads),
                                            tint = pillContentColor,
                                            contentDescription = null,
                                        )
                                        Text(
                                            modifier = Modifier.padding(start = 6.dp),
                                            text = stringResource(R.string.module_update_progress_percent, 100),
                                            color = pillContentColor,
                                            fontWeight = FontWeight.Medium,
                                            style = MiuixTheme.textStyles.body1,
                                        )
                                    }
                                },
                            ) { pillContentColor ->
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        modifier = Modifier.size(20.dp),
                                        painter = rememberSymbolPainter(MiuixIcons.Symbol.FileDownloads),
                                        tint = pillContentColor,
                                        contentDescription = null,
                                    )
                                    Text(
                                        modifier = Modifier.padding(start = 6.dp),
                                        text = stringResource(R.string.module_update_progress_percent, updateProgress),
                                        color = pillContentColor,
                                        fontWeight = FontWeight.Medium,
                                        style = MiuixTheme.textStyles.body1,
                                    )
                                }
                            }
                        }
                    }
                }
                IconButton(
                    minHeight = 35.dp,
                    minWidth = 35.dp,
                    onClick = if (module.remove) onUndoUninstall else onUninstall,
                    backgroundColor = if (module.remove) {
                        secondaryContainer.copy(alpha = 0.8f)
                    } else {
                        secondaryContainer
                    },
                ) {
                    val animatedPadding by animateDpAsState(
                        targetValue = if (!hasUpdate) 10.dp else 0.dp,
                        animationSpec = tween(durationMillis = 300)
                    )
                    Row(
                        modifier = Modifier.padding(horizontal = animatedPadding),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            modifier = Modifier.size(20.dp),
                            painter = if (module.remove) {
                                rememberSymbolPainter(MiuixIcons.Symbol.Undo)
                            } else {
                                rememberSymbolPainter(MiuixIcons.Symbol.Delete)
                            },
                            tint = if (module.remove) actionIconTint else colorScheme.error,
                            contentDescription = null
                        )
                        RevealAnimatedVisibility(
                            visible = !hasUpdate,
                            enter = expandHorizontally(),
                            exit = shrinkHorizontally()
                        ) {
                            Text(
                                modifier = Modifier.padding(start = 4.dp, end = 3.dp),
                                text = stringResource(
                                    if (module.remove) R.string.undo else R.string.uninstall
                                ),
                                color = if (module.remove) actionIconTint else colorScheme.error,
                                fontWeight = FontWeight.Medium,
                                style = MiuixTheme.textStyles.body1,
                            )
                        }
                    }
                }
            }
        }
    }
}
