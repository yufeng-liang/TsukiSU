package com.sukisu.ultra.ai.local

import com.sukisu.ultra.ai.local.tools.isCheckLoginInfoLoggedIn
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// 登录态自检的两条误报防线：
// 1) 酷安 16.x 偏好文件不写 SESSID，三键 Cookie 是正常形态，不能再被当成「缺一项要修」；
// 2) checkLoginInfo 16.x 返回的是 data.uid / data.username / data.token，没有 isLogin 字段，
//    不能因为字段不存在就判成未登录。
class CoolapkLoginDiagTest {

    @Test
    fun sessidStateDistinguishesAbsentValidInvalid() {
        val store = CoolapkCredentialsStore
        // 16.x 本机读取出来的三键 Cookie：不带 SESSID 是正常形态
        assertEquals(
            CoolapkCredentialsStore.SessidState.ABSENT,
            store.sessidState("uid=2781460; username=test; token=abc"),
        )
        assertEquals(CoolapkCredentialsStore.SessidState.ABSENT, store.sessidState(""))
        // 浏览器整串 Cookie 带的 SESSID
        assertEquals(
            CoolapkCredentialsStore.SessidState.VALID,
            store.sessidState("SESSID=a3af-6aaba70a204c8; uid=1; token=t"),
        )
        // 失效值（含分号后带空格、大小写、空值）
        assertEquals(CoolapkCredentialsStore.SessidState.INVALID, store.sessidState("SESSID=deleted"))
        assertEquals(CoolapkCredentialsStore.SessidState.INVALID, store.sessidState("uid=1; SESSID=Expired; token=t"))
        assertEquals(CoolapkCredentialsStore.SessidState.INVALID, store.sessidState("SESSID=; uid=1"))
        // 键名必须精确匹配，不能被子串误伤
        assertEquals(CoolapkCredentialsStore.SessidState.ABSENT, store.sessidState("X-SESSID=abc; uid=1"))
    }

    @Test
    fun hasValidSessidMatchesState() {
        val store = CoolapkCredentialsStore
        assertTrue(store.hasValidSessid("SESSID=abc"))
        assertFalse(store.hasValidSessid("SESSID=deleted"))
        assertFalse(store.hasValidSessid("uid=1; username=a; token=t"))
        assertFalse(store.hasValidSessid("SESSID="))
    }

    @Test
    fun checkLoginInfoReal16xResponseCountsAsLoggedIn() {
        // 2026-12 真机实测：三键 Cookie + V3 签名调用 checkLoginInfo 的返回结构（值已脱敏）
        val raw = """{"data":{"uid":"2781460","username":"test","token":"tk","level":4,"user_type":0,"notifyCount":{"badge":12}}}"""
        val obj = (CoolapkJson.parse(raw) as JsonObject)["data"] as JsonObject
        assertTrue(isCheckLoginInfoLoggedIn(obj))
    }

    @Test
    fun checkLoginInfoRejectedResponseIsNotLoggedIn() {
        val rejected = CoolapkJson.parse("""{"status":-1,"error":-1,"message":"登录信息有误","messageStatus":-1}""") as JsonObject
        assertFalse(isCheckLoginInfoLoggedIn(rejected))
        // 有 data 但 uid 为空、也没有 isLogin：同样不算登录
        val emptyUid = (CoolapkJson.parse("""{"data":{"uid":"","username":""}}""") as JsonObject)["data"] as JsonObject
        assertFalse(isCheckLoginInfoLoggedIn(emptyUid))
    }

    @Test
    fun checkLoginInfoExplicitFlagStillWins() {
        val flagTrue = CoolapkJson.parse("""{"isLogin":"1"}""") as JsonObject
        assertTrue(isCheckLoginInfoLoggedIn(flagTrue))
        val flagFalse = CoolapkJson.parse("""{"isLogin":false,"uid":"2781460"}""") as JsonObject
        assertFalse(isCheckLoginInfoLoggedIn(flagFalse))
        val snake = CoolapkJson.parse("""{"is_login":false}""") as JsonObject
        assertFalse(isCheckLoginInfoLoggedIn(snake))
    }
}