package com.sukisu.ultra.ui.component.splash

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sukisu.ultra.R
import kotlinx.coroutines.delay
import kotlin.math.max
import com.sukisu.ultra.ui.util.stableNavigationBarsPadding

private const val EXIT_DURATION_MS = 360

// 与 tools/generate_app_icon.py 保持同一套数值：夜空渐变、月牙比例、星点位置与动画时间轴
private const val COLOR_BG_CENTER = 0xFF242C68
private const val COLOR_BG_EDGE = 0xFF0C1026
private const val COLOR_MOON = 0xFFFFE8A3
private const val COLOR_SYS_SPLASH_BG = 0xFF141A44 // 与 colors.xml 的 splash_window_background 一致

// 时间轴（毫秒）：星星延迟 80ms 开始变亮，经 520ms 缓出到满亮并永久停住（不循环）；
// 月牙与星星 600ms 后不再变化，停止逐帧刷新。App 名（200–620ms）与 slogan（260–620ms）
// 淡入后到 850ms 最短展示结束前能完整停留约 230ms，再淡出 360ms。
private const val ANIM_BG_FADE = 420 // 系统 Splash 纯色背景 → 渐变夜空 的交叉淡入时长，第一帧仍是纯色不闪变
private const val ANIM_STAR_DELAY = 80
private const val ANIM_STAR_RISE = 520
private const val ANIM_STAR_LOW_ALPHA = 0.16f
private const val ANIM_DRAW_END = 600
private const val ANIM_TITLE_DELAY = 200
private const val ANIM_TITLE_DURATION = 420
private const val ANIM_FOOTER_DELAY = 260
private const val ANIM_FOOTER_DURATION = 360

// 月牙比例（相对外圆半径 R，缺口水平朝右，不旋转）：内圆半径 112/138，内圆圆心右偏 56/138
private const val CUT_DX = 56f / 138f
private const val CUT_R = 112f / 138f

// 系统 Splash（Android 12+ SplashScreen）在真机上是 288dp 图标框居中在窗口正中，
// 可见范围是半径约 170.5（512 坐标）的圆。ic_launcher_splash_foreground.xml 里月牙按 0.88 倍缩放
// （较 1.10 缩小 20%）并在画布内上移 42/512（≈23.6dp），距圆形遮罩仍留约 1.6dp 余量。
// 全屏启动页的月牙必须与这个落点完全重合（不放大、不位移），两层衔接才不会「跳一下」。
private const val SYS_SPLASH_ICON_DP = 288f
private const val SPLASH_MOON_SCALE = 0.88f
private const val SPLASH_MOON_SHIFT_UP = 42f
private const val ICON_VIEW = 512f
private const val ICON_MOON_R = 138f
private const val ICON_MOON_CX = 278f
private const val ICON_CENTER = 256f

// 唯一一颗星：位于缺口正中央——把月牙补成完整外圆时要补的那段右半边弧线的中点，
// 即外圆圆心正右方 1.0R 的圆周上（与外圆圆心垂直居中 dy=0），尺寸 0.155R。
private const val STAR_DX_R = 1.00f
private const val STAR_SIZE_R = 0.155f
private const val STAR_HALO_SCALE = 1.55f
private const val STAR_HALO_ALPHA = 0.14f

/** 单位尺寸的星芒（半径 1，圆心在原点），绘制时用 translate/scale 复用，避免每帧 new Path。 */
private val unitSparklePath: Path by lazy {
    Path().apply {
        moveTo(0f, -1f)
        quadraticBezierTo(0f, 0f, 1f, 0f)
        quadraticBezierTo(0f, 0f, 0f, 1f)
        quadraticBezierTo(0f, 0f, -1f, 0f)
        quadraticBezierTo(0f, 0f, 0f, -1f)
        close()
    }
}

private val COLOR_MOON_COMPOSE = Color(COLOR_MOON)
private val COLOR_SYS_SPLASH_BG_COMPOSE = Color(COLOR_SYS_SPLASH_BG)
private val COLOR_WHITE = Color.White

/** 星星亮度曲线：延迟后由低（16%）缓出升到满亮（1.0），之后保持不变，不循环。 */
private fun starAlphaAt(elapsedMs: Long): Float {
    val f = ((elapsedMs - ANIM_STAR_DELAY) / ANIM_STAR_RISE.toFloat()).coerceIn(0f, 1f)
    val progressed = 1f - (1f - f) * (1f - f)
    return ANIM_STAR_LOW_ALPHA + (1f - ANIM_STAR_LOW_ALPHA) * progressed
}

private fun DrawScope.drawNightSky(
    elapsedMs: Long,
    nightBrush: Brush,
    moonOuter: Path,
    moonCut: Path,
    moonResult: Path,
) {
    val w = size.width
    val h = size.height

    // 1. 整屏渐变夜空（中心 #242C68 → 边缘 #0C1026）：渐变在 drawWithCache 里按尺寸缓存
    //    第一帧先盖一层与系统 Splash 相同的纯色 #141A44，再在 420ms 内淡出露出渐变，背景交接不闪变
    drawRect(brush = nightBrush, size = size)
    val bgFade = 1f - (elapsedMs / ANIM_BG_FADE.toFloat()).coerceIn(0f, 1f)
    if (bgFade > 0f) {
        drawRect(color = COLOR_SYS_SPLASH_BG_COMPOSE.copy(alpha = bgFade), size = size)
    }

    // 2. 月牙：与系统 Splash 完全一致的几何（288dp 图标框居中在 w/2, h/2，月牙按 0.88 倍缩放并上移 42/512 画布单位），全程静止不缩放不位移
    //    - 外圆半径 r = 0.88 × 138 / 512 × 288dp ≈ 68.3dp
    //    - 外圆圆心相对屏幕中心右偏 (278 - 256) × 0.88 / 512 × 288dp ≈ 10.9dp
    //    - 外圆圆心相对屏幕中心上移 42 / 512 × 288dp ≈ 23.6dp（系统 Splash 的画布内偏移）
    val iconPx = SYS_SPLASH_ICON_DP.dp.toPx()
    val r = SPLASH_MOON_SCALE * ICON_MOON_R / ICON_VIEW * iconPx
    val mx = w / 2f + (ICON_MOON_CX - ICON_CENTER) * SPLASH_MOON_SCALE / ICON_VIEW * iconPx
    val my = h / 2f - SPLASH_MOON_SHIFT_UP / ICON_VIEW * iconPx
    val cutR = r * CUT_R
    val cutCx = mx + r * CUT_DX

    // Path 复用：reset 后重新写入椭圆，避免每帧分配 AndroidPath / RectF / Skia Path
    moonOuter.reset()
    moonOuter.addOval(Rect(mx - r, my - r, mx + r, my + r))
    moonCut.reset()
    moonCut.addOval(Rect(cutCx - cutR, my - cutR, cutCx + cutR, my + cutR))
    moonResult.reset()
    moonResult.op(moonOuter, moonCut, PathOperation.Difference)
    drawPath(moonResult, COLOR_MOON_COMPOSE)

    // 3. 唯一一颗四角星：位于缺口弧线中点（补全为完整外圆时右侧所缺弧的中点，外圆圆心正右方 1.0R 的圆周上，与外圆圆心垂直居中）；只做「亮度由低到高后停住」，不旋转不缩放不循环
    val starAlpha = starAlphaAt(elapsedMs)
    val sx = mx + STAR_DX_R * r
    val sy = my
    val sz = STAR_SIZE_R * r
    drawCircle(
        color = COLOR_WHITE.copy(alpha = starAlpha * STAR_HALO_ALPHA),
        radius = sz * STAR_HALO_SCALE,
        center = Offset(sx, sy),
    )
    translate(left = sx, top = sy) {
        scale(sz, sz, pivot = Offset.Zero) {
            drawPath(unitSparklePath, COLOR_WHITE.copy(alpha = starAlpha))
        }
    }
}

/**
 * 全屏沉浸启动页：与系统 Splash 静态月牙同位置同大小，整屏渐变夜空中只有缺口弧线中点一颗星由暗变亮后停住，
 * 同时淡入 App 名与标语。月牙全程不动，保证从系统 Splash 到 App 画面无跳变。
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
            // 退出触发后停止逐帧刷新；星星升到满亮（ANIM_DRAW_END）后画面不再变化，同样停止逐帧刷新。
            if (exitTriggeredState) break
            val e = withFrameMillis { it } - start
            elapsedMs = e
            if (e >= ANIM_DRAW_END) break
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
        enter = EnterTransition.None, // 第一帧直接不透明呈现：与系统 Splash 的月牙完全重合，避免两层交叉淡入出现重影/变暗
        exit = fadeOut(tween(EXIT_DURATION_MS, easing = FastOutSlowInEasing)),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(COLOR_BG_EDGE))
                .pointerInput(Unit) {},
        ) {
            val density = LocalDensity.current
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // drawWithCache：夜空渐变、月牙三个 Path 只在尺寸变化时创建一次，
                    // 逐帧只读 elapsedMs 走绘制阶段（不重组），也不在绘制里分配对象。
                    .drawWithCache {
                        val nightBrush = Brush.radialGradient(
                            colors = listOf(Color(COLOR_BG_CENTER), Color(COLOR_BG_EDGE)),
                            center = Offset(size.width * 0.5f, size.height * 0.34f),
                            radius = max(size.width, size.height) * 0.95f,
                        )
                        val moonOuter = Path()
                        val moonCut = Path()
                        val moonResult = Path()
                        onDrawBehind {
                            drawNightSky(elapsedMs, nightBrush, moonOuter, moonCut, moonResult)
                        }
                    }
            )

            // App 名放在月牙下方：竖屏约 57.4% 高度处；横屏/矮屏时自动避让月牙底部（与脚本预览同一公式）
            val iconPx = with(density) { SYS_SPLASH_ICON_DP.dp.toPx() }
            val rPx = SPLASH_MOON_SCALE * ICON_MOON_R / ICON_VIEW * iconPx
            val moonCenterPx = constraints.maxHeight / 2f - SPLASH_MOON_SHIFT_UP / ICON_VIEW * iconPx
            val titleTopPx = maxOf(
                constraints.maxHeight * 0.556f,
                moonCenterPx + rPx + with(density) { 18.dp.toPx() },
            )
            val titleTopDp = with(density) { titleTopPx.toDp() }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .stableNavigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(titleTopDp))

                AnimatedVisibility(
                    visible = contentVisible,
                    enter = fadeIn(tween(ANIM_TITLE_DURATION, delayMillis = ANIM_TITLE_DELAY, easing = FastOutSlowInEasing)),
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
                enter = fadeIn(tween(ANIM_FOOTER_DURATION, delayMillis = ANIM_FOOTER_DELAY, easing = FastOutSlowInEasing)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .stableNavigationBarsPadding()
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