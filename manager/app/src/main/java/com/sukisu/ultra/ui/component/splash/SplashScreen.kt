package com.sukisu.ultra.ui.component.splash

import android.graphics.Path as AndroidPath
import android.graphics.RectF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

private const val EXIT_DURATION_MS = 360

// 与 tools/generate_app_icon.py 保持同一套数值：夜空渐变、月牙比例、星点位置与动画时间轴
private const val COLOR_BG_CENTER = 0xFF242C68
private const val COLOR_BG_EDGE = 0xFF0C1026
private const val COLOR_MOON = 0xFFFFE8A3

private const val ANIM_MOON_HOLD = 100
private const val ANIM_MAIN_DURATION = 420
private const val ANIM_STAR_FIRST_DELAY = ANIM_MOON_HOLD + 70
private const val ANIM_STAR_STAGGER = 65
private const val ANIM_STAR_DURATION = 250

// 月牙：外圆半径 = min(宽,高) × 0.22；外圆圆心在屏幕水平中心右偏 0.1594R（缺口水平朝右，不旋转）
private const val MOON_R_FRAC = 0.22f
private const val MOON_CY_FRAC = 0.40f
private const val MOON_DX_FRAC = 0.1594f
private const val CUT_DX = 56f / 138f
private const val CUT_R = 112f / 138f

// 系统 Splash（Android 12+ SplashScreen）的图标框是 240dp 居中，ic_launcher_splash_foreground 里月牙是 0.80 倍缩放。
// 全屏启动页第一帧必须和这个落点完全重合，再平滑放大上移到终态，否则两层切换会「跳一下」。
private const val SYS_SPLASH_ICON_DP = 240f
private const val SPLASH_MOON_SCALE = 0.80f
private const val ICON_VIEW = 512f
private const val ICON_MOON_R = 138f
private const val ICON_MOON_CX = 278f
private const val ICON_MOON_CY = 256f
private const val ICON_CENTER = 256f

private val SPARKLE_SCALE_KEYS = listOf(
    0.0f to 0.0f, 0.38f to 1.22f, 0.58f to 0.84f, 0.76f to 1.12f, 0.90f to 0.96f, 1.0f to 1.0f
)
private val SPARKLE_ROT_KEYS = listOf(
    0.0f to -40.0f, 0.38f to -12.0f, 0.58f to 4.0f, 0.76f to -2.0f, 0.90f to 1.0f, 1.0f to 0.0f
)
private val DOT_SCALE_KEYS = listOf(
    0.0f to 0.0f, 0.32f to 1.25f, 0.55f to 0.55f, 0.74f to 1.12f, 0.88f to 0.90f, 1.0f to 1.0f
)

/**
 * 一颗星：fx/fy 是相对屏幕宽/高的位置比例（relMoon=true 时相对月牙外圆圆心，单位 R）；
 * sizeR 为相对月牙外圆半径 R 的尺寸（星芒=尖端半径，圆点=圆半径）。
 */
private data class StarSpec(
    val fx: Float,
    val fy: Float,
    val sparkle: Boolean,
    val sizeR: Float,
    val alpha: Float,
    val relMoon: Boolean = false,
)

// 7 颗星：6 颗撒在屏幕四角与边缘，第 7 颗大星芒落在月牙缺口里当视觉焦点
private val STARS = listOf(
    StarSpec(0.140f, 0.170f, true, 0.120f, 0.95f),   // 左上角
    StarSpec(0.860f, 0.125f, false, 0.074f, 0.92f),  // 右上角
    StarSpec(0.150f, 0.760f, true, 0.090f, 0.85f),   // 左下角
    StarSpec(0.095f, 0.685f, false, 0.050f, 0.80f),  // 左下偏内（与左下星芒成对）
    StarSpec(0.865f, 0.800f, false, 0.056f, 0.80f),  // 右下角
    StarSpec(0.700f, 0.860f, false, 0.045f, 0.70f),  // 底部偏右
    StarSpec(0.855f, -0.054f, true, 0.155f, 1.00f, relMoon = true), // 月牙缺口内·大星芒
)

private fun interp(keys: List<Pair<Float, Float>>, f: Float): Float {
    val c = f.coerceIn(0f, 1f)
    for (i in 0 until keys.size - 1) {
        val (f0, v0) = keys[i]
        val (f1, v1) = keys[i + 1]
        if (c <= f1) {
            val t = if (f1 > f0) ((c - f0) / (f1 - f0)).coerceIn(0f, 1f) else 1f
            return v0 + (v1 - v0) * t
        }
    }
    return keys.last().second
}

private fun sparklePath(cx: Float, cy: Float, r: Float): Path = Path().apply {
    moveTo(cx, cy - r)
    quadraticBezierTo(cx, cy, cx + r, cy)
    quadraticBezierTo(cx, cy, cx, cy + r)
    quadraticBezierTo(cx, cy, cx - r, cy)
    quadraticBezierTo(cx, cy, cx, cy - r)
    close()
}

private fun DrawScope.drawNightSky(elapsedMs: Long) {
    val w = size.width
    val h = size.height

    // 1. 整屏渐变夜空（中心 #242C68 → 边缘 #0C1026）
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color(COLOR_BG_CENTER), Color(COLOR_BG_EDGE)),
            center = Offset(w * 0.5f, h * 0.34f),
            radius = max(w, h) * 0.95f,
        ),
        size = size,
    )

    // 终态几何（全屏布局）
    val rEnd = min(w, h) * MOON_R_FRAC
    val cxEnd = w / 2f + MOON_DX_FRAC * rEnd
    val cyEnd = h * MOON_CY_FRAC

    // 起始态：严格复刻系统 Splash 里月牙的落点（240dp 图标框居中、月牙 0.80 倍缩放）
    //   外圆半径 = 0.80 × 138 / 512 × 240dp ≈ 51.75dp
    //   外圆圆心相对屏幕中心右偏 = (278 - 256) × 0.80 / 512 × 240dp ≈ 8.25dp
    val rStart = SPLASH_MOON_SCALE * ICON_MOON_R / ICON_VIEW * SYS_SPLASH_ICON_DP.dp.toPx()
    val cxStart = w / 2f + (ICON_MOON_CX - ICON_CENTER) * SPLASH_MOON_SCALE / ICON_VIEW * SYS_SPLASH_ICON_DP.dp.toPx()
    val cyStart = h / 2f

    // 接棒过渡：先停留在系统落点 100ms，再用 420ms 平滑放大 + 上移到全屏终态（先快后慢），与系统退出淡出一同进行
    val mt = ((elapsedMs - ANIM_MOON_HOLD) / ANIM_MAIN_DURATION.toFloat()).coerceIn(0f, 1f)
    val me = 1f - (1f - mt).pow(3)
    val r = rStart + (rEnd - rStart) * me
    val mx = cxStart + (cxEnd - cxStart) * me
    val my = cyStart + (cyEnd - cyStart) * me
    val cutR = r * CUT_R
    val cutCx = mx + r * CUT_DX

    val outer = RectF(mx - r, my - r, mx + r, my + r)
    val cut = RectF(cutCx - cutR, my - cutR, cutCx + cutR, my + cutR)
    val path = AndroidPath().apply { addOval(outer, AndroidPath.Direction.CW) }
    val cutPath = AndroidPath().apply { addOval(cut, AndroidPath.Direction.CW) }
    path.op(cutPath, AndroidPath.Op.DIFFERENCE)
    drawPath(path.asComposePath(), Color(COLOR_MOON))

    // 3. 7 颗星：按 70ms 间隔逐颗弹出 → 回缩 → 再闪 → 定住；之后轻轻呼吸闪烁
    val white = Color.White
    val t = elapsedMs.toFloat()
    STARS.forEachIndexed { index, star ->
        val startDelay = (ANIM_STAR_FIRST_DELAY + index * ANIM_STAR_STAGGER).toFloat()
        val settleAt = startDelay + ANIM_STAR_DURATION
        var s = 0f
        var rot = 0f
        var twinkle = 0f
        if (t > startDelay) {
            val f = ((t - startDelay) / ANIM_STAR_DURATION).coerceAtMost(1f)
            s = interp(if (star.sparkle) SPARKLE_SCALE_KEYS else DOT_SCALE_KEYS, f)
            if (star.sparkle) rot = interp(SPARKLE_ROT_KEYS, f)
        }
        if (t > settleAt) {
            val phase = index * 1.7f
            twinkle = sin(((t - settleAt) / 1000f) * 2f * PI.toFloat() * 1.3f + phase)
            s *= 1f + 0.10f * twinkle
        }
        if (s <= 0f) return@forEachIndexed

        val cx = if (star.relMoon) mx + star.fx * r else star.fx * w
        val cy = if (star.relMoon) my + star.fy * r else star.fy * h
        val sz = star.sizeR * r
        val pivot = Offset(cx, cy)
        val haloAlpha = (star.alpha * (if (star.sparkle) 0.14f else 0.13f) * (1f + 0.35f * twinkle)).coerceIn(0f, 1f)
        val coreAlpha = (star.alpha * (1f + 0.10f * twinkle)).coerceIn(0f, 1f)

        rotate(rot, pivot) {
            scale(s, s, pivot) {
                drawCircle(
                    color = white.copy(alpha = haloAlpha),
                    radius = sz * (if (star.sparkle) 1.55f else 2.35f),
                    center = pivot,
                )
                if (star.sparkle) {
                    drawPath(sparklePath(cx, cy, sz), white.copy(alpha = coreAlpha))
                } else {
                    drawCircle(color = white.copy(alpha = coreAlpha), radius = sz, center = pivot)
                }
            }
        }
    }
}

/**
 * 全屏沉浸启动页：整屏渐变夜空 + 月牙升起 + 7 颗星逐颗弹出闪烁，随后淡入 App 名与标语。
 * 系统 Splash（Android 12+）只负责同色背景 + 居中月牙，这里接棒做全屏画面。
 */
@Composable
fun SplashScreen(
    isReady: Boolean,
    minDurationMs: Long = 850L,
    onDismissed: () -> Unit = {},
) {
    var contentVisible by remember { mutableStateOf(false) }
    var exitTriggered by remember { mutableStateOf(false) }
    var splashDismissed by remember { mutableStateOf(false) }
    val currentOnDismissed by rememberUpdatedState(onDismissed)
    val exitTriggeredState by rememberUpdatedState(exitTriggered)

    var elapsedMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        contentVisible = true
        val start = withFrameMillis { it }
        while (true) {
            // 退出触发后停止逐帧刷新：退出动画期间不再每帧重组，避免空转耗 GPU。
            if (exitTriggeredState) break
            elapsedMs = withFrameMillis { it } - start
        }
    }

    LaunchedEffect(isReady) {
        if (isReady) {
            delay(minDurationMs)
            exitTriggered = true
            delay(EXIT_DURATION_MS.toLong() + 20L)
            splashDismissed = true
            currentOnDismissed()
        }
    }

    if (splashDismissed) return

    AnimatedVisibility(
        visible = !exitTriggered,
        enter = EnterTransition.None, // 第一帧直接不透明呈现：与系统 Splash 的月牙落点重合，避免两层交叉淡入出现重影/变暗
        exit = fadeOut(tween(EXIT_DURATION_MS, easing = FastOutSlowInEasing)) +
            scaleOut(
                targetScale = 1.05f,
                animationSpec = tween(EXIT_DURATION_MS, easing = FastOutSlowInEasing),
            ),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(COLOR_BG_EDGE))
                .pointerInput(Unit) {},
        ) {
            val density = LocalDensity.current
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawNightSky(elapsedMs)
            }

            // App 名放在月牙下方：竖屏约 55.6% 高度处；横屏/矮屏时自动避让月牙底部
            val rPx = min(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()) * MOON_R_FRAC
            val moonBottomPx = constraints.maxHeight * MOON_CY_FRAC + rPx
            val titleTopPx = maxOf(constraints.maxHeight * 0.556f, moonBottomPx + with(density) { 18.dp.toPx() })
            val titleTopDp = with(density) { titleTopPx.toDp() }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(titleTopDp))

                AnimatedVisibility(
                    visible = contentVisible,
                    enter = fadeIn(tween(420, delayMillis = 200, easing = FastOutSlowInEasing)),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(id = R.string.app_name),
                            color = Color.White,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = stringResource(id = R.string.splash_krs_expansion),
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = contentVisible,
                enter = fadeIn(tween(450, delayMillis = 340, easing = FastOutSlowInEasing)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 30.dp, start = 16.dp, end = 16.dp),
            ) {
                Text(
                    text = stringResource(id = R.string.splash_slogan),
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}