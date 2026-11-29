package com.menghua.app.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class SleepDayTest {

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance().apply {
            set(year, month - 1, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    @Test
    fun lateEveningAndAfterMidnightAreSameSleepDay() {
        val evening = at(2026, 11, 29, 21, 0)
        val midnight = at(2026, 11, 30, 0, 30)
        assertEquals(SleepDay.key(evening), SleepDay.key(midnight))
    }

    @Test
    fun sameEveningSessionsShareKey() {
        val first = at(2026, 11, 29, 21, 0)
        val second = at(2026, 11, 29, 23, 0)
        assertEquals(SleepDay.key(first), SleepDay.key(second))
    }

    @Test
    fun nextAfternoonStartsNewSleepDay() {
        val night = at(2026, 11, 29, 21, 0)
        val nextAfternoon = at(2026, 11, 30, 14, 0)
        assertEquals(false, SleepDay.key(night) == SleepDay.key(nextAfternoon))
    }
}
