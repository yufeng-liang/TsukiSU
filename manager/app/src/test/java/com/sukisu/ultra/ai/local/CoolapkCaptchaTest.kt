package com.sukisu.ultra.ai.local

import com.sukisu.ultra.ai.local.tools.CoolapkFormat
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// 验证码链路里不依赖 Android 的部分：挑战解析、凭证拼装、身份隔离、错误下一步文案。
// 网络与界面那两段只能靠真机跑一次真实挑战，这里守住「解析与拼装」这类确定逻辑。
class CoolapkCaptchaTest {

    @Test
    fun challengeParsesObject() {
        val root = buildJsonObject {
            put("error", 403)
            put("message", "需要验证")
            put(
                "messageExtra",
                buildJsonObject {
                    put("captchaId", "abcdef1234567890")
                    put("captchaField", "_captchaVerifyParam")
                },
            )
        }
        val challenge = CoolapkCaptchaChallenge.fromErrorRoot(root)
        requireNotNull(challenge)
        assertEquals("abcdef1234567890", challenge.captchaId)
        assertEquals("_captchaVerifyParam", challenge.captchaField)
        assertEquals("abcdef12", challenge.idPrefix)
    }

    @Test
    fun challengeParsesSerializedString() {
        // 酷安有时把 messageExtra 当成字符串下发，直接当对象用会静默失效
        val root = buildJsonObject {
            put("extra", """{"captchaId":"0123456789abcdef","captchaField":""}""")
        }
        val challenge = CoolapkCaptchaChallenge.fromErrorRoot(root)
        requireNotNull(challenge)
        assertEquals("0123456789abcdef", challenge.captchaId)
        assertEquals("", challenge.captchaField)
    }

    @Test
    fun challengeRejectedWhenIdHasIllegalChars() {
        // 只在「形态明显不对」时拒绝：允许字母数字与 -_，但空格、斜杠这类会污染请求头
        val root = buildJsonObject { put("captchaId", "abc 123/def") }
        assertNull(CoolapkCaptchaChallenge.fromErrorRoot(root))
    }

    @Test
    fun challengeRejectedWhenIdTooLong() {
        val root = buildJsonObject { put("captchaId", "a".repeat(129)) }
        assertNull(CoolapkCaptchaChallenge.fromErrorRoot(root))
    }

    @Test
    fun challengeAcceptsDashAndUnderscore() {
        // 与参考实现对齐：id 形态不是纯十六进制时也要认，否则只能干等冷却
        val root = buildJsonObject { put("captchaId", "abcd-1234_efgh") }
        val challenge = requireNotNull(CoolapkCaptchaChallenge.fromErrorRoot(root))
        assertEquals("abcd-123", challenge.idPrefix)
    }

    @Test
    fun invalidFieldFallsBackToCookieStyle() {
        // 字段名不合规就退回 Cookie 方式：宁可少一个参数，也不要往查询串里塞脏值
        val root = buildJsonObject {
            put("captchaId", "abcdef1234567890")
            put("captchaField", "captcha field!")
        }
        val challenge = requireNotNull(CoolapkCaptchaChallenge.fromErrorRoot(root))
        assertEquals("", challenge.captchaField)
    }

    @Test
    fun messageExtraWinsOverExtra() {
        val root = buildJsonObject {
            put("messageExtra", """{"captchaId":"1111222233334444"}""")
            put("extra", """{"captchaId":"9999888877776666"}""")
        }
        val challenge = requireNotNull(CoolapkCaptchaChallenge.fromErrorRoot(root))
        assertEquals("1111222233334444", challenge.captchaId)
    }

    @Test
    fun credentialUsesFirstEightCharsAsPrefix() {
        val challenge = CoolapkCaptchaChallenge("abcdef1234567890")
        val credential = requireNotNull(
            CoolapkCaptchaCredential.build(challenge, "abcdefghijklmnopqrstuvwxyz0123456789"),
        )
        assertTrue(credential.token.startsWith("NEC:abcdef12:"))
        assertEquals("", credential.field)
    }

    @Test
    fun credentialKeepsFieldWhenPresent() {
        val challenge = CoolapkCaptchaChallenge("abcdef1234567890", "_captchaVerifyParam")
        val credential = requireNotNull(CoolapkCaptchaCredential.build(challenge, "abcdefghijklmnop"))
        assertEquals("_captchaVerifyParam", credential.field)
    }

    @Test
    fun credentialStripsPrefixAlreadyPresent() {
        // 页面直接回传整串 token 时不能再拼一次前缀：否则服务端拿到 NEC:xx:NEC:xx:validate，
        // 每次验证都会被判无效，用户会陷在「验完还是不行」的循环里
        val challenge = CoolapkCaptchaChallenge("abcdef1234567890")
        val raw = "abcdefghijklmnopqrstuvwxyz012345"
        val credential = requireNotNull(
            CoolapkCaptchaCredential.build(challenge, "NEC:abcdef12:" + raw),
        )
        assertEquals("NEC:abcdef12:" + raw, credential.token)
        assertEquals(1, credential.token.split("NEC:").size - 1)
    }

    @Test
    fun credentialRejectsTooShortValidate() {
        val challenge = CoolapkCaptchaChallenge("abcdef1234567890")
        assertNull(CoolapkCaptchaCredential.build(challenge, "short"))
    }

    @Test
    fun credentialRejectsNonPrintableValidate() {
        // 带换行的 validate 进 HTTP 头会让 OkHttp 抛 IllegalArgumentException，必须提前挡掉
        val challenge = CoolapkCaptchaChallenge("abcdef1234567890")
        assertNull(CoolapkCaptchaCredential.build(challenge, "abcdefghijklmnop\nopqrstuv"))
    }

    @Test
    fun identityKeyIsolatesAccountAndDevice() {
        val credentials = CoolapkCredentials(uid = "12345", token = "tok", cookie = "cookie")
        val a = CoolapkCaptchaStore.identityKey(credentials, "device-a")
        val b = CoolapkCaptchaStore.identityKey(credentials, "device-b")
        val again = CoolapkCaptchaStore.identityKey(credentials, "device-a")
        assertEquals(a, again)
        assertNotEquals(a, b)
        assertEquals(64, a.length)
    }

    @Test
    fun identityKeyChangesWhenSessionChanges() {
        val base = CoolapkCredentials(uid = "12345", token = "tok", cookie = "cookie")
        val relogin = base.copy(cookie = "cookie2")
        assertNotEquals(
            CoolapkCaptchaStore.identityKey(base, "device"),
            CoolapkCaptchaStore.identityKey(relogin, "device"),
        )
    }

    @Test
    fun nextActionPointsAtVerificationWhenChallengePresent() {
        val challenge = CoolapkCaptchaChallenge("abcdef1234567890")
        val e = CoolapkException(
            "请求要求人机验证",
            CoolapkException.KIND_CAPTCHA,
            403,
            300f,
            challenge,
        )
        val text = CoolapkFormat.nextActionText(e)
        assertTrue(text, text.contains("人机验证"))
        assertTrue(text, text.contains("完成验证"))
    }

    @Test
    fun nextActionForRiskDoesNotSendUserToRelogin() {
        val e = CoolapkException("请求被风控拦截", CoolapkException.KIND_RISK, 403, 120f)
        val text = CoolapkFormat.nextActionText(e)
        assertTrue(text, text.contains("等 1~2 分钟"))
        assertTrue(text, text.contains("与登录态无关"))
    }

    @Test
    fun nextActionForConfigMentionsBuiltInBlob() {
        val e = CoolapkException("缺少设备码", CoolapkException.KIND_CONFIG)
        val text = CoolapkFormat.nextActionText(e)
        assertTrue(text, text.contains("一键就绪"))
        assertTrue(text, text.contains("内置"))
    }

    @Test
    fun explicitNextActionOverridesKindDefault() {
        val e = CoolapkException(
            "设备码被拉黑",
            CoolapkException.KIND_API,
            -415,
            nextAction = "先换设备码再试",
        )
        assertEquals("先换设备码再试", CoolapkFormat.nextActionText(e))
    }

    @Test
    fun failTextCarriesNextActionLine() {
        val e = CoolapkException("端点处于冷却", CoolapkException.KIND_CAPTCHA, retryAfter = 42f)
        val text = CoolapkFormat.failText(e)
        assertTrue(text, text.contains("下一步："))
        assertTrue(text, text.contains("42"))
    }

    @Test
    fun challengeFromPrimitiveIgnoresPlainText() {
        // messageExtra 是纯文本（不是 JSON）时不能当成挑战，否则会拿一串无意义内容去验证
        assertNull(CoolapkCaptchaChallenge.parse(JsonPrimitive("captchaRequired")))
    }
}
