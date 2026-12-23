package com.fondos.app.data

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class PauseTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    private fun check(settings: RotationSettings, from: String, expected: String) =
        assertEquals(at(expected), settings.skipPause(at(from), zone))

    private val night = RotationSettings(pauseEnabled = true, pauseStart = 23 * 60, pauseEnd = 7 * 60)
    private val work = RotationSettings(pauseEnabled = true, pauseStart = 9 * 60, pauseEnd = 14 * 60 + 30)

    @Test
    fun crossingMidnight() {
        check(night, "2026-12-19T22:59:59", "2026-12-19T22:59:59")
        check(night, "2026-12-19T23:00:00", "2026-12-20T07:00:00")
        check(night, "2026-12-20T00:10:00", "2026-12-20T07:00:00")
        check(night, "2026-12-20T07:00:00", "2026-12-20T07:00:00")
        check(night, "2026-12-31T23:30:00", "2027-01-01T07:00:00")
    }

    @Test
    fun sameDay() {
        check(work, "2026-12-19T08:59:00", "2026-12-19T08:59:00")
        check(work, "2026-12-19T09:00:00", "2026-12-19T14:30:00")
        check(work, "2026-12-19T14:30:00", "2026-12-19T14:30:00")
    }

    @Test
    fun disabledOrEmpty() {
        check(night.copy(pauseEnabled = false), "2026-12-19T23:30:00", "2026-12-19T23:30:00")
        check(night.copy(pauseEnd = 23 * 60), "2026-12-19T23:30:00", "2026-12-19T23:30:00")
    }

    @Test
    fun daylightSavingChange() {
        check(night, "2026-03-28T23:30:00", "2026-03-29T07:00:00")
        check(night, "2026-10-24T23:30:00", "2026-10-25T07:00:00")
    }
}
