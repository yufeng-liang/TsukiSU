package com.sukisu.ultra.ui.screen.install

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 离页 flush 判定：只有开启且 root 可用，并把尚未成功落盘的脏值写出。 */
@OptIn(ExperimentalCoroutinesApi::class)
class InstallSpoofFlushTest {

    @Test
    fun disabledOrNoRootNeverFlushes() {
        assertEquals(
            null to null,
            spoofFlushValues(
                spoofEnabled = false,
                rootAvailable = true,
                releaseDirty = true,
                versionDirty = true,
                release = "16",
                version = "2026",
            ),
        )
        assertEquals(
            null to null,
            spoofFlushValues(
                spoofEnabled = true,
                rootAvailable = false,
                releaseDirty = true,
                versionDirty = true,
                release = "16",
                version = "2026",
            ),
        )
    }

    @Test
    fun onlyDirtyFieldsAreFlushedAndBlankMapsToDefault() {
        assertEquals(
            "default" to "2026",
            spoofFlushValues(true, true, true, true, "  ", "2026"),
        )
        assertEquals(
            null to "2026",
            spoofFlushValues(true, true, false, true, "16", "2026"),
        )
        assertEquals(
            null to null,
            spoofFlushValues(true, true, false, false, "16", "2026"),
        )
    }

    @Test
    fun onDisposeFlushWiresDirtyValuesThroughMutexAndSavesBoth() = runTest {
        val saved = mutableListOf<Pair<String, String>>()
        val mutex = Mutex()

        val job = flushSpoofOnDispose(
            spoofEnabled = true,
            rootAvailable = true,
            releaseDirty = true,
            versionDirty = true,
            release = "  ",
            version = "2026",
            scope = this,
            mutex = mutex,
            saveRelease = { saved += "release" to it },
            saveVersion = { saved += "version" to it },
        )

        assertNotNull(job)
        advanceUntilIdle()
        assertEquals(listOf("release" to "default", "version" to "2026"), saved)
    }

    @Test
    fun onDisposeFlushDoesNothingWhenCleanOrNotEligible() = runTest {
        val saved = mutableListOf<Pair<String, String>>()
        val mutex = Mutex()

        val cleanJob = flushSpoofOnDispose(
            spoofEnabled = true,
            rootAvailable = true,
            releaseDirty = false,
            versionDirty = false,
            release = "16",
            version = "2026",
            scope = this,
            mutex = mutex,
            saveRelease = { saved += "release" to it },
            saveVersion = { saved += "version" to it },
        )
        val noRootJob = flushSpoofOnDispose(
            spoofEnabled = true,
            rootAvailable = false,
            releaseDirty = true,
            versionDirty = true,
            release = "16",
            version = "2026",
            scope = this,
            mutex = mutex,
            saveRelease = { saved += "release" to it },
            saveVersion = { saved += "version" to it },
        )

        advanceUntilIdle()
        assertNull(cleanJob)
        assertNull(noRootJob)
        assertEquals(emptyList<Pair<String, String>>(), saved)
    }

    @Test
    fun onDisposeFlushStillSavesVersionWhenReleaseSaveThrows() = runTest {
        val saved = mutableListOf<Pair<String, String>>()
        val job = flushSpoofOnDispose(
            spoofEnabled = true,
            rootAvailable = true,
            releaseDirty = true,
            versionDirty = true,
            release = "16",
            version = "2026",
            scope = this,
            mutex = Mutex(),
            saveRelease = { saved += ("release" to it); throw IllegalStateException("root unavailable") },
            saveVersion = { saved += "version" to it },
        )

        assertNotNull(job)
        advanceUntilIdle()
        assertEquals(listOf("release" to "16", "version" to "2026"), saved)
    }
}