package com.github.angusholder.appstop

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlin.test.*

class ScheduleTest {
    private val sunday =
        Rule(
            days = setOf(DayOfWeek.SUNDAY),
            all = false,
            start = LocalTime.of(18, 0),
            end = LocalTime.of(8, 0),
            apps = setOf("a", "b"),
        )

    @Test
    fun overnightConflict() {
        val monday =
            Rule(
                days = setOf(DayOfWeek.MONDAY),
                all = false,
                start = LocalTime.of(7, 30),
                end = LocalTime.of(9, 0),
                apps = setOf("b"),
            )
        assertTrue(sunday.conflicts(monday))
        assertTrue(monday.conflicts(sunday))
        assertFalse(sunday.conflicts(monday.copy(start = LocalTime.of(8, 0))))
        assertFalse(sunday.conflicts(monday.copy(apps = setOf("c"))))
        assertFalse(sunday.conflicts(sunday))
        assertTrue(sunday.contains(DayOfWeek.SUNDAY, LocalTime.of(18, 0)))
        assertTrue(sunday.contains(DayOfWeek.MONDAY, LocalTime.of(7, 59)))
        assertFalse(sunday.contains(DayOfWeek.MONDAY, LocalTime.of(8, 0)))
    }

    @Test
    fun resetBoundaries() {
        val now = ZonedDateTime.parse("2026-12-20T21:15:00Z")
        assertTrue(sunday.isActive(now))
        fun minutes(rule: Rule): Long = Duration.between(now, rule.blockEnd(now)).toMinutes()
        assertEquals(45L, minutes(sunday))
        assertEquals(165L, minutes(sunday.copy(daily = true)))
        assertEquals(645L, minutes(sunday.copy(limit = Duration.ZERO)))
        assertEquals(5L, minutes(sunday.copy(end = LocalTime.of(21, 20))))
        assertFalse(sunday.copy(enabled = false).isActive(now))
    }
}
