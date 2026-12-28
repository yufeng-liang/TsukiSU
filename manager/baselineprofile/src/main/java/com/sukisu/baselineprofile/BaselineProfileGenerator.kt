// 真机基线 profile 采集器。
//
// 覆盖「用户真的会做」的路径：冷启动、四个 tab、上下滚动，以及每个高频二级页的进入/返回。
// 早期版本用坐标比例点，换主题/换布局就会点空；现在改成按控件文本导航（Compose 的语义树对
// uiautomator 是可见的，实测能按文本找到并点击），只有底栏这类没有独立文本热区的区域才用比例。
//
// 采集只做「读」操作：不点卸载、不改开关、不触发重启。仅有的例外是两处首次进入的免责声明：
// AI 助手（用户已明确要求纳入采集，遇到「同意并继续」会点掉）与模块商店（不读完并承诺，
// 按返回会直接退出商店页，商店与模块详情就采不到，所以遇到时会读到底并点「我已知晓」）。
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

    /**
     * baseline-prof.txt 采集（includeInStartupProfile = false）。
     *
     * 一次采集路径见 [runInteractionPath]；默认 3 轮重复，保证 profile 记录的是稳定热点。
     */
    @Test
    fun interactions() {
        rule.collect(
            packageName = packageName,
            maxIterations = 3,
            includeInStartupProfile = false,
        ) {
            runInteractionPath()
        }
    }

    /**
     * startup-prof.txt 采集（includeInStartupProfile = true）。
     *
     * 注意：不能只做「启动 + 等待」——在 Android 17 的高刷设备上冷启动只有 ~0.4s，
     * 启动完就空闲，热点方法达不到 JIT 编译阈值，ART 写不出任何规则
     * （报 Generated Profile is empty, before filtering）。所以这里复用同一条主路径：
     * 先冷启动并等待首帧（启动阶段执行过的方法会被 ART 打上 startup 标记），
     * 后续交互让热点沉淀下来，最终只保留和启动相关的规则写入 startup-prof。
     */
    @Test
    fun startup() {
        rule.collect(
            packageName = packageName,
            maxIterations = 3,
            includeInStartupProfile = true,
        ) {
            runInteractionPath()
        }
    }

    /** 主路径：冷启动 → 四个 tab 与各高频二级页的进入/滚动/返回。 */
    private fun MacrobenchmarkScope.runInteractionPath() {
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

            // AI 助手：入口 → （首次会先出免责声明，点掉才能进真页面）→ 助手设置（二级页）→ 页面滚动 + 换一批。
            // 换一批只重排推荐卡片，不发请求、不选模型、不发送消息。
            if (clickDesc("开始对话") || clickText("AI 助手")) {
                Thread.sleep(700)
                // 首次进入会弹免责声明：必须先勾选「我已阅读并同意…」复选框，
                // 「同意并继续」按钮才可点；直接点文字节点点到的是不可用的按钮，不会生效。
                val consentBox = device.wait(Until.findObject(By.checkable(true)), 1_200)
                if (consentBox != null) {
                    runCatching {
                        consentBox.click()
                        device.waitForIdle()
                    }
                    Thread.sleep(250)
                }
                if (clickText("同意并继续")) {
                    Thread.sleep(900)
                }
                // 助手设置页：设置入口是个只有 contentDescription 的图标按钮（文案「助手设置」），
                // 没有可见文字节点，所以按描述找；进页面滚动一轮再返回，覆盖设置页首帧与列表。
                if (clickDesc("助手设置")) {
                    Thread.sleep(900)
                    scrollPage(down = true, times = 1)
                    scrollPage(down = false, times = 1)
                    pressBack()
                    Thread.sleep(500)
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
            // 弹窗/下拉型设置项（不点任何选项，只把弹层的组成/首帧带进 profile）
            for (row in DIALOG_SETTINGS) {
                if (!clickText(row)) continue
                Thread.sleep(400)
                pressBack()
                Thread.sleep(300)
            }

            // 诊断与帮助 → 应用使用帮助：帮助页条目多、文本重，是常驻的新页面，纳入首帧与滚动
            if (clickText("诊断与帮助")) {
                Thread.sleep(700)
                scrollPage(down = true, times = 1)
                scrollPage(down = false, times = 1)
                if (clickText("应用使用帮助")) {
                    Thread.sleep(900)
                    scrollPage(down = true, times = 2)
                    scrollPage(down = false, times = 1)
                    pressBack()
                    Thread.sleep(400)
                }
                pressBack()
                Thread.sleep(400)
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

            // 设置 → 模块上传 → 更多 → 打开模块商店 → 模块详情：商店链路也要覆盖。
            // 商店入口从页面按钮收进了右上角「更多」菜单；商店要联网，失败就跳过，
            // 别让一次网络抖动把整次采集判死。
            tapTab(3)
            if (clickText("模块上传")) {
                Thread.sleep(700)
                if (clickDesc("更多")) {
                    Thread.sleep(500)
                    if (clickText("打开模块商店")) {
                        Thread.sleep(1200)
                        acceptStoreDisclaimerIfShown()
                        scrollPage(down = true, times = 2)
                        device.click(device.displayWidth / 2, (device.displayHeight * 0.34f).toInt())
                        Thread.sleep(900)
                        scrollPage(down = true, times = 2)
                        pressBack()
                        Thread.sleep(400)
                    } else {
                        pressBack()
                        Thread.sleep(300)
                    }
                }
                pressBack()
                Thread.sleep(400)
            }

            // 最后回主页，让 profile 收尾落在最热的页面上
            tapTab(0)
            scrollPage(down = true, times = 1)
            scrollPage(down = false, times = 1)
    }

    /** 设置页里「点进去是一个独立页面」的项。 */
    private val SECONDARY_SETTINGS = listOf(
        "主题设置",
        "备份与恢复",
        "模块上传",
        "模块与扩展",
        "Root 与安全",
        "关于",
    )

    /** 设置页里「点开是一个弹窗/下拉」的项，只打开再关掉。 */
    private val DIALOG_SETTINGS = listOf("界面风格", "语言")

    /**
     * 模块商店首次进入会弹免责声明：正文必须滚到底、「我已阅读并承诺自行承担上述风险」勾选框
     * 才可点，「我已知晓」也要勾了才能点；不处理就按返回会被当成「不接受」直接退出商店页。
     *
     * 这里的处理只读、只勾承诺，不选任何源、不安装任何模块。
     */
    private fun MacrobenchmarkScope.acceptStoreDisclaimerIfShown() {
        if (device.wait(Until.findObject(By.text("关于模块商店源")), 1_800) == null) return
        val hint = By.text("滑到底部读完后才能勾选")
        val cx = device.displayWidth / 2
        val h = device.displayHeight
        var tries = 0
        while (device.findObject(hint) != null && tries < 12) {
            // 在对话框内容区里上滑（40%–60% 高度落在弹窗内部，不会滑到背后的商店列表）
            device.swipe(cx, (h * 0.60f).toInt(), cx, (h * 0.40f).toInt(), 20)
            Thread.sleep(220)
            tries++
        }
        if (clickText("我已阅读并承诺自行承担上述风险")) {
            device.waitForIdle()
            Thread.sleep(250)
        }
        clickText("我已知晓")
        Thread.sleep(700)
        device.waitForIdle()
    }

    /**
     * 底栏四个 tab 的文案，按资源名从被测 app 里取（home / superuser / module / settings），
     * 这样切到英文或其他语言时也能按文本找到底栏，不写死中文。
     */
    private val tabLabels: Array<String> by lazy {
        val res = InstrumentationRegistry.getInstrumentation()
            .targetContext.createPackageContext(packageName, 0)
            .resources
        arrayOf("home", "superuser", "module", "settings")
            .map { name ->
                val id = res.getIdentifier(name, "string", packageName)
                if (id != 0) res.getString(id) else ""
            }.toTypedArray()
    }

    /** 按 contentDescription 点一个控件（只带图标描述的按钮，如「助手设置」），找不到就返回 false。 */
    private fun MacrobenchmarkScope.clickDesc(text: String, timeoutMs: Long = 2_000): Boolean {
        val node = device.wait(Until.findObject(By.desc(text)), timeoutMs)
            ?: device.wait(Until.findObject(By.descContains(text)), timeoutMs)
            ?: return false
        return runCatching {
            node.click()
            device.waitForIdle()
            true
        }.getOrDefault(false)
    }

    /** 按文本点一个控件，找不到就返回 false（不阻塞本轮采集）。 */
    private fun MacrobenchmarkScope.clickText(text: String, timeoutMs: Long = 2_000): Boolean {
        val node = device.wait(Until.findObject(By.text(text)), timeoutMs)
            ?: device.wait(Until.findObject(By.textContains(text)), timeoutMs)
            ?: return false
        return runCatching {
            node.click()
            device.waitForIdle()
            true
        }.getOrDefault(false)
    }

    /**
     * 底栏四个 tab。两套界面风格的底栏布局完全不同：
     * - Miuix 档是浮动胶囊，四个 tab 的热区大致在 x = 0.19 / 0.40 / 0.60 / 0.81；
     * - Material 档是标准 NavigationBar，item 只占中间一段、且未选中时只有图标（没有文字节点）。
     *
     * 写死比例坐标在 Material 下会贴到 item 边缘甚至点空，所以改成读底栏真实热区：
     * 取「可点击 + 底边贴到屏幕底部 4% 内」的控件按 x 排序，点第 index 个；
     * 拿不到（无障碍树没就绪/结构变化）再退回比例坐标。点完还会校验选中项文案，
     * 最多试 3 次——避免底栏尚未渲染就点，导致后面整段路径全部点空却仍“成功”产出瘦 profile。
     */
    private fun MacrobenchmarkScope.tapTab(index: Int) {
        val label = tabLabels.getOrNull(index)?.takeIf { it.isNotBlank() }
        repeat(3) {
            clickBottomTab(index, label)
            if (label == null || isBottomLabelVisible(label)) return
            Thread.sleep(400)
        }
    }

    /** 点底栏第 [index] 个 tab：真实热区优先，比例坐标兜底。 */
    private fun MacrobenchmarkScope.clickBottomTab(index: Int, label: String?) {
        val w = device.displayWidth
        val h = device.displayHeight

        // 无障碍节点在页面重绘/转场后可能立刻失效（UiObject2 抛 StaleObjectException）。
        // 采集路径很长，任何一次读取 bounds 抖动都不该把整轮采集判死：每一步都 runCatching，
        // 拿不到就退回下一级兜底（图标节点 → 底栏热区 → 比例坐标）。
        // 底栏每个 tab 的图标都有 contentDescription（文案与 label 相同），比按文字找可靠：
        // Material 下未选中 tab 只显示图标不显示文字，且选中项是个宽胶囊，按比例坐标点边缘会点空。
        if (label != null) {
            val node = runCatching {
                val bottomTop = h * 0.85f
                val byDesc = device.findObjects(By.desc(label))
                    .filter { it.visibleBounds.top > bottomTop }
                    .maxByOrNull { it.visibleBounds.top }
                byDesc ?: device.findObjects(By.text(label))
                    .filter { it.visibleBounds.top > bottomTop }
                    .maxByOrNull { it.visibleBounds.top }
            }.getOrNull()
            if (node != null) {
                val clicked = runCatching {
                    val b = node.visibleBounds
                    device.click(b.centerX(), b.centerY())
                    device.waitForIdle()
                    true
                }.getOrDefault(false)
                if (clicked) {
                    Thread.sleep(250)
                    return
                }
            }
        }

        // 底栏热区：可点击、贴近屏幕底部（兼容悬浮底栏，其底边可能离屏幕底还有一小段距离）。
        val items = runCatching {
            device.findObjects(By.clickable(true))
                .filter {
                    val b = it.visibleBounds
                    b.bottom >= h * 0.86f && b.height() < h * 0.12f && b.width() < w * 0.45f
                }
                .sortedBy { it.visibleBounds.left }
        }.getOrDefault(emptyList())
        val target = items.getOrNull(index)
        if (target != null && items.size >= 4) {
            val clicked = runCatching {
                val b = target.visibleBounds
                device.click(b.centerX(), b.centerY())
                device.waitForIdle()
                true
            }.getOrDefault(false)
            if (clicked) {
                Thread.sleep(250)
                return
            }
        }

        // 比例兜底：Material 悬浮底栏 4 个 tab 的图标中心约在 0.19 / 0.45 / 0.655 / 0.865 宽处，
        // 纵向取底栏中心（0.929h），避开手势区与节点边缘。
        val xs = floatArrayOf(0.19f, 0.45f, 0.655f, 0.865f)
        device.click((w * xs[index]).toInt(), (h * 0.929f).toInt())
        device.waitForIdle()
        Thread.sleep(350)
    }

    /** 底栏是否已经显示该 tab 的文案（Material 选中项会显示文字，可用来确认切换成功）。 */
    private fun MacrobenchmarkScope.isBottomLabelVisible(label: String): Boolean {
        val h = device.displayHeight
        if (!device.wait(Until.hasObject(By.text(label)), 1_500)) return false
        // 节点刚查到就可能因为重组 / 转场失效，读取 bounds 时抛 StaleObjectException
        // 只当作「这次没确认到」，交给 tapTab 重试，不能把整轮采集打断。
        return runCatching {
            device.findObjects(By.text(label)).any { it.visibleBounds.top > h * 0.85f }
        }.getOrDefault(false)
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
        // 首页数据是异步加载的：底栏和卡片可能晚于首帧才出现，先等首页锚点（版本信息卡）再点，
        // 否则容易在底栏还没渲染时点空，被误判成「降级态」。
        device.wait(Until.hasObject(By.textContains("管理器版本")), 6_000)
        var found = false
        repeat(3) {
            tapTab(3)
            if (device.wait(Until.hasObject(By.text("主题设置")), 3_000)) {
                found = true
                return@repeat
            }
            tapTab(3)
        }
        if (!found && !device.wait(Until.hasObject(By.text("主题设置")), 2_000)) {
            throw IllegalStateException(
                "首页是降级态：没检测到 KernelSU，底栏与各页面都被隐藏，按文本的点击都会失败。" +
                    "继续采集只会得到一份仅覆盖首页的瘦 profile，故中止。请先在 KernelSU 正常工作的状态下重新采集。"
            )
        }
        tapTab(0)
    }
}
