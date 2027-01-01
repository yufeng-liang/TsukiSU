package com.sukisu.ultra.ui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * manager-ci 滚动预发布资产名识别与按设备 ABI 选包。
 *
 * 新流程每次发布单个通用 APK（`TsukiSU_mod_<versionCode>-release.apk`），不按 ABI 拆分；
 * 旧 Release 仍可能是拆分 APK（`TsukiSU_mod_<versionCode>-<abi>-release.apk`），作为兼容回退。
 */
class ManagerCiUpdateTest {

    private val arm64AndArm32 = listOf(
        "TsukiSU_mod_42033-arm64-v8a-release.apk",
        "TsukiSU_mod_42033-armeabi-v7a-release.apk",
    )

    @Test
    fun `parses split manager-ci apk asset name`() {
        val arm64 = parseManagerCiApk("TsukiSU_mod_42033-arm64-v8a-release.apk")
        assertEquals(42033L, arm64?.versionCode)
        assertEquals("arm64-v8a", arm64?.abi)

        // ABI 名本身带连字符（v7a），正则必须允许它。
        val arm32 = parseManagerCiApk("TsukiSU_mod_42033-armeabi-v7a-release.apk")
        assertEquals(42033L, arm32?.versionCode)
        assertEquals("armeabi-v7a", arm32?.abi)
    }

    @Test
    fun `non split or unknown names do not match`() {
        assertNull(parseManagerCiApk("TsukiSU_mod_42033-release.apk"))
        assertNull(parseManagerCiApk("ksud-aarch64-linux-android"))
        assertNull(parseManagerCiApk("TsukiSU_v4.2.1_42033-arm64-v8a-release.apk"))
    }

    @Test
    fun `selects asset matching device abi by priority`() {
        val arm64 = selectManagerCiApk(arm64AndArm32, listOf("arm64-v8a", "armeabi-v7a"))
        assertEquals("TsukiSU_mod_42033-arm64-v8a-release.apk", arm64?.name)

        val arm32 = selectManagerCiApk(arm64AndArm32, listOf("armeabi-v7a"))
        assertEquals("TsukiSU_mod_42033-armeabi-v7a-release.apk", arm32?.name)
    }

    @Test
    fun `unsupported abi yields no update instead of wrong package`() {
        assertNull(selectManagerCiApk(arm64AndArm32, listOf("x86_64")))
        assertNull(selectManagerCiApk(arm64AndArm32, emptyList()))
    }

    @Test
    fun `prefers universal package and ignores patch assets`() {
        val names = listOf(
            "manager-update-manifest.json",
            "manager-patch-bbbbbbbb-to-aaaaaaaa.apkpatch",
            "TsukiSU_mod_42080-arm64-v8a-release.apk",
            "TsukiSU_mod_42080-release.apk",
        )
        val selected = selectManagerCiAsset(names, listOf("armeabi-v7a"))
        assertEquals("TsukiSU_mod_42080-release.apk", selected?.name)
        assertEquals(42080L, selected?.versionCode)
    }

    @Test
    fun `universal package is ignored on devices without arm abi`() {
        val universal = listOf(
            "manager-update-manifest.json",
            "TsukiSU_mod_42080-release.apk",
        )
        assertNull(selectManagerCiAsset(universal, listOf("x86_64")))
        assertNull(selectManagerCiAsset(universal, listOf("riscv64")))
        assertNull(selectManagerCiAsset(universal, emptyList()))
        assertEquals(
            "TsukiSU_mod_42080-release.apk",
            selectManagerCiAsset(universal, listOf("arm64-v8a"))?.name,
        )
    }

    @Test
    fun `falls back to legacy split package when universal is absent`() {
        val selected = selectManagerCiAsset(arm64AndArm32, listOf("armeabi-v7a"))
        assertEquals("TsukiSU_mod_42033-armeabi-v7a-release.apk", selected?.name)
        assertEquals(42033L, selected?.versionCode)
        assertNull(selectManagerCiAsset(arm64AndArm32, listOf("x86_64")))
    }
}
