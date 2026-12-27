package com.sukisu.ultra.ui.component.markdown

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.nodes.Element
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeDocumentTest {

    private fun NativeDocument.allElements(): List<Element> =
        blocks.flatten().filterIsInstance<Element>().flatMap { element ->
            listOf(element) + element.select("*")
        }

    @Test
    fun githubReadmeSupportsBadgesTablesCodeImagesAndQuotes() {
        val markdown = """
            # Demo

            [![API](https://img.shields.io/badge/API-102-green)](https://github.com/libxposed/api)

            > 引用说明

            | 项目 | 状态 |
            | --- | --- |
            | Root | 支持 |

            ```kotlin
            val answer = 42
            ```

            ![截图](docs/shot.png)
        """.trimIndent()

        val document = NativeDocument.parse(markdown, isMarkdown = true, lazy = false)
        val elements = document.allElements()

        assertTrue(
            "徽章图片应保留为 img",
            elements.any {
                it.normalName() == "img" &&
                    it.attr("src") == "https://img.shields.io/badge/API-102-green"
            },
        )
        assertTrue(
            "徽章外层链接应保留",
            elements.any {
                it.normalName() == "a" &&
                    it.attr("href") == "https://github.com/libxposed/api"
            },
        )
        assertTrue("引用应解析成 blockquote", elements.any { it.normalName() == "blockquote" })
        assertTrue("表格应解析成 table", elements.any { it.normalName() == "table" })
        assertEquals(2, elements.count { it.normalName() == "th" })
        assertTrue("代码块应解析成 pre", elements.any { it.normalName() == "pre" })
        assertTrue(
            "代码块语言标记应保留",
            elements.any { it.normalName() == "code" && it.className().contains("language-kotlin") },
        )
        assertTrue(
            "正文图片应保留原始相对地址",
            elements.any { it.normalName() == "img" && it.attr("src") == "docs/shot.png" },
        )
    }

    @Test
    fun externalBadgeImagesResolveOnlyWhenOriginIsNotRestricted() {
        val base = "https://raw.githubusercontent.com/LSPosed/LSPosed/HEAD/".toHttpUrl()
        val badge = resolveImageReference(
            "https://img.shields.io/badge/API-102-green",
            base,
            imageOrigin = null,
        )
        assertNotNull("README 应允许加载外部 HTTPS 徽章/图片", badge)
        assertNull(
            "注册表 HTML 仍应限制为同源图片",
            resolveImageReference(
                "https://img.shields.io/badge/API-102-green",
                "https://modules.kernelsu.org/".toHttpUrl(),
                imageOrigin = "https://modules.kernelsu.org/",
            ),
        )

        val relative = resolveImageReference("docs/shot.png", base, imageOrigin = null)
        assertEquals(
            "https://raw.githubusercontent.com/LSPosed/LSPosed/HEAD/docs/shot.png",
            (relative as ImageReference.Network).url.toString(),
        )
    }
}