package com.sukisu.ultra.ai

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationEndReason
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Cubic
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.TransformResult
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.star
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * rikkahub 聊天底部加载指示器：Material 3 的 contained loading indicator。
 * 这里按 AOSP LoadingIndicator 的动画节奏与七个形状自绘，保证两套主题像素级一致。
 */
@Composable
internal fun AiLoadingIndicatorMaterial(visible: Boolean = true, modifier: Modifier = Modifier) {
    AiMorphLoadingIndicator(
        modifier = modifier,
        visible = visible,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        indicatorColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )
}

@Composable
internal fun AiLoadingIndicatorMiuix(visible: Boolean = true, modifier: Modifier = Modifier) {
    AiMorphLoadingIndicator(
        modifier = modifier,
        visible = visible,
        containerColor = MiuixTheme.colorScheme.primaryContainer,
        indicatorColor = MiuixTheme.colorScheme.onPrimaryContainer,
    )
}

/**
 * 双主题共用的七点变形动画。
 *
 * [visible] 控制动画是否运行：滚出视口（宿主判断不可见）时传 false，两个循环协程被取消，
 * 不再占用动画帧与算力；回到可见区域再恢复。默认 true，保持原有首帧行为不变。
 */
@Composable
private fun AiMorphLoadingIndicator(
    modifier: Modifier,
    visible: Boolean = true,
    containerColor: androidx.compose.ui.graphics.Color,
    indicatorColor: androidx.compose.ui.graphics.Color,
) {
    val polygons = AiLoadingShapes.Indeterminate
    val morphSequence = remember(polygons) { buildMorphSequence(polygons) }
    val scaleFactor = remember(polygons) { calculateScaleFactor(polygons) * (38f / 48f) }
    val morphProgress = remember { Animatable(0f) }
    var rotationTarget by remember { mutableFloatStateOf(90f) }
    val globalRotation = remember { Animatable(0f) }
    var currentMorphIndex by remember(polygons) { mutableIntStateOf(0) }

    LaunchedEffect(visible, polygons) {
        // 不可见时不启动循环：协程取消后不再占用动画帧；回到可见区域由 effect 重启。
        if (!visible) return@LaunchedEffect
        launch {
            val morphAnimationSpec =
                spring(dampingRatio = 0.6f, stiffness = 200f, visibilityThreshold = 0.1f)
            while (true) {
                val deferred = async {
                    val result = morphProgress.animateTo(1f, morphAnimationSpec)
                    if (result.endReason == AnimationEndReason.Finished) {
                        currentMorphIndex = (currentMorphIndex + 1) % morphSequence.size
                        morphProgress.snapTo(0f)
                        rotationTarget = (rotationTarget + 90f) % 360f
                    }
                }
                delay(650L)
                deferred.await()
            }
        }
        launch {
            globalRotation.animateTo(
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 4666, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            )
        }
    }

    val path = remember { Path() }
    val scaleMatrix = remember { Matrix() }
    Box(
        modifier = modifier.size(28.dp).clip(CircleShape).background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val progress = morphProgress.value
            rotate(progress * 90f + rotationTarget + globalRotation.value) {
                val morphPath = morphSequence[currentMorphIndex].toComposePath(progress, path)
                drawPath(
                    path = processPath(morphPath, size, scaleFactor, scaleMatrix),
                    color = indicatorColor,
                )
            }
        }
    }
}

private fun buildMorphSequence(polygons: List<RoundedPolygon>): List<Morph> = buildList {
    for (i in polygons.indices) {
        val next = polygons[(i + 1) % polygons.size]
        add(Morph(polygons[i].normalized(), next.normalized()))
    }
}

private fun calculateScaleFactor(polygons: List<RoundedPolygon>): Float {
    var scaleFactor = 1f
    val bounds = FloatArray(4)
    val maxBounds = FloatArray(4)
    for (polygon in polygons) {
        polygon.calculateBounds(bounds)
        polygon.calculateMaxBounds(maxBounds)
        val scaleX = (bounds[2] - bounds[0]) / (maxBounds[2] - maxBounds[0])
        val scaleY = (bounds[3] - bounds[1]) / (maxBounds[3] - maxBounds[1])
        scaleFactor = min(scaleFactor, max(scaleX, scaleY))
    }
    return scaleFactor
}

private fun processPath(path: Path, size: Size, scaleFactor: Float, matrix: Matrix): Path {
    matrix.reset()
    matrix.scale(x = size.width * scaleFactor, y = size.height * scaleFactor)
    path.transform(matrix)
    path.translate(size.center - path.getBounds().center)
    return path
}

/** 把 Morph 当前进度转成 Compose Path，等价于 Material3 内部的 Morph.toPath。 */
private fun Morph.toComposePath(progress: Float, path: Path): Path {
    path.rewind()
    var first = true
    for (cubic in asCubics(progress)) {
        if (first) {
            path.moveTo(cubic.anchor0X, cubic.anchor0Y)
            first = false
        }
        path.cubicTo(cubic.control0X, cubic.control0Y, cubic.control1X, cubic.control1Y, cubic.anchor1X, cubic.anchor1Y)
    }
    path.close()
    return path
}

/** MaterialShapes 中加载指示器用到的七个形状（AOSP 原值）。 */
private object AiLoadingShapes {
    private val corner15 = CornerRounding(0.15f)
    private val corner20 = CornerRounding(0.20f)
    private val corner50 = CornerRounding(0.50f)
    private val corner100 = CornerRounding(1.00f)

    val Indeterminate: List<RoundedPolygon> = listOf(
        softBurst(),
        cookie9(),
        pentagon(),
        pill(),
        sunny(),
        cookie4(),
        oval(),
    )

    private fun softBurst() = customPolygon(
        listOf(
            PointNRound(Offset(0.193f, 0.277f), CornerRounding(0.053f)),
            PointNRound(Offset(0.176f, 0.055f), CornerRounding(0.053f)),
        ),
        reps = 10,
    )

    private fun cookie9(): RoundedPolygon =
        RoundedPolygon.star(
            numVerticesPerRadius = 9,
            innerRadius = 0.8f,
            rounding = corner50,
        ).rotated(-90f)

    private fun pentagon() = customPolygon(
        listOf(
            PointNRound(Offset(0.500f, -0.009f), CornerRounding(0.172f)),
            PointNRound(Offset(1.030f, 0.365f), CornerRounding(0.164f)),
            PointNRound(Offset(0.828f, 0.970f), CornerRounding(0.169f)),
        ),
        reps = 1,
        mirroring = true,
    )

    private fun pill() = customPolygon(
        listOf(
            PointNRound(Offset(0.961f, 0.039f), CornerRounding(0.426f)),
            PointNRound(Offset(1.001f, 0.428f)),
            PointNRound(Offset(1.000f, 0.609f), corner100),
        ),
        reps = 2,
        mirroring = true,
    )

    private fun sunny(): RoundedPolygon =
        RoundedPolygon.star(
            numVerticesPerRadius = 8,
            innerRadius = 0.8f,
            rounding = corner15,
        )

    private fun cookie4() = customPolygon(
        listOf(
            PointNRound(Offset(1.237f, 1.236f), CornerRounding(0.258f)),
            PointNRound(Offset(0.500f, 0.918f), CornerRounding(0.233f)),
        ),
        reps = 4,
    )

    private fun oval(): RoundedPolygon {
        val matrix = Matrix().apply {
            scale(1f, 0.64f)
            rotateZ(-45f)
        }
        return RoundedPolygon.circle().matrixTransformed(matrix)
    }

    private fun RoundedPolygon.rotated(degrees: Float): RoundedPolygon {
        val matrix = Matrix().apply { rotateZ(degrees) }
        return matrixTransformed(matrix)
    }

    private fun RoundedPolygon.matrixTransformed(matrix: Matrix): RoundedPolygon = transformed { x, y ->
        val point = matrix.map(Offset(x, y))
        TransformResult(point.x, point.y)
    }

    private data class PointNRound(
        val offset: Offset,
        val rounding: CornerRounding = CornerRounding.Unrounded,
    )

    private fun customPolygon(
        points: List<PointNRound>,
        reps: Int,
        center: Offset = Offset(0.5f, 0.5f),
        mirroring: Boolean = false,
    ): RoundedPolygon {
        val actual = doRepeat(points, reps, center, mirroring)
        return RoundedPolygon(
            vertices = FloatArray(actual.size * 2) { index ->
                actual[index / 2].offset.let { if (index % 2 == 0) it.x else it.y }
            },
            perVertexRounding = actual.map { it.rounding },
            centerX = center.x,
            centerY = center.y,
        )
    }

    private fun doRepeat(
        points: List<PointNRound>,
        reps: Int,
        center: Offset,
        mirroring: Boolean,
    ): List<PointNRound> {
        if (!mirroring) {
            return (0 until points.size * reps).map { index ->
                val point = points[index % points.size]
                PointNRound(
                    point.offset.rotateDegrees((index / points.size) * 360f / reps, center),
                    point.rounding,
                )
            }
        }
        val angles = points.map { it.offset.minus(center).angleDegrees() }
        val distances = points.map { it.offset.minus(center).getDistance() }
        val actualReps = reps * 2
        val sectionAngle = 360f / actualReps
        return buildList {
            repeat(actualReps) { rep ->
                points.indices.forEach { index ->
                    val i = if (rep % 2 == 0) index else points.lastIndex - index
                    if (i > 0 || rep % 2 == 0) {
                        val angle = (
                            sectionAngle * rep +
                                if (rep % 2 == 0) angles[i] else sectionAngle - angles[i] + 2 * angles[0]
                            ).toRadians()
                        val point = Offset(cos(angle), sin(angle)) * distances[i] + center
                        add(PointNRound(point, points[i].rounding))
                    }
                }
            }
        }
    }

    private fun Offset.rotateDegrees(angle: Float, center: Offset = Offset.Zero): Offset {
        val radians = angle.toRadians()
        val offset = this - center
        return Offset(
            offset.x * cos(radians) - offset.y * sin(radians),
            offset.x * sin(radians) + offset.y * cos(radians),
        ) + center
    }

    private fun Float.toRadians(): Float = this / 360f * 2f * PI.toFloat()

    private fun Offset.angleDegrees(): Float = atan2(y, x) * 180f / PI.toFloat()
}
