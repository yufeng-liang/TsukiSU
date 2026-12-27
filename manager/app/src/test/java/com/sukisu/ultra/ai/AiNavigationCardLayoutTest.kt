package com.sukisu.ultra.ai

import com.sukisu.ultra.ai.api.AiSettingsTarget
import com.sukisu.ultra.ai.host.ManagerAiTarget
import com.sukisu.ultra.ui.component.bottombar.BottomBarDestination
import com.sukisu.ultra.ui.navigation3.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 导航卡片长标题排法与设置动作标签的纯单测。 */
class AiNavigationCardLayoutTest {

    @Test
    fun `settings targets use go to settings action`() {
        assertTrue(isSettingsNavigationTarget(ManagerAiTarget.Tab(BottomBarDestination.Setting, "su")))
        assertTrue(
            isSettingsNavigationTarget(
                ManagerAiTarget.Push(Route.AiSettings, AiSettingsTarget.Model),
            ),
        )
        assertFalse(isSettingsNavigationTarget(ManagerAiTarget.Tab(BottomBarDestination.Module)))
        assertFalse(isSettingsNavigationTarget(ManagerAiTarget.Push(Route.AppHelp())))
        assertFalse(isSettingsNavigationTarget(null))
    }

    @Test
    fun `long titles stack while short titles stay compact`() {
        // 单行放得下：紧凑。
        assertEquals(AiNavigationTitleMode.Compact, aiNavigationTitleMode("应用使用帮助 · 模块", 220f, 300f))
        // 单行放不下：堆叠，页面名单独占下一行。
        assertEquals(AiNavigationTitleMode.Stacked, aiNavigationTitleMode("应用使用帮助 · 已安装模块管理", 340f, 300f))
        // 刚好贴边（0.5px 容差内）仍按紧凑处理，避免测量取整误判。
        assertEquals(AiNavigationTitleMode.Compact, aiNavigationTitleMode("应用使用帮助 · 模块", 300.4f, 300f))
        assertEquals(AiNavigationTitleMode.Stacked, aiNavigationTitleMode("应用使用帮助 · 模块", 300.6f, 300f))
        // 没有页面名时没有可另起一行的内容，始终紧凑。
        assertEquals(AiNavigationTitleMode.Compact, aiNavigationTitleMode("", 999f, 10f))
        assertEquals(AiNavigationTitleMode.Compact, aiNavigationTitleMode("   ", 999f, 10f))
    }
}