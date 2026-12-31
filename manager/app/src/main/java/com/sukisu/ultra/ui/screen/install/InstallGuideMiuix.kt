package com.sukisu.ultra.ui.screen.install

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.component.miuix.MiuixBackButton
import com.sukisu.ultra.ui.component.miuix.TopAppBar
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.stableNavigationBarsPadding
import com.sukisu.ultra.ui.util.stableSystemBarsForVisualComponents
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** 安装说明页（Miuix 皮肤）。 */
@Composable
internal fun InstallGuideMiuix(
    info: InstallGuideInfo?,
    onBack: () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberBlurBackdrop(LocalEnableBlur.current)
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val translucentBar = backdrop != null || hasCustomBackground
    val barColor = if (translucentBar) Color.Transparent else colorScheme.surface
    val guide = info?.let { installGuideSections(it) }

    AppScaffold(
        containerColor = if (hasCustomBackground) Color.Transparent else colorScheme.surface,
        topBar = {
            BlurredBar(backdrop = backdrop, scrollBehavior = scrollBehavior) {
                TopAppBar(
                    color = barColor,
                    title = stringResource(R.string.install_guide_title),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        MiuixBackButton(
                            onClick = onBack,
                            tint = colorScheme.onBackground,
                        )
                    },
                )
            }
        },
        popupHost = { },
        contentWindowInsets = WindowInsets.stableSystemBarsForVisualComponents.only(WindowInsetsSides.Horizontal),
    ) { innerPadding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxHeight()
                    .scrollEndHaptic()
                    .overScrollVertical()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = PaddingValues(top = innerPadding.calculateTopPadding() + 12.dp),
                overscrollEffect = null,
            ) {
                item(key = "guide-device-status") {
                    val guideInfo = info
                    if (guideInfo != null) {
                        InstallDeviceInfoCardMiuix(
                            isGki = guideInfo.isGki,
                            kmi = guideInfo.kmi,
                            slot = if (guideInfo.isAb) guideInfo.slot else "",
                            modifier = Modifier
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 12.dp),
                        )
                    }
                }

                if (guide != null) {
                    item(key = "guide-quick-title") {
                        SmallTitle(text = stringResource(R.string.install_guide_section_quick_title))
                    }
                    item(key = "guide-quick") {
                        GuideCard {
                            guide.quickPairs.forEach { (scene, pick) ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = scene,
                                        style = MiuixTheme.textStyles.body2,
                                        fontWeight = FontWeight.Medium,
                                        color = colorScheme.onSurface,
                                    )
                                    Text(
                                        text = pick,
                                        style = MiuixTheme.textStyles.body2,
                                        color = colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }

                    item(key = "guide-methods-title") {
                        SmallTitle(text = stringResource(R.string.install_guide_section_methods_title))
                    }
                    item(key = "guide-methods") {
                        GuideCard {
                            guide.methods.forEach { (title, body) ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = title,
                                        style = MiuixTheme.textStyles.body2,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onSurface,
                                    )
                                    Text(
                                        text = body,
                                        style = MiuixTheme.textStyles.body2,
                                        color = colorScheme.onSurfaceContainerVariant,
                                    )
                                }
                            }
                        }
                    }

                    item(key = "guide-glossary-title") {
                        SmallTitle(text = stringResource(R.string.install_guide_section_glossary_title))
                    }
                    item(key = "guide-glossary") {
                        GuideCard {
                            guide.glossary.forEach { (term, desc) ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = term,
                                        style = MiuixTheme.textStyles.body2,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onSurface,
                                    )
                                    Text(
                                        text = desc,
                                        style = MiuixTheme.textStyles.body2,
                                        color = colorScheme.onSurfaceContainerVariant,
                                    )
                                }
                            }
                        }
                    }

                    item(key = "guide-faq-title") {
                        SmallTitle(text = stringResource(R.string.install_guide_section_faq_title))
                    }
                    item(key = "guide-faq") {
                        GuideCard {
                            guide.faq.forEach { (q, a) ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = q,
                                        style = MiuixTheme.textStyles.body2,
                                        fontWeight = FontWeight.Bold,
                                        color = colorScheme.onSurface,
                                    )
                                    Text(
                                        text = a,
                                        style = MiuixTheme.textStyles.body2,
                                        color = colorScheme.onSurfaceContainerVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "guide-bottom") {
                    Spacer(modifier = Modifier.height(24.dp).stableNavigationBarsPadding())
                }
            }
        }
    }
}

@Composable
private fun GuideCard(content: @Composable ColumnScope.() -> Unit) {
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
        insideMargin = PaddingValues(16.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}
