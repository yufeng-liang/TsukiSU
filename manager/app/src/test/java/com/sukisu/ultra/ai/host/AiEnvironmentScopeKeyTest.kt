package com.sukisu.ultra.ai.host

import com.sukisu.ultra.ai.api.AiEnvironmentScopes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * [AiEnvironment.scopeKey] 必须覆盖 AiEnvironmentScopes 的每一个布尔位；
 * 三个 superuser 权限位（root control / temporary root / switch）漏进缓存键时，
 * 15 秒窗口内会回陈旧的 access 块。
 */
class AiEnvironmentScopeKeyTest {

    private fun scopes(
        root: Boolean = false,
        superuser: Boolean = false,
        superuserRootControl: Boolean = false,
        superuserTemporaryRoot: Boolean = false,
        superuserSwitch: Boolean = false,
        modules: Boolean = false,
        extensions: Boolean = false,
        web: Boolean = false,
        theme: Boolean = false,
        includeContext: Boolean = false,
    ) = AiEnvironmentScopes(
        root, superuser, superuserRootControl, superuserTemporaryRoot, superuserSwitch,
        modules, extensions, web, theme, includeContext,
    )

    @Test
    fun scopeKeyChangesForEveryScopeBit() {
        val base = AiEnvironment.scopeKey(scopes())
        val flips: List<(AiEnvironmentScopes) -> AiEnvironmentScopes> = listOf(
            { it.copy(root = true) },
            { it.copy(superuser = true) },
            { it.copy(superuserRootControl = true) },
            { it.copy(superuserTemporaryRoot = true) },
            { it.copy(superuserSwitch = true) },
            { it.copy(modules = true) },
            { it.copy(extensions = true) },
            { it.copy(web = true) },
            { it.copy(theme = true) },
            { it.copy(includeContext = true) },
        )
        val keys = flips.map { AiEnvironment.scopeKey(it(scopes())) }
        keys.forEach { assertNotEquals("scopeKey misses a scope bit: $it", base, it) }
        assertEquals("two different bits must not collide in the key", keys.toSet().size, keys.size)
    }

    @Test
    fun superuserPermissionBitsArePartOfTheKey() {
        val base = scopes(superuser = true)
        assertNotEquals(
            AiEnvironment.scopeKey(base),
            AiEnvironment.scopeKey(base.copy(superuserRootControl = true)),
        )
        assertNotEquals(
            AiEnvironment.scopeKey(base),
            AiEnvironment.scopeKey(base.copy(superuserTemporaryRoot = true)),
        )
        assertNotEquals(
            AiEnvironment.scopeKey(base),
            AiEnvironment.scopeKey(base.copy(superuserSwitch = true)),
        )
    }
}
