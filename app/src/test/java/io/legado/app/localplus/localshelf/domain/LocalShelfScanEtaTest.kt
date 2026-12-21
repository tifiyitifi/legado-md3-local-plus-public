package io.legado.app.localplus.localshelf.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalShelfScanEtaTest {

    @Test
    fun noEstimateBeforeEnoughSamples() {
        assertNull(
            LocalShelfScanEta.remainingMillis(
                scannedDirs = LocalShelfScanEta.MIN_SAMPLES - 1,
                totalDirs = 100,
                startedAt = 1_000,
                now = 61_000,
            )
        )
    }

    @Test
    fun noEstimateWhenAlreadyDoneOrOvershooting() {
        assertNull(LocalShelfScanEta.remainingMillis(30, 30, 1_000, 31_000))
        assertNull(LocalShelfScanEta.remainingMillis(30, 20, 1_000, 31_000))
    }

    @Test
    fun noEstimateForUnknownOrInvalidClock() {
        assertNull(LocalShelfScanEta.remainingMillis(30, 100, 0, 31_000))
        assertNull(LocalShelfScanEta.remainingMillis(30, 100, 10_000, 5_000))
    }

    @Test
    fun extrapolatesLinearlyFromTheAverageDirectoryCost() {
        // 25 个目录用了 25 秒 -> 每个 1 秒；还剩 25 个 -> 约 25 秒。
        assertEquals(
            25_000L,
            LocalShelfScanEta.remainingMillis(
                scannedDirs = 25,
                totalDirs = 50,
                startedAt = 1_000,
                now = 26_000,
            ),
        )
    }
}
