package com.sukisu.ultra.ui.screen.about

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.sukisu.ultra.ui.component.material.LargeFlexibleTopAppBar
import com.sukisu.ultra.ui.component.material.PublishedWithChanges
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.Natives
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.util.CustomTextKey
import com.sukisu.ultra.ui.util.customText
import com.sukisu.ultra.ui.component.ModuleEcoBadge
import com.sukisu.ultra.ui.component.material.ExpressiveScaffold
import com.sukisu.ultra.ui.component.material.IconTile
import com.sukisu.ultra.ui.component.material.SegmentedColumn
import com.sukisu.ultra.ui.component.material.SegmentedListItem
import com.sukisu.ultra.ui.component.material.SegmentedSwitchItem
import com.sukisu.ultra.ui.component.material.TonalCard
import com.sukisu.ultra.ui.component.material.TopBarBackButton
import com.sukisu.ultra.ui.component.material.expressiveTopAppBarColors
import com.sukisu.ultra.ui.util.stableNavigationBars

@Composable
fun AboutScreenMaterial(
    state: AboutUiState,
    actions: AboutScreenActions,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val isKsuValid = remember { Natives.isManager }
    val onLogoTap = rememberPrereleaseUnlockTapHandler(actions.onUnlockPrereleaseCheck)
    val logoInteractionSource = remember { MutableInteractionSource() }

    ExpressiveScaffold(
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(state.title) },
                navigationIcon = {
                    TopBarBackButton(onClick = actions.onBack)
                },
                colors = expressiveTopAppBarColors(),
                scrollBehavior = scrollBehavior
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .nestedScroll(scrollBehavior.nestedScrollConnection)
        ) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // 月牙和 App 名在同一行、垂直居中对齐；模块生态版徽标在它们下面单独占一行。
                        // 名字不是排在月牙右侧，而是向月牙缺口里收进去：
                        // 月牙在 200dp 绘制画布里，两个尖点在 512 视口 x=348.91 处，
                        // 换算到 78dp 的 Box 里约 x=75.3dp；displaySmall 粗体的首字母 T
                        // 竖直笔划中心距文字排版起点约 11.8dp，因此把名字从 Box 右缘
                        // 往左收 14.5dp（78 - (75.3 - 11.8)），T 的中轴线就落在两尖点连线上。
                        // 用自定义 layout 上报"收缩后"的宽度，Row 居中时仍以月牙+文字的
                        // 实际视觉并集为准，不会被布局槽位带着偏左。
                        Row(
                            modifier = Modifier.then(
                                if (!state.showPrereleaseOption) {
                                    Modifier.clickable(
                                        interactionSource = logoInteractionSource,
                                        indication = null,
                                        onClick = onLogoTap,
                                    )
                                } else Modifier
                            ),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // 和 Miuix 关于页一致：只画应用前景里的那弯月牙，不带自适应图标的圆角底板。
                            // 尺寸也对齐 Miuix：那边把 ic_launcher_foreground 按 200dp 画，
                            // 月牙实际约 75dp 宽（月牙只占 512 视口中间约 38%×36%）。
                            // 不要用 graphicsLayer 放大：那会先把矢量栅格化再拉伸，边缘发虚；
                            // 这里把 Icon 自身量成 200dp 直接按最终分辨率绘制，再用 78dp 的 Box
                            // 居中收口，月牙完整落在版面内，不需要也不要加 clip，不会被裁。
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(78.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_launcher_foreground),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.requiredSize(200.dp),
                                )
                            }
                            Text(
                                text = state.appName,
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.Black,
                                maxLines = 1,
                                modifier = Modifier.layout { measurable, constraints ->
                                    val placeable = measurable.measure(constraints)
                                    val pull = 14.5.dp.roundToPx()
                                    layout(placeable.width - pull, placeable.height) {
                                        placeable.place(-pull, 0)
                                    }
                                },
                            )
                        }
                        // 徽标独立成行，由父 Column 的 CenterHorizontally 居中。
                        // 与第一行的间距对齐卡片下内边距 24dp：这样"徽标到第一行"和
                        // "构建时间到卡片下边框"的视觉距离一致。
                        Spacer(Modifier.height(24.dp))
                        ModuleEcoBadge()
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = state.versionName,
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.about_build_time, state.buildTime),
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.82f),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            item {
                SegmentedColumn(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    item {
                        SegmentedSwitchItem(
                            icon = Icons.Rounded.PublishedWithChanges,
                            title = stringResource(id = R.string.settings_check_update),
                            summary = stringResource(id = R.string.settings_check_update_summary),
                            checked = state.checkUpdate,
                            onCheckedChange = actions.onSetCheckUpdate,
                        )
                    }
                    // 隐藏入口：关于页连续点 App Logo 三次解锁后才出现；总开关关闭时置灰。
                    item(visible = state.showPrereleaseOption) {
                        SegmentedSwitchItem(
                            icon = Icons.Rounded.Science,
                            title = stringResource(id = R.string.settings_check_prerelease_update),
                            summary = stringResource(id = R.string.settings_check_prerelease_update_summary),
                            checked = state.checkPrereleaseUpdate,
                            enabled = state.checkUpdate,
                            onCheckedChange = actions.onSetCheckPrereleaseUpdate,
                        )
                    }
                    item(visible = isKsuValid) {
                        SegmentedSwitchItem(
                            icon = Icons.Rounded.Extension,
                            title = stringResource(id = R.string.settings_module_check_update),
                            summary = stringResource(id = R.string.settings_check_update_summary),
                            checked = state.checkModuleUpdate,
                            onCheckedChange = actions.onSetCheckModuleUpdate,
                        )
                    }
                    // 管理器自更新后是否删掉下载的 APK：与更新检查放一起，用户能一处配完
                    item {
                        SegmentedSwitchItem(
                            icon = Icons.Rounded.Delete,
                            title = customText(CustomTextKey.SETTING_AUTO_DELETE_UPDATE_APK),
                            summary = stringResource(id = R.string.settings_auto_delete_update_apk_summary),
                            checked = state.autoDeleteUpdateApk,
                            onCheckedChange = actions.onSetAutoDeleteUpdateApk,
                        )
                    }
                }
            }
            item {
                SegmentedColumn(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    content = state.links.map { linkInfo ->
                        {
                            SegmentedListItem(
                                onClick = { actions.onOpenLink(linkInfo.url) },
                                leadingContent = {
                                    IconTile(
                                        icon = linkInfo.icon.toMaterialIcon(),
                                        contentDescription = linkInfo.fullText,
                                    )
                                },
                                headlineContent = { Text(linkInfo.fullText) },
                                // 第二行小字给出仓库地址本身
                                supportingContent = {
                                    Text(
                                        text = linkInfo.url,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            )
                        }
                    }
                )
            }
            item {
                Spacer(
                    Modifier.height(
                    WindowInsets.stableNavigationBars.asPaddingValues().calculateBottomPadding() +
                            WindowInsets.captionBar.asPaddingValues().calculateBottomPadding()
                    )
                )
            }
        }
    }
}

private fun AboutLinkIcon.toMaterialIcon(): ImageVector = when (this) {
    AboutLinkIcon.SourceCode -> Icons.Rounded.Code
    AboutLinkIcon.IssueFeedback -> Icons.Rounded.BugReport
    AboutLinkIcon.ModuleUpload -> Icons.Rounded.CloudUpload
    AboutLinkIcon.Generic -> Icons.Rounded.Link
}
