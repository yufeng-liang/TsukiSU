package com.sukisu.ultra.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseAssetNamingTest {

    private val digest = "c7b99d668db58bb0acb51cbb01859b8c7736b978957d4dcad83bd177edb65e4d"

    @Test
    fun contentAddressedNameGetsFriendlyModuleVersionFallback() {
        assertTrue(isContentAddressedAssetName("$digest.zip"))

        assertEquals(
            "HMA-OSS-Zygisk-oss-179.zip",
            readableReleaseAssetName("$digest.zip", "HMA-OSS Zygisk", "oss-179"),
        )
    }

    @Test
    fun contentAddressedNameHandlesQueryFragmentDoubleSuffixAndBareHash() {
        assertTrue(isContentAddressedAssetName("$digest.zip?token=abc"))
        assertTrue(isContentAddressedAssetName("$digest.zip#frag"))
        assertTrue(isContentAddressedAssetName("$digest.tar.gz"))
        assertTrue(isContentAddressedAssetName(digest))

        assertEquals(
            "HMA-OSS-Zygisk-oss-179.zip",
            readableReleaseAssetName("$digest.zip?token=abc", "HMA-OSS Zygisk", "oss-179"),
        )
        assertEquals(
            "HMA-OSS-Zygisk-oss-179.zip",
            readableReleaseAssetName("$digest.zip#frag", "HMA-OSS Zygisk", "oss-179"),
        )
        assertEquals(
            "HMA-OSS-Zygisk-oss-179.tar.gz",
            readableReleaseAssetName("$digest.tar.gz", "HMA-OSS Zygisk", "oss-179"),
        )
        assertEquals(
            "HMA-OSS-Zygisk-oss-179",
            readableReleaseAssetName(digest, "HMA-OSS Zygisk", "oss-179"),
        )
    }

    @Test
    fun regularAssetNameIsLeftUntouched() {
        assertFalse(isContentAddressedAssetName("HMA-OSS-ZYGISK-oss-177-debug.zip"))

        assertEquals(
            "HMA-OSS-ZYGISK-oss-177-debug.zip",
            readableReleaseAssetName("HMA-OSS-ZYGISK-oss-177-debug.zip", "HMA-OSS Zygisk", "oss-177"),
        )
    }

    @Test
    fun contentAddressedNameWithoutModuleOrVersionStaysAsIs() {
        assertEquals("$digest.zip", readableReleaseAssetName("$digest.zip", "", ""))
        assertEquals("$digest.zip?token=abc", readableReleaseAssetName("$digest.zip?token=abc", "", ""))
    }

    @Test
    fun sha256DigestNormalizesPrefixAndCase() {
        assertEquals(digest, normalizeSha256Digest("sha256:${digest.uppercase()}"))
        assertEquals(digest, normalizeSha256Digest(digest))
        assertEquals("", normalizeSha256Digest("not-a-digest"))
    }
}