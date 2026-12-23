package com.sukisu.ultra.ui.screen.donate

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.sukisu.ultra.R
import com.sukisu.ultra.ui.component.miuix.AppCard
import com.sukisu.ultra.ui.component.miuix.AppScaffold
import com.sukisu.ultra.ui.component.miuix.SmallTopAppBar
import com.sukisu.ultra.ui.theme.LocalBackgroundImagePath
import com.sukisu.ultra.ui.theme.LocalEnableBlur
import com.sukisu.ultra.ui.util.BlurredBar
import com.sukisu.ultra.ui.util.rememberBlurBackdrop
import com.sukisu.ultra.ui.util.saveDonateCardToGallery
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.sukisu.ultra.ui.util.stableNavigationBarsPadding

@Composable
internal fun DonateMiuix(onBack: () -> Unit) {
    val scrollBehavior = MiuixScrollBehavior()
    // 顶栏跟其它 Miuix 页面同一套「渐进模糊」：有可采样的页面层就把底色让出来，
    // 由 BlurredBar 按滚动进度自己刷霜；模糊总开关关掉时它内部会退回实底。
    val backdrop = rememberBlurBackdrop(LocalEnableBlur.current)
    val hasCustomBackground = LocalBackgroundImagePath.current.isNotEmpty()
    val barColor = if (backdrop != null || hasCustomBackground) Color.Transparent else colorScheme.surface
    // 牌堆状态放在页面级：LazyColumn 回收 item 后也要记住当前是哪一张。
    val deck = rememberDonateDeckState()
    AppScaffold(
        topBar = {
            BlurredBar(backdrop) {
                SmallTopAppBar(
                    title = stringResource(R.string.donate_title),
                    color = barColor,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                contentDescription = stringResource(R.string.donate_back),
                                tint = colorScheme.onSurface,
                            )
                        }
                    },
                    scrollBehavior = scrollBehavior,
                )
            }
        },
    ) { innerPadding ->
        Box(modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .overScrollVertical()
                    .scrollEndHaptic()
                    .stableNavigationBarsPadding(),
                // 顶栏高度交给 contentPadding 而不是 padding：列表要能从半透明顶栏底下穿过去，
                // 模糊才有内容可采；用 padding 的话内容在顶栏下缘就被截断了。
                contentPadding = PaddingValues(
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    bottom = innerPadding.calculateBottomPadding(),
                ),
            ) {
                item { DonateIntroMiuix() }
                item { DonateThanksMiuix() }
                item { DonateCodesMiuix(deck) }
                item { DonateIdentityMiuix() }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

/** 顶部一句说明。 */
@Composable
private fun DonateIntroMiuix() {
    Text(
        text = stringResource(R.string.donate_subtitle),
        style = MiuixTheme.textStyles.footnote1,
        color = colorScheme.onSurfaceVariantSummary,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 2.dp, bottom = 12.dp),
    )
}

/** 感谢与「不打赏也全免费」的承诺，紧跟开场白。 */
@Composable
private fun DonateThanksMiuix() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
    ) {
        Text(
            text = stringResource(R.string.donate_thanks_title),
            style = MiuixTheme.textStyles.body1,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.donate_thanks_body),
            style = MiuixTheme.textStyles.body2,
            lineHeight = 20.sp,
            color = colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * 赞赏码：两张卡像一副牌那样叠着，后一张以底边为轴向右旋开一截，只从右下角露出来。
 *
 * 换牌时前面那张先向左甩出去，再绕过牌堆底部回到后面，另一张顺势顶上来；
 * 拖动时卡片贴着手指走，松手后按行程决定甩出去还是弹回来；全过程走弧线，不做水平平移。
 */
@Composable
private fun DonateCodesMiuix(deck: DonateDeckState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tossShift = with(LocalDensity.current) { (-80).dp.toPx() }
    val tossLift = with(LocalDensity.current) { 16.dp.toPx() }
    val switchLabel = stringResource(R.string.donate_switch_action)
    // 用计数器驱动：连点保存时重新计时，不让上一次的 2 秒把刚变的文案提前改回去。
    var savedTick by remember { mutableIntStateOf(0) }
    val savedRecently = savedTick > 0
    LaunchedEffect(savedTick) {
        if (savedTick > 0) {
            delay(2000)
            savedTick = 0
        }
    }
    // 只有两张卡，只需要「后卡是否已经压到上面」这一位，避免每帧重组整张卡。
    val crossed by remember { derivedStateOf { deck.progress > DeckCrossPoint } }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 32.dp, bottom = 12.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 56.dp)
                .semantics {
                    // 读屏用户没法做手势，这里补一个等价的点击动作。
                    onClick(label = switchLabel) {
                        scope.launch { deck.settle(true) }
                        true
                    }
                }
                .donateDeckGestures(deck),
        ) {
            donateChannels.indices.forEach { index ->
                val isFront = index == deck.front
                DonateCardMiuix(
                    channel = donateChannels[index],
                    modifier = Modifier
                        .fillMaxWidth()
                        // 交叉前前卡在上，交叉后后卡在上；这样都不踩到系统的绘制顺序。
                        .zIndex(if (isFront == crossed) 0f else 1f)
                        .graphicsLayer {
                            // 每帧变化的量都在 draw 阶段读，不触发重组。
                            val visual = donateDeckVisual(
                                progress = deck.progress,
                                incoming = !isFront,
                                tossShift = tossShift,
                                tossLift = tossLift,
                                sign = deck.sign,
                            )
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            rotationZ = visual.rotationZ
                            scaleX = visual.scale
                            scaleY = visual.scale
                            translationX = visual.translationX
                            translationY = visual.translationY
                            alpha = visual.alpha
                        },
                )
            }
        }
        Spacer(Modifier.height(32.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            donateChannels.indices.forEach { index ->
                val active = index == deck.front
                Box(
                    Modifier
                        .size(if (active) 8.dp else 6.dp)
                        .background(
                            color = if (active) {
                                colorScheme.primary
                            } else {
                                colorScheme.primary.copy(alpha = 0.3f)
                            },
                            shape = CircleShape,
                        ),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.donate_swipe_hint),
            style = MiuixTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                val channel = donateChannels[deck.front]
                val label = context.getString(channel.labelRes)
                // 文件名带时间戳，连存同一张也不会在相册里互相覆盖。
                val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        saveDonateCardToGallery(
                            context = context,
                            qrRes = channel.imageRes,
                            logoRes = channel.logoRes,
                            label = label,
                            brandColor = channel.brandColor.toArgb(),
                            displayName = "${channel.fileName}-$stamp",
                        )
                    }
                    Toast.makeText(
                        context,
                        if (saved) R.string.donate_save_success else R.string.donate_save_failed,
                        Toast.LENGTH_SHORT,
                    ).show()
                    if (saved) savedTick++
                }
            },
            colors = ButtonDefaults.buttonColorsPrimary(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
        ) {
            Text(
                text = stringResource(
                    if (savedRecently) R.string.donate_saved else R.string.donate_save,
                ),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

/** 一张赞赏码卡片：白底方图 + 品牌色底条，底条上写渠道名。 */
@Composable
private fun DonateCardMiuix(channel: DonateChannel, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .squircleClip(cornerRadius = 24.dp)
            .background(Color.White),
    ) {
        Image(
            painter = painterResource(channel.imageRes),
            contentDescription = stringResource(channel.labelRes),
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .background(channel.brandColor),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(channel.logoRes),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(channel.labelRes),
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                )
            }
        }
    }
}

/** 核对被打赏人。 */
@Composable
private fun DonateIdentityMiuix() {
    val uriHandler = LocalUriHandler.current
    AppCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(top = 8.dp, bottom = 12.dp),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = stringResource(R.string.donate_identity_title),
            style = MiuixTheme.textStyles.body1,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.donate_identity_body),
            style = MiuixTheme.textStyles.body2,
            lineHeight = 20.sp,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.donate_identity_repo),
            style = MiuixTheme.textStyles.body2,
            lineHeight = 20.sp,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.donate_identity_repo_link),
            style = MiuixTheme.textStyles.body2,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium,
            color = colorScheme.primary,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier
                .clickable { uriHandler.openUri(donateRepoUrl) }
                .padding(vertical = 2.dp),
        )
    }
}
