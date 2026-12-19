package com.sukisu.ultra.ai.host

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 内核模块自定义命令的硬拦截边界：复用 [com.sukisu.ultra.ai.AiCommandGate] 的规则表，
 * 只对 BLOCKED（`rm -rf /`、`dd` 写块设备等）硬拦；READ_ONLY / NEEDS_APPROVAL 留给
 * 确认卡与 KMOD_GATE 审批流，不能误伤正常模块脚本（insmod/echo/mkdir/cp 等）。
 *
 * 纯 JVM：blockedCommandReason 只走命令网关的静态规则，不读仓库、不碰 Context。
 */
class AiKernelModuleControllerFactsTest {

    @Test
    fun blocksRecursiveRootDelete() {
        assertNotNull(AiKernelModuleController.blockedCommandReason("rm -rf /"))
    }

    @Test
    fun blocksDdWritingToBlockDevice() {
        assertNotNull(
            AiKernelModuleController.blockedCommandReason("dd if=/dev/zero of=/dev/block/mmcblk0")
        )
    }

    @Test
    fun blocksEmptyCommand() {
        assertNotNull(AiKernelModuleController.blockedCommandReason(""))
    }

    @Test
    fun doesNotBlockInsmodOfNormalModule() {
        assertNull(
            AiKernelModuleController.blockedCommandReason("insmod /system/modules/foo.ko")
        )
    }

    @Test
    fun doesNotBlockEcho() {
        assertNull(AiKernelModuleController.blockedCommandReason("echo hello"))
    }

    @Test
    fun doesNotBlockMkdirInsideModuleDir() {
        assertNull(AiKernelModuleController.blockedCommandReason("mkdir -p /data/adb/kpm/foo"))
    }

    @Test
    fun doesNotBlockCopy() {
        assertNull(AiKernelModuleController.blockedCommandReason("cp foo.ko /system/modules/foo.ko"))
    }

    @Test
    fun doesNotBlockRecursiveDeleteInsideAdbModules() {
        // 具体子目录不是根/关键分区，走确认卡而不是硬拦，避免误伤正常模块清理。
        assertNull(
            AiKernelModuleController.blockedCommandReason("rm -rf /data/adb/modules/foo")
        )
    }
}
