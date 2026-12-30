package com.sukisu.ultra.ui.component.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 设备侧 SVG 渲染测试。
 *
 * 本地 `src/test` 下的 NativeDocumentTest 只覆盖 JVM 可运行的 HTML/图片引用解析；
 * 这里的像素断言依赖真实 Android Canvas/Bitmap，因此放在 androidTest。
 */
class NativeDocumentTest {
    @Test
    fun svgTspanPaintsBothEndsOfItsGradient() {
        val svg = """
            <svg xmlns="http://www.w3.org/2000/svg" width="160" height="50">
              <defs><linearGradient id="ink">
                <stop offset="0" stop-color="red"/>
                <stop offset="1" stop-color="blue"/>
              </linearGradient></defs>
              <text x="80" y="38" text-anchor="middle" font-size="36">
                <tspan fill="url(#ink)">IIIIIIII</tspan>
              </text>
            </svg>
        """.trimIndent()
        val pixels = checkNotNull(decodeDocumentSvg(svg.encodeToByteArray())).bitmap.toPixelMap()
        val colors = pixels.buffer.map { Color(it) }
        assertTrue(colors.any { it.alpha > 0.8f && it.red > 0.8f && it.blue < 0.2f })
        assertTrue(colors.any { it.alpha > 0.8f && it.red < 0.2f && it.blue > 0.8f })
    }
}
