// 真机基线 profile 采集器。
//
// 覆盖「用户真的会做」的路径：冷启动、四个 tab、上下滚动，以及每个高频二级页的进入/返回。
// 早期版本用坐标比例点，换主题/换布局就会点空；现在改成按控件文本导航（Compose 的语义树对
// uiautomator 是可见的，实测能按文本找到并点击），只有底栏这类没有独立文本热区的区域才用比例。
//
// 采集只做「读」操作：不点卸载、不改开关、不触发重启。唯一的例外是 AI 助手首次进入的
// 免责声明——用户已明确要求把 AI 助手页纳入采集，所以遇到「同意并继续」会点掉再进页面。
package com.sukisu.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    private val packageName: String
        get() = InstrumentationRegistry.getArguments().getString("targetAppId")
            ?: throw IllegalStateException("targetAppId 没通过 instrumentation 参数传进来")

    @Test
    fun startup() {
        rule.collect(
            packageName = packageName,
            maxIterations = 2,
            includeInStartupProfile = true,
        ) {
            pressHome()
            startActivityAndWait()
            device.wait(Until.hasObject(By.pkg(packageName).depth(0)), 10_000)
            device.waitForIdle()
        }
    }

    @Test
    fun interactions() {
        // 3 轮：同一段路径重复走两遍以上，profile 里才会留下「稳定热点」而不是单次噪声。
        rule.collect(
            packageName = packageName,
            maxIterations = 3,
            includeInStartupProfile = false,
        ) {
            pressHome()
            startActivityAndWait()
            device.wait(Until.hasObject(By.pkg(packageName).depth(0)), 10_000)
            device.waitForIdle()

            assertFullUiOrFail()

            // 首页：卡片区上下滚一轮（状态卡、AI 助手卡、统计卡、版本信息都在这一页）
            scrollPage(down = true, times = 2)
            scrollPage(down = false, times = 2)

            // 隐藏环境向导/专栏（首页「隐藏环境进行中」卡片进入）：只进页面滚动、不点任何执行按钮，
            // 把向导页的组成与首帧带进 profile（向导页卡片多、展开动画多，是新的重页面）。
            if (clickText("隐藏环境进行中") || clickText("隐藏环境已完成")) {
                Thread.sleep(800)
                scrollPage(down = true, times = 1)
                scrollPage(down = false, times = 1)
                pressBack()
                Thread.sleep(400)
            }

            // AI 助手：入口 → （首次会先出免责声明，点掉才能进真页面）→ 页面滚动 + 换一批。
            // 换一批只重排推荐卡片，不发请求、不选模型、不发送消息。
            if (clickText("AI 助手")) {
                Thread.sleep(700)
                if (clickText("同意并继续")) {
                    Thread.sleep(900)
                }
                scrollPage(down = true, times = 1)
                scrollPage(down = false, times = 1)
                clickText("换一批")
                Thread.sleep(700)
                pressBack()
                Thread.sleep(400)
            }

            // 设置：每个高频子页都进一次，覆盖「推送 + 二级页首帧 + 滚动 + 返回」
            tapTab(3)
            for (row in SECONDARY_SETTINGS) {
                if (!clickText(row)) continue
                Thread.sleep(700)
                scrollPage(down = true, times = 1)
                pressBack()
                Thread.sleep(400)
            }
            // 弹窗型设置项（不点任何选项，只把弹窗的组成/首帧带进 profile）
            for (row in DIALOG_SETTINGS) {
                if (!clickText(row)) continue
                Thread.sleep(400)
                pressBack()
                Thread.sleep(300)
            }

            // 模块：列表滚动 + 搜索页（搜索是独立页面，点进去就返回）
            tapTab(2)
            scrollPage(down = true, times = 3)
            scrollPage(down = false, times = 2)
            if (clickText("搜索模块")) {
                Thread.sleep(700)
                pressBack()
                Thread.sleep(400)
            }

            // 超级用户：列表滚动 + 第一个 app 的详情页（详情页是重页面，必须覆盖）
            tapTab(1)
            scrollPage(down = true, times = 2)
            scrollPage(down = false, times = 1)
            // 点列表第一行（app 列表区域中间）；点开是详情页，不会触发别的动作
            device.click(device.displayWidth / 2, (device.displayHeight * 0.30f).toInt())
            Thread.sleep(700)
            scrollPage(down = true, times = 1)
            pressBack()
            Thread.sleep(400)

            // 设置 → 模块上传 → 模块商店 → 模块详情：商店链路也要覆盖。
            // 商店要联网，失败就跳过，别让一次网络抖动把整次采集判死。
            tapTab(3)
            if (clickText("模块上传")) {
                Thread.sleep(700)
                if (clickText("模块商店") || clickText("商店")) {
                    Thread.sleep(1200)
                    scrollPage(down = true, times = 2)
                    device.click(device.displayWidth / 2, (device.displayHeight * 0.34f).toInt())
                    Thread.sleep(900)
                    scrollPage(down = true, times = 2)
                    pressBack()
                    Thread.sleep(400)
                }
                pressBack()
                Thread.sleep(400)
            }

            // 最后回主页，让 profile 收尾落在最热的页面上
            tapTab(0)
            scrollPage(down = true, times = 1)
            scrollPage(down = false, times = 1)
        }
    }

    /** 设置页里「点进去是一个独立页面」的项。 */
    private val SECONDARY_SETTINGS = listOf(
        "主题设置",
        "主题商店",
        "模块上传",
        "模块与扩展",
        "Root 与安全",
        "诊断与维护",
        "关于",
    )

    /** 设置页里「点开是一个弹窗」的项，只打开再关掉。 */
    private val DIALOG_SETTINGS = listOf("界面风格", "语言")

    /** 按文本点一个控件，找不到就返回 false（不阻塞本轮采集）。 */
    private fun MacrobenchmarkScope.clickText(text: String, timeoutMs: Long = 2_000): Boolean {
        val node = device.wait(Until.findObject(By.text(text)), timeoutMs)
            ?: device.wait(Until.findObject(By.textContains(text)), timeoutMs)
            ?: return false
        node.click()
        device.waitForIdle()
        return true
    }

    /**
     * 底栏四个 tab：这几个 tab 的文字节点没有独立可点的热区，按比例点更稳。
     * y 取 0.93h（图标下缘，仍在胶囊热区内）。
     */
    private fun MacrobenchmarkScope.tapTab(index: Int) {
        val w = device.displayWidth
        val h = device.displayHeight
        val xs = floatArrayOf(0.19f, 0.40f, 0.60f, 0.81f)
        device.click((w * xs[index]).toInt(), (h * 0.93f).toInt())
        device.waitForIdle()
        Thread.sleep(450)
    }

    private fun MacrobenchmarkScope.scrollPage(down: Boolean, times: Int = 1) {
        val w = device.displayWidth
        val h = device.displayHeight
        val cx = w / 2
        val near = (h * 0.35f).toInt()
        val far = (h * 0.70f).toInt()
        repeat(times) {
            if (down) device.swipe(cx, far, cx, near, 28) else device.swipe(cx, near, cx, far, 28)
            Thread.sleep(220)
        }
    }

    /**
     * 探针：确认 app 处于「功能完整」状态，而不是首页的降级态。
     *
     * 没检测到 KernelSU 时，首页只留一个「未安装」提示，底栏和所有页面都隐藏；此时后面的点击
     * 全部点空，采集仍会成功返回，但产出的 profile 只覆盖首页——不会报错，最坑。
     *
     * 判定办法：点设置 tab → 找「主题设置」这一行。功能完整时才存在；降级态下找不到就直接抛错。
     */
    private fun MacrobenchmarkScope.assertFullUiOrFail() {
        tapTab(3)
        val found = device.wait(Until.hasObject(By.text("主题设置")), 4_000)
        if (!found || device.currentPackageName != packageName) {
            throw IllegalStateException(
                "首页是降级态：没检测到 KernelSU，底栏与各页面都被隐藏，按文本的点击都会失败。" +
                    "继续采集只会得到一份仅覆盖首页的瘦 profile，故中止。请先在 KernelSU 正常工作的状态下重新采集。"
            )
        }
        tapTab(0)
    }
}
