package com.sukisu.ultra.ai.local.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

/**
 * bcrypt 官方公开向量的本地校验。
 *
 * 出处：jBCrypt 的 BCryptTest 与 OpenBSD bcrypt 通用对拍样本，这三组 setting 与期望摘要在各语言实现里通用。
 * 写入本文件前已用本机 pyca-bcrypt 5.0.0 逐条复算，期望值一致。
 */
class BcryptOfficialVectorTest {
    @Test
    fun hashU_U() {
        assertEquals("\$2a\$05\$CCCCCCCCCCCCCCCCCCCCC.E5YPO9kmyuRGyh0XouQYb4YMJKvyOeW",
            Bcrypt.hashpw("U*U".toByteArray(Charsets.US_ASCII), "\$2a\$05\$CCCCCCCCCCCCCCCCCCCCC."))
    }

    @Test
    fun hashempty() {
        assertEquals("\$2a\$06\$DCq7YPn5Rq63x1Lad4cll.TV4S6ytwfsfvkgY8jIucDrjc8deX1s.",
            Bcrypt.hashpw("".toByteArray(Charsets.US_ASCII), "\$2a\$06\$DCq7YPn5Rq63x1Lad4cll."))
    }

    @Test
    fun hashabcdefghijklmnopqrstuvwxyz() {
        assertEquals("\$2a\$06\$.rCVZVOThsIa97pEDOxvGuRRgzG64bvtJ0938xuqzv18d3ZpQhstC",
            Bcrypt.hashpw("abcdefghijklmnopqrstuvwxyz".toByteArray(Charsets.US_ASCII), "\$2a\$06\$.rCVZVOThsIa97pEDOxvGu"))
    }
}

/**
 * cost 10 的补充向量，覆盖酷安 V3 实际使用的档位，并顺带验证 2y 与 2b 两种版本前缀被原样保留。
 * setting 与期望摘要都由本机 pyca-bcrypt 5.0.0 现算。
 */
class BcryptCost10VectorTest {
    @Test
    fun hashU_U() {
        assertEquals("\$2y\$10\$....................../69/0hFCo.JX/rExC31MSczGWcPlHPe",
            Bcrypt.hashpw("U*U".toByteArray(Charsets.US_ASCII), "\$2y\$10\$......................"))
    }

    @Test
    fun hashcoolapk_pro_v0_7_1() {
        assertEquals("\$2b\$10\$......................g9HRohYVXBWdFfYCVun1mvbMgBeI8Om",
            Bcrypt.hashpw("coolapk-pro v0.7.1".toByteArray(Charsets.US_ASCII), "\$2b\$10\$......................"))
    }
}

/**
 * 盐末位容忍度的行为约定。
 *
 * 22 个字符的盐有 132 bit，bcrypt 只取前 128 bit，因此末字符只贡献高 2 bit、低 4 bit 必须丢弃。
 * bcrypt 字母表是点 斜杠 A-Z a-z 0-9，下标能被 16 整除的只有 . / O / e / u 四个字符，它们才是「规范末位」。
 * 参考实现走 pyca-bcrypt，遇到非规范盐直接抛 Invalid salt，只能靠换下一秒碰运气；本实现改成丢弃多余位照常计算，
 * 得出的 16 字节与严格解码完全一致，服务端拿同一串盐比对不会失败。
 */
class BcryptSaltToleranceTest {
    @Test
    fun canonicalTrailingCharIsReportedValid() {
        for (salt in listOf("CCCCCCCCCCCCCCCCCCCCC.", "CCCCCCCCCCCCCCCCCCCCCO", "CCCCCCCCCCCCCCCCCCCCCe", "CCCCCCCCCCCCCCCCCCCCCu")) {
            assertTrue("应判定为规范盐：" + salt, Bcrypt.isValidSalt(salt))
        }
    }

    @Test
    fun nonCanonicalTrailingCharIsReportedInvalid() {
        for (salt in listOf("CCCCCCCCCCCCCCCCCCCCCA", "CCCCCCCCCCCCCCCCCCCCCQ", "CCCCCCCCCCCCCCCCCCCCCn")) {
            assertFalse("应判定为非规范盐：" + salt, Bcrypt.isValidSalt(salt))
        }
    }

    /**
     * 等价性断言：n = 41 = 0b101001、m = 40 = 0b101000，低 4 bit 不同但高 2 bit 相同，
     * 132 到 128 bit 的截断会把这点差异丢掉，所以两条 setting 必须算出同一个摘要。
     */
    @Test
    fun trailingCharLowBitsAreDiscarded() {
        val short = "\$2y\$10\$" + "CCCCCCCCCCCCCCCCCCCCCn"
        val other = "\$2y\$10\$" + "CCCCCCCCCCCCCCCCCCCCCm"
        val a = Bcrypt.hashpw("x".toByteArray(Charsets.US_ASCII), short)
        val b = Bcrypt.hashpw("x".toByteArray(Charsets.US_ASCII), other)
        // 输出会回显传入的盐，所以只比摘要段：7 位前缀加 22 位盐共 29 位，从 29 起才是 31 位摘要
        assertEquals(a.substring(29), b.substring(29))
        assertEquals(60, a.length)
        assertFalse(Bcrypt.isValidSalt("CCCCCCCCCCCCCCCCCCCCCn"))
        assertFalse(Bcrypt.isValidSalt("CCCCCCCCCCCCCCCCCCCCCm"))
    }

    @Test
    fun versionPrefixIsPreserved() {
        for (prefix in listOf("\$2a\$", "\$2b\$", "\$2y\$")) {
            val hashed = Bcrypt.hashpw("U*U".toByteArray(Charsets.US_ASCII), prefix + "05\$" + "CCCCCCCCCCCCCCCCCCCCC.")
            assertTrue("前缀应原样保留：" + prefix, hashed.startsWith(prefix + "05\$CCCCCCCCCCCCCCCCCCCCC."))
            assertEquals(60, hashed.length)
        }
    }

    @Test
    fun outOfRangeCostIsRejected() {
        for (bad in listOf("\$2y\$03\$CCCCCCCCCCCCCCCCCCCCC.", "\$2y\$32\$CCCCCCCCCCCCCCCCCCCCC.", "\$2y\$zz\$CCCCCCCCCCCCCCCCCCCCC.")) {
            var threw = false
            try {
                Bcrypt.hashpw("x".toByteArray(Charsets.US_ASCII), bad)
            } catch (e: IllegalArgumentException) {
                threw = true
            }
            assertTrue("应当拒绝 cost 非法的 setting：" + bad, threw)
        }
    }
}

/**
 * 与参考实现 token_v3.py 的逐层对拍。
 *
 * 向量来自 tools/v3_vectors.json（生成脚本 tools/gen_v3_vectors.py，摘要算法是 CPython 的 bcrypt 5.0.0），
 * 12 组主向量加 3 组 pinned 向量。本文件只内联数据，运行时不再读文件，单测在任意工作目录下都能跑；
 * 哪一层出问题就是一层的 assertEquals 失败，不需要二分排查。
 */
class CoolapkV3VectorTest {
    private data class Vector(
        val device: String,
        val ts: Long,
        val versionCode: Int,
        val pkg: String,
        val blobIndex: Int,
        val segmentB64: String,
        val plainB64: String,
        val passwordHex: String,
        val salt22: String,
        val bcryptHash: String,
        val token: String,
    )

    private data class InvalidSalt(
        val device: String,
        val ts: Long,
        val salt22: String,
        val truncated: String,
        val hashable: Boolean,
    )

    private val vectors = listOf(
        Vector("ShuzlmID; ; ; ; Xiaomi; Redmi; 23127PN0CC; missi-user 15; null", 1700000001L, 2604201, "com.coolapk.market", 136, "SVBXXmVsc3qBiI+WnaSrsrnAx87V3OPq8fj/Bg0UGyIpMDc+RUxTWmFob3Z9hIuSmaCnrrW8w8rR2N/m7fT7AgkQFx4lLDM6QUhPVl1ka3J5gIeOlZyjqrG4PkVMU1ph", "Y29tLmNvb2xhcGsubWFya2V0JklQV15lbHN6gYiPlp2kq7K5wMfO1dzj6vH4/wYNFBsiKTA3PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBceJSwzOkFIT1ZdZGtyeYCHjpWco6qxuD5FTFNaYSY2NWVlYzZhYmU2NGU4NjJjYjdhNzVhYzk4OGMwYmExNyYxNzAwMDAwMDAxJjI2MDQyMDE=", "c94014eb8fef781a55fe1e9a7e592a41", "NjU1M2YxMDEvNWMwNzQ2Ne", "\$2y\$10\$NjU1M2YxMDEvNWMwNzQ2NerkF/z8OZkPSB4pHjqsHhfBQuij3j58C", "v3JDJ5JDEwJE5qVTFNMll4TURFdk5XTXdOelEyTmVya0YvejhPWmtQU0I0cEhqcXNIaGZCUXVpajNqNThD"),
        Vector("ShuzlmID; ; ; ; Xiaomi; Redmi; 23127PN0CC; missi-user 15; null", 1700000002L, 2604201, "com.coolapk.market", 140, "XmVsc3qBiI+WnaSrsrnAx87V3OPq8fj/Bg0UGyIpMDc+RUxTWmFob3Z9hIuSmaCnrrW8w8rR2N/m7fT7AgkQFx4lLDM6QUhPVl1ka3J5gIeOlZyjqrG4PkVMU1phaG92", "Y29tLmNvb2xhcGsubWFya2V0Jl5lbHN6gYiPlp2kq7K5wMfO1dzj6vH4/wYNFBsiKTA3PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBceJSwzOkFIT1ZdZGtyeYCHjpWco6qxuD5FTFNaYWhvdiY2NWVlYzZhYmU2NGU4NjJjYjdhNzVhYzk4OGMwYmExNyYxNzAwMDAwMDAyJjI2MDQyMDE=", "ee2409e6e130e6a94619da84220a6450", "NjU1M2YxMDIvNTQ4OWMwYu", "\$2y\$10\$NjU1M2YxMDIvNTQ4OWMwYuWE/EHkDRcJ87gsCPu4fpkBhw4fw4ILG", "v3JDJ5JDEwJE5qVTFNMll4TURJdk5UUTRPV013WXVXRS9FSGtEUmNKODdnc0NQdTRmcGtCaHc0Znc0SUxH"),
        Vector("ShuzlmID; ; ; ; Xiaomi; Redmi; 23127PN0CC; missi-user 15; null", 1700000010L, 2604201, "com.coolapk.market", 172, "Bg0UGyIpMDc+RUxTWmFob3Z9hIuSmaCnrrW8w8rR2N/m7fT7AgkQFx4lLDM6QUhPVl1ka3J5gIeOlZyjqrG4PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBce", "Y29tLmNvb2xhcGsubWFya2V0JgYNFBsiKTA3PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBceJSwzOkFIT1ZdZGtyeYCHjpWco6qxuD5FTFNaYWhvdn2Ei5KZoKeutbzDytHY3+bt9PsCCRAXHiY2NWVlYzZhYmU2NGU4NjJjYjdhNzVhYzk4OGMwYmExNyYxNzAwMDAwMDEwJjI2MDQyMDE=", "603c0b1eca54cbe05ef6c2147b6e602c", "NjU1M2YxMGEvMjc4Njg5YO", "\$2y\$10\$NjU1M2YxMGEvMjc4Njg5YO4byLczmriWtEXwPoPV0J2KP4olan7/e", "v3JDJ5JDEwJE5qVTFNMll4TUdFdk1qYzROamc1WU80YnlMY3ptcmlXdEVYd1BvUFYwSjJLUDRvbGFuNy9l"),
        Vector("test-device-code-abcdef", 1700000006L, 2604201, "com.coolapk.market", 156, "srnAx87V3OPq8fj/Bg0UGyIpMDc+RUxTWmFob3Z9hIuSmaCnrrW8w8rR2N/m7fT7AgkQFx4lLDM6QUhPVl1ka3J5gIeOlZyjqrG4PkVMU1phaG92fYSLkpmgp661vMPK", "Y29tLmNvb2xhcGsubWFya2V0JrK5wMfO1dzj6vH4/wYNFBsiKTA3PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBceJSwzOkFIT1ZdZGtyeYCHjpWco6qxuD5FTFNaYWhvdn2Ei5KZoKeutbzDyiZlN2Q1NmFkNjYwMjdiODk0NjQ2NmVkZmNkOTYyNThjYyYxNzAwMDAwMDA2JjI2MDQyMDE=", "8e71a51b906543495c019c25520a85b4", "NjU1M2YxMDYvZjZhZGNlYO", "\$2y\$10\$NjU1M2YxMDYvZjZhZGNlYOJCyLWSvT7dGqNR6vo8xv1GQ2HjcYTp6", "v3JDJ5JDEwJE5qVTFNMll4TURZdlpqWmhaR05sWU9KQ3lMV1N2VDdkR3FOUjZ2bzh4djFHUTJIamNZVHA2"),
        Vector("test-device-code-abcdef", 1700000007L, 2604201, "com.coolapk.market", 160, "x87V3OPq8fj/Bg0UGyIpMDc+RUxTWmFob3Z9hIuSmaCnrrW8w8rR2N/m7fT7AgkQFx4lLDM6QUhPVl1ka3J5gIeOlZyjqrG4PkVMU1phaG92fYSLkpmgp661vMPK0djf", "Y29tLmNvb2xhcGsubWFya2V0JsfO1dzj6vH4/wYNFBsiKTA3PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBceJSwzOkFIT1ZdZGtyeYCHjpWco6qxuD5FTFNaYWhvdn2Ei5KZoKeutbzDytHY3yZlN2Q1NmFkNjYwMjdiODk0NjQ2NmVkZmNkOTYyNThjYyYxNzAwMDAwMDA3JjI2MDQyMDE=", "98c3457b316952a44a0c4f8cc28ad4bb", "NjU1M2YxMDcvNWY3ZDMxOO", "\$2y\$10\$NjU1M2YxMDcvNWY3ZDMxOOFPPoe0wVSyyxMYBPrzYpWLjCI30FVKe", "v3JDJ5JDEwJE5qVTFNMll4TURjdk5XWTNaRE14T09GUFBvZTB3VlN5eXhNWUJQcnpZcFdMakNJMzBGVktl"),
        Vector("test-device-code-abcdef", 1700000009L, 2604201, "com.coolapk.market", 168, "8fj/Bg0UGyIpMDc+RUxTWmFob3Z9hIuSmaCnrrW8w8rR2N/m7fT7AgkQFx4lLDM6QUhPVl1ka3J5gIeOlZyjqrG4PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJ", "Y29tLmNvb2xhcGsubWFya2V0JvH4/wYNFBsiKTA3PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBceJSwzOkFIT1ZdZGtyeYCHjpWco6qxuD5FTFNaYWhvdn2Ei5KZoKeutbzDytHY3+bt9PsCCSZlN2Q1NmFkNjYwMjdiODk0NjQ2NmVkZmNkOTYyNThjYyYxNzAwMDAwMDA5JjI2MDQyMDE=", "e2440615b3d000bd5196d89f31ad2fe0", "NjU1M2YxMDkvNTQyYzYwZe", "\$2y\$10\$NjU1M2YxMDkvNTQyYzYwZejGlc1uuZ/PDlkaxAiDUY5WNf.szNNLi", "v3JDJ5JDEwJE5qVTFNMll4TURrdk5UUXlZell3WmVqR2xjMXV1Wi9QRGxrYXhBaURVWTVXTmYuc3pOTkxp"),
        Vector("", 1700000004L, 2604201, "com.coolapk.market", 148, "iI+WnaSrsrnAx87V3OPq8fj/Bg0UGyIpMDc+RUxTWmFob3Z9hIuSmaCnrrW8w8rR2N/m7fT7AgkQFx4lLDM6QUhPVl1ka3J5gIeOlZyjqrG4PkVMU1phaG92fYSLkpmg", "Y29tLmNvb2xhcGsubWFya2V0JoiPlp2kq7K5wMfO1dzj6vH4/wYNFBsiKTA3PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBceJSwzOkFIT1ZdZGtyeYCHjpWco6qxuD5FTFNaYWhvdn2Ei5KZoCZkNDFkOGNkOThmMDBiMjA0ZTk4MDA5OThlY2Y4NDI3ZSYxNzAwMDAwMDA0JjI2MDQyMDE=", "46fde64668a6a8b1101b1e5807276b40", "NjU1M2YxMDQvMzViZjVmZO", "\$2y\$10\$NjU1M2YxMDQvMzViZjVmZOjLpf7Y6xkT7Pzi11TepW7GDb/OkjSX2", "v3JDJ5JDEwJE5qVTFNMll4TURRdk16VmlaalZtWk9qTHBmN1k2eGtUN1B6aTExVGVwVzdHRGIvT2tqU1gy"),
        Vector("", 1700000005L, 2604201, "com.coolapk.market", 152, "naSrsrnAx87V3OPq8fj/Bg0UGyIpMDc+RUxTWmFob3Z9hIuSmaCnrrW8w8rR2N/m7fT7AgkQFx4lLDM6QUhPVl1ka3J5gIeOlZyjqrG4PkVMU1phaG92fYSLkpmgp661", "Y29tLmNvb2xhcGsubWFya2V0Jp2kq7K5wMfO1dzj6vH4/wYNFBsiKTA3PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBceJSwzOkFIT1ZdZGtyeYCHjpWco6qxuD5FTFNaYWhvdn2Ei5KZoKeutSZkNDFkOGNkOThmMDBiMjA0ZTk4MDA5OThlY2Y4NDI3ZSYxNzAwMDAwMDA1JjI2MDQyMDE=", "983fec2fa8aa3fa72d0140790b80c2a4", "NjU1M2YxMDUvNjQ4YWVjNe", "\$2y\$10\$NjU1M2YxMDUvNjQ4YWVjNeWk9SDAyDQl6yyrqkOUm6v5X5G1N93.a", "v3JDJ5JDEwJE5qVTFNMll4TURVdk5qUTRZV1ZqTmVXazlTREF5RFFsNnl5cnFrT1VtNnY1WDVHMU45My5h"),
        Vector("", 1700000006L, 2604201, "com.coolapk.market", 156, "srnAx87V3OPq8fj/Bg0UGyIpMDc+RUxTWmFob3Z9hIuSmaCnrrW8w8rR2N/m7fT7AgkQFx4lLDM6QUhPVl1ka3J5gIeOlZyjqrG4PkVMU1phaG92fYSLkpmgp661vMPK", "Y29tLmNvb2xhcGsubWFya2V0JrK5wMfO1dzj6vH4/wYNFBsiKTA3PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBceJSwzOkFIT1ZdZGtyeYCHjpWco6qxuD5FTFNaYWhvdn2Ei5KZoKeutbzDyiZkNDFkOGNkOThmMDBiMjA0ZTk4MDA5OThlY2Y4NDI3ZSYxNzAwMDAwMDA2JjI2MDQyMDE=", "b71b21112b83182fe45af8a55fe67589", "NjU1M2YxMDYvN2Y4Y2FmYO", "\$2y\$10\$NjU1M2YxMDYvN2Y4Y2FmYOxVAhHwL5XpF4QfNK8Z9x.KeuOFYy9PS", "v3JDJ5JDEwJE5qVTFNMll4TURZdk4yWTRZMkZtWU94VkFoSHdMNVhwRjRRZk5LOFo5eC5LZXVPRll5OVBT"),
        Vector("pN3cp12OwgTM5MVLNN1On5Wdz1WYztzO7QUStxme1h2U", 1700000000L, 2604201, "com.coolapk.market", 132, "NDtCSVBXXmVsc3qBiI+WnaSrsrnAx87V3OPq8fj/Bg0UGyIpMDc+RUxTWmFob3Z9hIuSmaCnrrW8w8rR2N/m7fT7AgkQFx4lLDM6QUhPVl1ka3J5gIeOlZyjqrG4PkVM", "Y29tLmNvb2xhcGsubWFya2V0JjQ7QklQV15lbHN6gYiPlp2kq7K5wMfO1dzj6vH4/wYNFBsiKTA3PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBceJSwzOkFIT1ZdZGtyeYCHjpWco6qxuD5FTCZkOWZmNTY3ZWVlNWJhZDk0N2JkMDM0MTkyNGRkNzMyMyYxNzAwMDAwMDAwJjI2MDQyMDE=", "1f1747cbd50c4c852afc04a84c60e651", "NjU1M2YxMDAvOWNjYTc0Ne", "\$2y\$10\$NjU1M2YxMDAvOWNjYTc0Neqvbc68FJoyaekyI02S1oDsZD4hF.tHy", "v3JDJ5JDEwJE5qVTFNMll4TURBdk9XTmpZVGMwTmVxdmJjNjhGSm95YWVreUkwMlMxb0RzWkQ0aEYudEh5"),
        Vector("pN3cp12OwgTM5MVLNN1On5Wdz1WYztzO7QUStxme1h2U", 1700000001L, 2604201, "com.coolapk.market", 136, "SVBXXmVsc3qBiI+WnaSrsrnAx87V3OPq8fj/Bg0UGyIpMDc+RUxTWmFob3Z9hIuSmaCnrrW8w8rR2N/m7fT7AgkQFx4lLDM6QUhPVl1ka3J5gIeOlZyjqrG4PkVMU1ph", "Y29tLmNvb2xhcGsubWFya2V0JklQV15lbHN6gYiPlp2kq7K5wMfO1dzj6vH4/wYNFBsiKTA3PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBceJSwzOkFIT1ZdZGtyeYCHjpWco6qxuD5FTFNaYSZkOWZmNTY3ZWVlNWJhZDk0N2JkMDM0MTkyNGRkNzMyMyYxNzAwMDAwMDAxJjI2MDQyMDE=", "cf254be77751328f3bb589559edb49c6", "NjU1M2YxMDEvY2M0MDc2Mu", "\$2y\$10\$NjU1M2YxMDEvY2M0MDc2MuB4LDUjGlhF3qn8e/MZhug/0aGyU/k0G", "v3JDJ5JDEwJE5qVTFNMll4TURFdlkyTTBNRGMyTXVCNExEVWpHbGhGM3FuOGUvTVpodWcvMGFHeVUvazBH"),
        Vector("pN3cp12OwgTM5MVLNN1On5Wdz1WYztzO7QUStxme1h2U", 1700000002L, 2604201, "com.coolapk.market", 140, "XmVsc3qBiI+WnaSrsrnAx87V3OPq8fj/Bg0UGyIpMDc+RUxTWmFob3Z9hIuSmaCnrrW8w8rR2N/m7fT7AgkQFx4lLDM6QUhPVl1ka3J5gIeOlZyjqrG4PkVMU1phaG92", "Y29tLmNvb2xhcGsubWFya2V0Jl5lbHN6gYiPlp2kq7K5wMfO1dzj6vH4/wYNFBsiKTA3PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBceJSwzOkFIT1ZdZGtyeYCHjpWco6qxuD5FTFNaYWhvdiZkOWZmNTY3ZWVlNWJhZDk0N2JkMDM0MTkyNGRkNzMyMyYxNzAwMDAwMDAyJjI2MDQyMDE=", "bdb80c0d4774efc4ad44d3420b76637e", "NjU1M2YxMDIvZDQ2Mzg5OO", "\$2y\$10\$NjU1M2YxMDIvZDQ2Mzg5OO6IwpvVne0kAHfqtMP4AVtB9mcZaqXLS", "v3JDJ5JDEwJE5qVTFNMll4TURJdlpEUTJNemc1T082SXdwdlZuZTBrQUhmcXRNUDRBVnRCOW1jWmFxWExT"),
        Vector("ShuzlmID; ; ; ; Xiaomi; Redmi; 23127PN0CC; missi-user 15; null", 1700000001L, 2604201, "com.coolapk.market", 136, "SVBXXmVsc3qBiI+WnaSrsrnAx87V3OPq8fj/Bg0UGyIpMDc+RUxTWmFob3Z9hIuSmaCnrrW8w8rR2N/m7fT7AgkQFx4lLDM6QUhPVl1ka3J5gIeOlZyjqrG4PkVMU1ph", "Y29tLmNvb2xhcGsubWFya2V0JklQV15lbHN6gYiPlp2kq7K5wMfO1dzj6vH4/wYNFBsiKTA3PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBceJSwzOkFIT1ZdZGtyeYCHjpWco6qxuD5FTFNaYSY2NWVlYzZhYmU2NGU4NjJjYjdhNzVhYzk4OGMwYmExNyYxNzAwMDAwMDAxJjI2MDQyMDE=", "c94014eb8fef781a55fe1e9a7e592a41", "NjU1M2YxMDEvNWMwNzQ2Ne", "\$2y\$10\$NjU1M2YxMDEvNWMwNzQ2NerkF/z8OZkPSB4pHjqsHhfBQuij3j58C", "v3JDJ5JDEwJE5qVTFNMll4TURFdk5XTXdOelEyTmVya0YvejhPWmtQU0I0cEhqcXNIaGZCUXVpajNqNThD"),
        Vector("ShuzlmID; ; ; ; Xiaomi; Redmi; 23127PN0CC; missi-user 15; null", 1700000002L, 2604201, "com.coolapk.market", 140, "XmVsc3qBiI+WnaSrsrnAx87V3OPq8fj/Bg0UGyIpMDc+RUxTWmFob3Z9hIuSmaCnrrW8w8rR2N/m7fT7AgkQFx4lLDM6QUhPVl1ka3J5gIeOlZyjqrG4PkVMU1phaG92", "Y29tLmNvb2xhcGsubWFya2V0Jl5lbHN6gYiPlp2kq7K5wMfO1dzj6vH4/wYNFBsiKTA3PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBceJSwzOkFIT1ZdZGtyeYCHjpWco6qxuD5FTFNaYWhvdiY2NWVlYzZhYmU2NGU4NjJjYjdhNzVhYzk4OGMwYmExNyYxNzAwMDAwMDAyJjI2MDQyMDE=", "ee2409e6e130e6a94619da84220a6450", "NjU1M2YxMDIvNTQ4OWMwYu", "\$2y\$10\$NjU1M2YxMDIvNTQ4OWMwYuWE/EHkDRcJ87gsCPu4fpkBhw4fw4ILG", "v3JDJ5JDEwJE5qVTFNMll4TURJdk5UUTRPV013WXVXRS9FSGtEUmNKODdnc0NQdTRmcGtCaHc0Znc0SUxH"),
        Vector("ShuzlmID; ; ; ; Xiaomi; Redmi; 23127PN0CC; missi-user 15; null", 1700000010L, 2604201, "com.coolapk.market", 172, "Bg0UGyIpMDc+RUxTWmFob3Z9hIuSmaCnrrW8w8rR2N/m7fT7AgkQFx4lLDM6QUhPVl1ka3J5gIeOlZyjqrG4PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBce", "Y29tLmNvb2xhcGsubWFya2V0JgYNFBsiKTA3PkVMU1phaG92fYSLkpmgp661vMPK0djf5u30+wIJEBceJSwzOkFIT1ZdZGtyeYCHjpWco6qxuD5FTFNaYWhvdn2Ei5KZoKeutbzDytHY3+bt9PsCCRAXHiY2NWVlYzZhYmU2NGU4NjJjYjdhNzVhYzk4OGMwYmExNyYxNzAwMDAwMDEwJjI2MDQyMDE=", "603c0b1eca54cbe05ef6c2147b6e602c", "NjU1M2YxMGEvMjc4Njg5YO", "\$2y\$10\$NjU1M2YxMGEvMjc4Njg5YO4byLczmriWtEXwPoPV0J2KP4olan7/e", "v3JDJ5JDEwJE5qVTFNMll4TUdFdk1qYzROamc1WU80YnlMY3ptcmlXdEVYd1BvUFYwSjJLUDRvbGFuNy9l"),
    )

    private val invalidSalts = listOf(
        InvalidSalt("ShuzlmID; ; ; ; Xiaomi; Redmi; 23127PN0CC; missi-user 15; null", 1700000000L, "NjU1M2YxMDAvZmNkZDI4YR", "NjU1M2YxMDAvZmNkZDI4YO", true),
        InvalidSalt("ShuzlmID; ; ; ; Xiaomi; Redmi; 23127PN0CC; missi-user 15; null", 1700000003L, "NjU1M2YxMDMvOTQ0NzhjN+", "", false),
        InvalidSalt("test-device-code-abcdef", 1700000000L, "NjU1M2YxMDAvZDdjYzU4Nx", "NjU1M2YxMDAvZDdjYzU4Nu", true),
        InvalidSalt("test-device-code-abcdef", 1700000001L, "NjU1M2YxMDEvMDYzYTIwN+", "", false),
        InvalidSalt("", 1700000000L, "NjU1M2YxMDAvNjVhMTc1Z+", "", false),
        InvalidSalt("", 1700000001L, "NjU1M2YxMDEvODJkNjk2ZR", "NjU1M2YxMDEvODJkNjk2ZO", true),
    )

    private val settingPrefix = "\$2y\$10\$"

    @Test
    fun blobMatchesReference() {
        val blob = buildBlob()
        assertEquals(12800, blob.size)
        assertEquals(BLOB_SHA256, sha256Hex(blob))
    }

    @Test
    fun layer1Segment() {
        val blob = buildBlob()
        for (v in vectors) {
            val segment = CoolapkAuth.segmentOf(blob, v.ts, v.versionCode)
            assertEquals("segment 不一致，ts=" + v.ts, v.segmentB64, CoolapkAuth.base64Encode(segment))
        }
    }

    @Test
    fun layer2Plain() {
        val blob = buildBlob()
        for (v in vectors) {
            val segment = CoolapkAuth.segmentOf(blob, v.ts, v.versionCode)
            val plain = CoolapkAuth.plainOf(v.pkg, segment, v.device, v.ts, v.versionCode)
            assertEquals("plain 不一致，ts=" + v.ts, v.plainB64, CoolapkAuth.base64Encode(plain))
        }
    }

    @Test
    fun layer3Password() {
        val blob = buildBlob()
        for (v in vectors) {
            val segment = CoolapkAuth.segmentOf(blob, v.ts, v.versionCode)
            val plain = CoolapkAuth.plainOf(v.pkg, segment, v.device, v.ts, v.versionCode)
            assertEquals("password 不一致，ts=" + v.ts, v.passwordHex, CoolapkAuth.passwordOf(plain))
        }
    }

    @Test
    fun layer4SaltAndBcrypt() {
        val blob = buildBlob()
        for (v in vectors) {
            val segment = CoolapkAuth.segmentOf(blob, v.ts, v.versionCode)
            val plain = CoolapkAuth.plainOf(v.pkg, segment, v.device, v.ts, v.versionCode)
            assertEquals("salt22 不一致，ts=" + v.ts, v.salt22, CoolapkAuth.salt22Of(v.ts, plain))
            assertTrue("参考向量里的盐应当是规范盐，ts=" + v.ts, Bcrypt.isValidSalt(v.salt22))
            val hashed = Bcrypt.hashpw(v.passwordHex.toByteArray(Charsets.US_ASCII), settingPrefix + v.salt22)
            assertEquals("bcrypt 摘要不一致，ts=" + v.ts, v.bcryptHash, hashed)
        }
    }

    @Test
    fun layer5Token() {
        for (v in vectors) {
            val token = "v3" + CoolapkAuth.base64Encode(v.bcryptHash.toByteArray(Charsets.US_ASCII)).trimEnd('=')
            assertEquals("token 不一致，ts=" + v.ts, v.token, token)
        }
    }

    @Test
    fun generateTokenV3AtFixedTimestamp() {
        val blob = buildBlob()
        for (v in vectors) {
            val pair = CoolapkAuth.generateTokenV3(v.device, v.versionCode, v.pkg, v.ts) { blob }
            assertEquals("返回的时间戳应与入参一致，ts=" + v.ts, v.ts, pair.second)
            assertEquals("generateTokenV3 结果不一致，ts=" + v.ts, v.token, pair.first)
        }
    }

    @Test
    fun blobIndexIsStable() {
        val blob = buildBlob()
        for (v in vectors) {
            val index = ((v.ts + v.versionCode) % 100).toInt() * 4 + 0x80
            assertEquals("blob 下标不一致，ts=" + v.ts, v.blobIndex, index)
            assertEquals(96, CoolapkAuth.segmentOf(blob, v.ts, v.versionCode).size)
        }
    }

    /**
     * 反例分两类，参考实现 pyca 对两者都抛 Invalid salt，本实现必须区分开：
     *
     * 第一类：盐里出现 bcrypt 字母表外的字符（典型是标准 base64 的加号），这种盐在数学上没有对应的
     * 128 bit 值，只能抛 Invalid salt，前探逻辑据此换下一秒，与参考实现行为一致。
     * 第二类：盐的字符都在字母表内、只是末位低 4 bit 非 0，截断后仍然可算，必须算出 60 位摘要，
     * 而且与把末位低 4 bit 清零的同一条盐算出同一个摘要。
     */
    @Test
    fun invalidSaltsSplitByHashability() {
        val blob = buildBlob()
        var hashable = 0
        var rejected = 0
        for (e in invalidSalts) {
            val salt = CoolapkAuth.saltAt(e.device, e.ts, CoolapkAuth.VERSION_CODE, CoolapkAuth.PACKAGE_NAME, blob)
            assertEquals("盐值应与参考实现一致，ts=" + e.ts, e.salt22, salt)
            assertFalse("应当判定为非规范盐，ts=" + e.ts, Bcrypt.isValidSalt(salt))
            val plain = CoolapkAuth.plainOf(
                CoolapkAuth.PACKAGE_NAME,
                CoolapkAuth.segmentOf(blob, e.ts, CoolapkAuth.VERSION_CODE),
                e.device,
                e.ts,
                CoolapkAuth.VERSION_CODE,
            )
            val password = CoolapkAuth.passwordOf(plain).toByteArray(Charsets.US_ASCII)
            if (!e.hashable) {
                var threw = false
                try {
                    Bcrypt.hashpw(password, settingPrefix + salt)
                } catch (ex: IllegalArgumentException) {
                    threw = true
                }
                assertTrue("字母表外的盐必须抛 Invalid salt，ts=" + e.ts, threw)
                rejected++
                continue
            }
            val hashed = Bcrypt.hashpw(password, settingPrefix + salt)
            assertEquals("可算的盐必须给出 60 位摘要，ts=" + e.ts, 60, hashed.length)
            val truncated = Bcrypt.hashpw(password, settingPrefix + e.truncated)
            assertEquals("末位低 4 bit 应被丢弃，ts=" + e.ts, hashed.substring(29), truncated.substring(29))
            hashable++
        }
        assertEquals(3, hashable)
        assertEquals(3, rejected)
    }

    /** 固定时间戳、但盐里出现 bcrypt 字母表外的加号：无法构造 128 bit 盐，按 kind=bcrypt_salt 报错 */
    @Test
    fun fixedTimestampWithUnhashableSaltThrows() {
        val blob = buildBlob()
        var kind = ""
        try {
            CoolapkAuth.generateTokenV3(PROBE_DEVICE, CoolapkAuth.VERSION_CODE, CoolapkAuth.PACKAGE_NAME, 1700000001L) { blob }
        } catch (e: CoolapkAuthException) {
            kind = e.kind
        }
        assertEquals("bcrypt_salt", kind)
    }

    /** 起点盐不规范、第 SHIFT 秒才是规范盐：应当返回起点加 SHIFT 的那一秒，并与参考实现逐字符一致 */
    @Test
    fun probeSkipsToFirstCanonicalSalt() {
        val blob = buildBlob()
        val pair = CoolapkAuth.probeToken(PROBE_DEVICE, PROBE_START, CoolapkAuth.VERSION_CODE, CoolapkAuth.PACKAGE_NAME, blob)
        assertEquals(PROBE_START + PROBE_SHIFT, pair.second)
        assertEquals(PROBE_TOKEN, pair.first)
    }

    /** 整窗 16 秒都没有规范盐：退回起点秒照算 token，长度 3 加 80，不以异常收场 */
    @Test
    fun probeFallsBackWhenWindowHasNoCanonicalSalt() {
        val blob = buildBlob()
        val salt = CoolapkAuth.saltAt(PROBE_DEVICE, FALLBACK_START, CoolapkAuth.VERSION_CODE, CoolapkAuth.PACKAGE_NAME, blob)
        assertFalse(Bcrypt.isValidSalt(salt))
        for (k in 0..CoolapkAuth.MAX_AHEAD) {
            val next = CoolapkAuth.saltAt(PROBE_DEVICE, FALLBACK_START + k, CoolapkAuth.VERSION_CODE, CoolapkAuth.PACKAGE_NAME, blob)
            assertFalse("窗口内第 " + k + " 秒不应是规范盐", Bcrypt.isValidSalt(next))
        }
        val pair = CoolapkAuth.probeToken(PROBE_DEVICE, FALLBACK_START, CoolapkAuth.VERSION_CODE, CoolapkAuth.PACKAGE_NAME, blob)
        assertEquals(FALLBACK_START, pair.second)
        assertEquals(82, pair.first.length)
        assertTrue(pair.first.startsWith("v3"))
    }

    private fun buildBlob(): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < 100) {
            val raw = ByteArray(96) { j -> ((i * 31 + j * 7) % 256).toByte() }
            out.write(CoolapkAuth.base64Encode(raw).toByteArray(Charsets.US_ASCII))
            i++
        }
        return out.toByteArray()
    }

    private fun sha256Hex(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val value = b.toInt() and 0xFF
            sb.append(HEX[value ushr 4])
            sb.append(HEX[value and 0x0F])
        }
        return sb.toString()
    }

    private companion object {
        private const val HEX = "0123456789abcdef"
        private const val BLOB_SHA256 = "0f331aa8182465900b9c5c7a79d4a424191667bbf74ca6abf5bcf7cd7a997a1a"
        private const val PROBE_DEVICE = "test-device-code-abcdef"
        private const val PROBE_START = 1700000000L
        private const val PROBE_SHIFT = 6L
        private const val PROBE_TOKEN = "v3JDJ5JDEwJE5qVTFNMll4TURZdlpqWmhaR05sWU9KQ3lMV1N2VDdkR3FOUjZ2bzh4djFHUTJIamNZVHA2"
        private const val FALLBACK_START = 1700085629L
    }
}

/**
 * 设备码编码的往返测试，向量与参考实现 device.py 一致：
 * 明文 "SZKLM8f3a1c2b; ; ; ; Xiaomi; Redmi; M2012K11AC; SKQ1.211006.001; null" 先 base64 再整串反转去等号。
 */
class DeviceCodeTest {
    @Test
    fun encodeMatchesReference() {
        val code = DeviceCode.encode("SZKLM8f3a1c2b", "Xiaomi", "Redmi", "M2012K11AC", "SKQ1.211006.001")
        assertEquals("sxWduByOxADMuYDMwETMy4SMRt0UgszQBFTMLJTMwITTgsTatRWZSByOp12bhlGWgsDI7AyOgsjYyMWMhNjZ40ETLp1U", code)
    }

    @Test
    fun decodeRestoresPlainText() {
        val plain = "SZKLM8f3a1c2b; ; ; ; Xiaomi; Redmi; M2012K11AC; SKQ1.211006.001; null"
        val code = DeviceCode.encode("SZKLM8f3a1c2b", "Xiaomi", "Redmi", "M2012K11AC", "SKQ1.211006.001")
        assertEquals(plain, DeviceCode.decode(code))
    }

    @Test
    fun encodeIsReversedBase64WithoutPadding() {
        val code = DeviceCode.encode("abc", "Xiaomi", "Redmi", "M2012K11AC", "SKQ1.211006.001")
        assertFalse("编码结果不应包含等号", code.contains('='))
        val plain = "abc; ; ; ; Xiaomi; Redmi; M2012K11AC; SKQ1.211006.001; null"
        assertEquals(CoolapkAuth.base64Encode(plain.toByteArray(Charsets.UTF_8)).trimEnd('=').reversed(), code)
    }
}
