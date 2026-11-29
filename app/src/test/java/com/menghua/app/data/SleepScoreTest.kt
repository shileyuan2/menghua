package com.menghua.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepScoreTest {

    private fun night(startedAt: Long): NightSession = NightSession(
        id = 1,
        startedAt = startedAt,
        endedAt = startedAt + 8 * 3600_000,
        durationMs = 8 * 3600_000,
        score = 80,
        durationScore = 80,
        qualityScore = 80,
        regularityScore = 80,
        dreamCount = 0,
        snoreMinutes = 0,
        coughCount = 0,
        bruxismMinutes = 0,
        noiseMinutes = 0,
        timeline = ""
    )

    @Test
    fun fullNightWithNoInterferenceScoresHigh() {
        val result = SleepScore.compute(
            durationMs = 8 * 3600_000,
            interferenceMs = 0,
            startedAt = 0,
            previous = emptyList()
        )
        assertEquals(100, result.durationScore)
        assertEquals(100, result.qualityScore)
        assertEquals(80, result.regularityScore)
        assertEquals(96, result.score)
    }

    @Test
    fun shortNoisyNightScoresLower() {
        val result = SleepScore.compute(
            durationMs = 4 * 3600_000,
            interferenceMs = 45 * 60_000,
            startedAt = 0,
            previous = emptyList()
        )
        assertTrue(result.durationScore in 50..55)
        assertTrue(result.qualityScore < 100)
        assertTrue(result.score < 80)
    }

    @Test
    fun irregularBedtimeLowersRegularity() {
        val previous = listOf(night(22 * 3600_000L), night(22 * 3600_000L), night(22 * 3600_000L))
        val result = SleepScore.compute(
            durationMs = 8 * 3600_000,
            interferenceMs = 0,
            startedAt = 26 * 3600_000L,
            previous = previous
        )
        assertTrue(result.regularityScore < 40)
    }
}
