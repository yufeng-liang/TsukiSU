// 真机基线 profile 采集器。
//
// 只跑「用户真的会做」的路径：冷启动、四个 tab 切换、上下滚动、进二级页再返回。
// 全程用坐标比例而不是控件文本——这个 app 是 Compose 写的，uiautomator 拿不到文本节点，
// 按比例点更稳，换台分辨率不同的机器也能跑。
package com.sukisu.baselineprofile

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
        rule.collect(
            packageName = packageName,
            maxIterations = 2,
            includeInStartupProfile = false,
        ) {
            pressHome()
            startActivityAndWait()
            device.wait(Until.hasObject(By.pkg(packageName).depth(0)), 10_000)
            device.waitForIdle()

            val w = device.displayWidth
            val h = device.displayHeight
            val tabY = (h * 0.94f).toInt()
            val tabX = floatArrayOf(0.12f, 0.37f, 0.62f, 0.88f).map { (w * it).toInt() }
            val centerX = w / 2
            val scrollFrom = (h * 0.72f).toInt()
            val scrollTo = (h * 0.38f).toInt()

            // 四个 tab：主页 / 超级用户 / 模块 / 设置，每个都滚两屏
            for (x in tabX) {
                device.click(x, tabY)
                device.waitForIdle()
                Thread.sleep(450)
                repeat(2) {
                    device.swipe(centerX, scrollFrom, centerX, scrollTo, 30)
                    Thread.sleep(220)
                }
                device.swipe(centerX, scrollTo, centerX, scrollFrom, 30)
                Thread.sleep(300)
            }

            // 设置页进二级页再返回，把 push / pop 的转场与二级页首帧也算进热点
            device.click(tabX[3], tabY)
            device.waitForIdle()
            Thread.sleep(450)
            repeat(2) {
                device.click((w * 0.42f).toInt(), (h * 0.362f).toInt())
                device.waitForIdle()
                Thread.sleep(700)
                repeat(2) {
                    device.swipe(centerX, scrollFrom, centerX, scrollTo, 30)
                    Thread.sleep(220)
                }
                device.pressBack()
                device.waitForIdle()
                Thread.sleep(700)
            }

            // 模块列表（重页面，卡片多）
            device.click(tabX[2], tabY)
            device.waitForIdle()
            Thread.sleep(450)
            repeat(3) {
                device.swipe(centerX, scrollFrom, centerX, scrollTo, 30)
                Thread.sleep(220)
            }
            repeat(2) {
                device.swipe(centerX, scrollTo, centerX, scrollFrom, 30)
                Thread.sleep(220)
            }
        }
    }
}
