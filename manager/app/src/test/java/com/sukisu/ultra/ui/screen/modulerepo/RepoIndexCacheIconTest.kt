package com.sukisu.ultra.ui.screen.modulerepo

import com.sukisu.ultra.data.model.RepoModule
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RepoIndexCacheIconTest {

    private fun module(iconUrl: String?) = RepoModule(
        moduleId = "m",
        moduleName = "M",
        authors = "",
        authorList = emptyList(),
        summary = "",
        metamodule = false,
        stargazerCount = 0,
        updatedAt = "",
        createdAt = "",
        latestRelease = "",
        latestReleaseTime = "",
        latestVersionCode = 0L,
        latestAsset = null,
        iconUrl = iconUrl,
    )

    @Test
    fun `iconUrl survives cache encode decode round trip`() {
        val url = "https://modules.kernelsu.org/assets/a.svg"
        val encoded = RepoIndexCache.encodeModule(module(url))
        val decoded = RepoIndexCache.decodeModule(JSONObject(encoded.toString()))!!
        assertEquals(url, decoded.iconUrl)
    }

    @Test
    fun `missing iconUrl is not written and decodes as null`() {
        val encoded = RepoIndexCache.encodeModule(module(null))
        assertNull(encoded.opt("iconUrl"))
        assertNull(RepoIndexCache.decodeModule(JSONObject(encoded.toString()))!!.iconUrl)
    }
}