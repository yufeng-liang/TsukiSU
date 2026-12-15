package com.sukisu.ultra.core.tasks

import org.junit.Assert.assertEquals
import org.junit.Test

class BootKernelVersionTest {

    @Test
    fun `sublevel threshold splits kg5 and kg6`() {
        // 6.18.32 ≤ v < 6.18.65 → kg5；v ≥ 6.18.65 → kg6。
        assertEquals(
            "android17-6.18-kg5",
            BootKernelVersion.scanKmi("6.18.32-android17-6.18-8-g3f2a1b9c".toByteArray()),
        )
        assertEquals(
            "android17-6.18-kg5",
            BootKernelVersion.scanKmi("6.18.64-android17-6.18-8-g3f2a1b9c".toByteArray()),
        )
        assertEquals(
            "android17-6.18-kg6",
            BootKernelVersion.scanKmi("6.18.65-android17-6.18-8-g3f2a1b9c".toByteArray()),
        )
        assertEquals(
            "android17-6.18-kg6",
            BootKernelVersion.scanKmi("6.18.70-android17-6.18-8-g3f2a1b9c".toByteArray()),
        )
    }
}
