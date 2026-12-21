@file:Suppress("RETURN_VALUE_NOT_USED", "RETURN_VALUE_NOT_USED_COERCION")

package com.sukisu.ultra.ui.screen.upload

import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.theme.isInDarkTheme
import com.sukisu.ultra.ai.api.UiSemanticColors
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.component.TopBarVeil
import top.yukonga.miuix.kmp.blur.layerBackdrop
import com.sukisu.ultra.ui.util.MineModule
import com.sukisu.ultra.ui.util.ProgressItem
import com.sukisu.ultra.ui.util.ProgressStage
import com.sukisu.ultra.ui.util.formatEpochTime
import com.sukisu.ultra.ui.util.labelRes
import com.sukisu.ultra.ui.util.progressKey
import com.sukisu.ultra.ui.util.progressVersions
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import com.sukisu.ultra.ui.component.miuix.appCardGlassRim
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import com.sukisu.ultra.ui.component.miuix.TopAppBar



import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * 上传记录（Miuix）：与 [ModuleUploadHistoryMaterial] 同一份状态、同一组规则。
 *
 * 一个模块一张卡，收起只报「投过几版」，点开才列每一版与它的时间；本地装着更新的一版时，
 * 卡片右上角挂「上传更新」——与列表页那一枚标签同一条判据（[ModuleUploadRules.showsUploadUpdate]）。
 *
 * 骨架照列表页与上游详情页抄：`MiuixScrollBehavior` 负责标题随滚动收起，
 * `BlurredBar` + `barColor` 负责开了模糊时顶栏透出毛玻璃——这两件任何一件缺了，
 * 从列表页点进来都会看到一次明显的样式跳变。
 */
@Composable
fun ModuleUploadHistoryMiuix(
    /** 已装模块的当前状态：只用来判断「本地这一版比投过的新」。 */
    state: ModuleUploadListState,
    mine: MineState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    /** 给某个模块挑一枚新版本的 zip；与主列表共用同一个 SAF 启动器与同一道闸门。 */
    onPickForMine: (MineModule) -> Unit,
    /** 退出当前上传身份：退出后要重新做一次签名核验，换账号也在这里换。 */
    onSignOut: () -> Unit,
    /** 收录进度，键是 `id@版本号`（见 [progressKey]）。 */
    progress: Map<String, ProgressItem> = emptyMap(),
    progressLoading: Boolean = false,
    progressError: String? = null,
    /** 正在看哪几个模块的进度（null = 弹层关着）。 */
    progressDialogIds: List<String>? = null,
    /** 打开某个模块的进度；[progressDialogIds] 由 ViewModel 落定。 */
    onOpenProgress: (String) -> Unit = {},
    onCloseProgress: () -> Unit = {},
    onRefreshProgress: () -> Unit = {},
    /** 「打开商店」的去处（只在某版已收录时出现）。 */
    onOpenStore: () -> Unit = {},
) {
    val uriHandler = LocalUriHandler.current
    val enableBlur = LocalEnableBlur.current
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop(enableBlur)
    // 模糊可用时顶栏底色透明，让毛玻璃本身当底色；否则退回表面色。
    val barColor = if (backdrop != null) Color.Transparent else colorScheme.surface
    val haptic = LocalHapticFeedback.current
    val groups = remember(mine.modules) { ModuleUploadRules.groupMine(mine.modules) }
    val installed = remember(state.rows) { state.rows.associateBy { it.id } }
    var expandedId by rememberSaveable { mutableStateOf<String?>(null) }

    // 提示条一次只说一件事，顺序即优先级：先答「能不能用」，再答「为什么是空的」。
    // 刷新中且手里已经有名单时不报「正在加载」：下拉指示器已经说明了。
    //
    // mine.message 交给 Screen 的 Toast（弹完就 consume）：这里再读一次的话，
    // 这一行只存在一帧就被清掉。
    val notice: String? = when {
        mine.loading && groups.isEmpty() -> stringResource(R.string.module_upload_mine_loading)
        mine.needVerify -> stringResource(R.string.module_upload_mine_need_verify)
        mine.failed -> stringResource(R.string.module_upload_mine_failed)
        mine.degraded -> stringResource(R.string.module_upload_mine_degraded)
        else -> null
    }
    // 空态与提示条互斥：一句「还没投过」前面不该再压一条错误说明。
    val empty = groups.isEmpty() && !mine.loading && notice == null
    // 进度弹层只算「正在看的那个模块」那几行：ids 由 ViewModel 决定，这里只把
    // /mine 的版本清单与 /progress 的结果合起来（这一版查不到时 progress 为 null）。
    val dialogVersions = remember(progressDialogIds, mine.modules, progress) {
        progressVersions(mine.modules, progressDialogIds.orEmpty(), progress)
    }

    Scaffold(
        topBar = {
            // 悬浮/自定义背景下顶栏自身没有底色，必须套一层与 AppScaffold 相同的 veil；
            // 否则列表会从透明顶栏底下穿出来（标准样式看不出来，悬浮样式一眼穿帮）。
            TopBarVeil(colorScheme.surface) {
                BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
                    TopAppBar(
                        color = barColor,
                        title = stringResource(R.string.module_upload_mine_entry_title),
                        scrollBehavior = scrollBehavior,
                        actions = {
                            // 换账号只能在这里：身份页核验过就不出现了，退出是唯一回头路。
                            // 登出清身份、代价不小：红字警示，别让它看起来像普通操作。
                            // 用图标而非文字：悬浮顶栏样式会把 actions 塞进 48dp 圆胶囊。
                            IconButton(onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onSignOut()
                            }) {
                                Icon(
                                    // 例外：miuix 符号集没有「登出/退出」字形（Unlock / Power 语义
                                    // 都不是退出账号），暂留 Material ExitToApp，后续拿到对等符号再换。
                                    imageVector = Icons.AutoMirrored.Rounded.ExitToApp,
                                    contentDescription = stringResource(R.string.module_upload_session_signout),
                                    tint = colorScheme.error,
                                )
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onBack()
                            }) {
                                val layoutDirection = LocalLayoutDirection.current
                                Icon(
                                    modifier = Modifier.graphicsLayer {
                                        if (layoutDirection == LayoutDirection.Rtl) scaleX = -1f
                                    },
                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                    contentDescription = null,
                                    tint = colorScheme.onSurface,
                                )
                            }
                        },
                        // 刷新不在顶栏：这一页只有一件可刷的事，改成列表下拉（见下面 PullToRefresh）。
                    )
                }
            }
        },
        contentWindowInsets = WindowInsets.systemBars.add(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        // 下拉刷新：全页只有这一件可刷的事，手势比顶栏那颗键更短。
        // isRefreshing 跟 mine.loading 走 —— 这一页没有「首次载入」与「重新拉」
        // 两种语义，两者都是打一次 GET /mine。
        val refreshTexts = listOf(
            stringResource(R.string.refresh_pulling),
            stringResource(R.string.refresh_release),
            stringResource(R.string.refresh_refresh),
            stringResource(R.string.refresh_complete),
        )
        Box(modifier = Modifier.fillMaxSize().then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)) {
        PullToRefresh(
            isRefreshing = mine.loading,
            onRefresh = {
                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                onRefresh()
            },
            refreshTexts = refreshTexts,
            // 只留顶部：下拉指示器要落在顶栏下面，不能钻进标题栏里。
            contentPadding = PaddingValues(top = innerPadding.calculateTopPadding()),
        ) {
            Box {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxHeight()
                        .scrollEndHaptic()
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
                        .padding(horizontal = 12.dp),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        // 底边自己补导航栏：Scaffold 的 insets 只留了水平方向。
                        bottom = innerPadding.calculateBottomPadding() +
                            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                    ),
                    // 卡片间的纵向间距统一由列表负责：卡片自己再带 padding，两种间距会叠起来。
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    overscrollEffect = null,
                ) {
                    item {
                        Text(
                            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp),
                            text = stringResource(R.string.module_upload_mine_entry_summary),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }

                    if (notice != null) {
                        item {
                            Text(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp),
                                text = notice,
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }

                    if (empty) {
                        item { HistoryEmptyMiuix() }
                    }

                    items(groups, key = { it.id }) { group ->
                        val local = installed[group.id]
                        HistoryCardMiuix(
                            group = group,
                            expanded = expandedId == group.id,
                            onToggle = { expandedId = if (expandedId == group.id) null else group.id },
                            // 本地装着更新的一版才有「上传更新」：与列表页那一枚标签同一条判据。
                            uploadUpdate = local != null && ModuleUploadRules.showsUploadUpdate(
                                localVersionCode = local.versionCode,
                                status = local.status,
                                uploadedVersionCode = group.latestVersionCode,
                            ),
                            picking = state.pickingFor != null,
                            pickingThis = state.pickingFor == group.id,
                            onPick = { onPickForMine(group.latest) },
                            // 徽标只认最新一版：收起状态下用户最想知道的是「现在这版到哪了」。
                            latestProgress = state.progress[progressKey(group.id, group.latestVersionCode)],
                            progressLoading = progressLoading,
                            onOpenProgress = { onOpenProgress(group.id) },
                        )
                    }

                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
        }
    }

    // 进度弹层：只在 ViewModel 说「开着」时出现。关掉即停轮询（那边看 progressDialogIds）。
    if (progressDialogIds != null) {
        UploadProgressDialogMiuix(
            versions = dialogVersions,
            loading = progressLoading,
            error = progressError,
            onRetry = onRefreshProgress,
            onDismiss = onCloseProgress,
            onOpenPr = { url -> runCatching { uriHandler.openUri(url) } },
            onOpenStore = {
                onCloseProgress()
                onOpenStore()
            },
        )
    }
}

/**
 * 空态（Miuix）：与列表页 [EmptyStateMiuix] 同结构。
 *
 * 这一页在「从来没投过」时是用户唯一能看到的画面，还兼任「这页是干什么的」——
 * 一行灰字撑不起这两个职责，看起来像加载失败了。
 */
@Composable
private fun HistoryEmptyMiuix() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Notes),
            // 下面两行字已经把话说完了，图标不再重复念一遍。
            contentDescription = null,
            modifier = Modifier.size(32.dp),
            tint = colorScheme.onSurfaceVariantSummary.copy(alpha = 0.35f),
        )
        Text(
            modifier = Modifier.padding(top = 10.dp),
            text = stringResource(R.string.module_upload_mine_empty),
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            color = colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            modifier = Modifier.padding(top = 4.dp),
            text = stringResource(R.string.module_upload_mine_empty_summary),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
    }
}

/** 一个模块一张卡：收起时只有名字与版本数，展开才画它投过的每一版。 */
@Composable
private fun HistoryCardMiuix(
    group: ModuleUploadRules.MineGroup,
    expanded: Boolean,
    onToggle: () -> Unit,
    /** 本地装着比投过的更新的一版。 */
    uploadUpdate: Boolean,
    picking: Boolean,
    pickingThis: Boolean,
    onPick: () -> Unit,
    /** 最新一版的收录进度；null = 还没查到（按「已提交」灰签兜底或转圈）。 */
    latestProgress: ProgressItem?,
    /** 进度正在请求中：还没拿到任何读数时徽标位转圈。 */
    progressLoading: Boolean,
    /** 打开这个模块的收录进度（弹层）。 */
    onOpenProgress: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    // 名字左缘：图标块 36dp + 12dp 间距。展开区缩进到这条竖线上。
    val nameIndent = 48.dp
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .appCardGlassRim()
            // 展开区不是瞬移出来的：高度变化交给 animateContentSize 缓过去，
            // 与列表页的行卡片同一套节奏（tween 300）。
            .animateContentSize(animationSpec = tween(durationMillis = 300)),
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
            onToggle()
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // 与列表页同一个图标块：这一页和列表页说的是同一批模块，
                // 换个样子会让人以为它们不是一回事。
                RowIconTileMiuix()
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.name.ifBlank { group.id },
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        modifier = Modifier.padding(top = 2.dp),
                        // 名字可能缺（老条目），id 一定在；版本数就是「点开能看到几行」。
                        text = "${group.id} · " + stringResource(
                            R.string.module_upload_history_versions,
                            group.versions.size,
                        ),
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (uploadUpdate) {
                    TagMiuix(
                        text = stringResource(R.string.module_upload_tag_upload_update),
                        background = colorScheme.primaryContainer,
                        content = colorScheme.onPrimaryContainer,
                    )
                }
                // 收录进度徽标：彩色状态签替代原先的文字按钮——收起状态下不展开
                // 就能看到「这版到哪了」；外面包一层 Box 承接点击（TagMiuix 没有
                // modifier 参数），点徽标不会触发卡片自己的展开/收起。
                if (latestProgress == null && progressLoading) {
                    Box(modifier = Modifier.clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onOpenProgress()
                    }) {
                        CircularProgressIndicator(
                            progress = null,
                            size = 16.dp,
                            strokeWidth = 2.dp,
                        )
                    }
                } else {
                    val stage = latestProgress?.stage ?: ProgressStage.SUBMITTED
                    // 专用大号徽标：通用 TagMiuix 是给列表行的小签（10sp），在卡片标题行
                    // 上「这一版到哪了」是主信息，按正文小字放大一档。
                    Box(
                        modifier = Modifier
                            // 先按徽标的 8dp 圆角裁剪再挂点击态，水波纹才贴着圆角签不冒出四角。
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onOpenProgress()
                            }
                            .background(
                                color = when (stage) {
                                    // 卡片底色本身就是 surfaceContainer，同色签底会和卡片糊在一起；
                                    // 用高一级的 surfaceContainerHighest 才看得出「这是一枚徽标」。
                                    ProgressStage.SUBMITTED -> colorScheme.surfaceContainerHighest
                                    ProgressStage.REVIEWING -> colorScheme.tertiaryContainer
                                    ProgressStage.MERGED -> colorScheme.secondaryContainer
                                    ProgressStage.PUBLISHED -> if (isInDarkTheme()) {
                                        UiSemanticColors.SuccessContainerDark
                                    } else {
                                        UiSemanticColors.SuccessContainerLight
                                    }
                                    ProgressStage.REJECTED -> colorScheme.errorContainer
                                },
                                shape = RoundedCornerShape(8.dp),
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = stringResource(stage.labelRes()),
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.Bold,
                            color = when (stage) {
                                ProgressStage.SUBMITTED -> colorScheme.onSurfaceVariantSummary
                                ProgressStage.REVIEWING -> colorScheme.onTertiaryContainer
                                ProgressStage.MERGED -> colorScheme.onSecondaryContainer
                                ProgressStage.PUBLISHED -> if (isInDarkTheme()) {
                                    UiSemanticColors.OnSuccessContainerDark
                                } else {
                                    UiSemanticColors.OnSuccessContainerLight
                                }
                                ProgressStage.REJECTED -> colorScheme.onErrorContainer
                            },
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = nameIndent),
                    // 版本行是一份清单，不是几段话：2dp 让它们读起来是一组，
                    // 与列表页展开区的 4dp（段落间距）刻意不同。
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    group.versions.forEach { version ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                // 版本号缺了就退回版本代号：两个字段服务端都可能没给，
                                // 但总得让每一行有能区分开的东西。
                                text = version.version.ifBlank { "#${version.versionCode}" },
                                modifier = Modifier.weight(1f),
                                style = MiuixTheme.textStyles.footnote1,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val time = formatEpochTime(context, version.time)
                            if (time.isNotEmpty()) {
                                Text(
                                    text = time,
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                    // 挑包要弹系统选择器，回来之前这一行没有任何反馈——正在挑的那张卡
                    // 转圈并把按钮禁掉，其余卡一起禁用（闸门本来就是全局的）。
                    if (pickingThis) {
                        Row(
                            modifier = Modifier.padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                progress = null,
                                size = 16.dp,
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = stringResource(R.string.module_upload_picking),
                                style = MiuixTheme.textStyles.footnote1,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    } else {
                        // 收成右对齐的一枚小按钮：原先「整幅宽按钮 + 一行说明」把展开区
                        // 撑得很空，版本清单已经把上下文说清了，说明文字是重复的。
                        TextButton(
                            modifier = Modifier
                                .align(Alignment.End)
                                .padding(top = 2.dp),
                            text = stringResource(R.string.module_upload_mine_update),
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                onPick()
                            },
                            enabled = !picking,
                        )
                    }
                }
            }
        }
    }
}
