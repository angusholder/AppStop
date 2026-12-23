package com.github.angusholder.appstop

import java.time.DayOfWeek
import java.time.Duration
import java.time.ZonedDateTime
import kotlin.test.*

class ScheduleTest {
    private val sunday =
        Rule(days = 64, all = false, start = 1080, end = 480, apps = setOf("a", "b"))

    @Test
    fun overnightConflict() {
        val monday = Rule(days = 1, all = false, start = 450, end = 540, apps = setOf("b"))
        assertTrue(sunday.conflicts(monday))
        assertTrue(monday.conflicts(sunday))
        assertFalse(sunday.conflicts(monday.copy(start = 480)))
        assertFalse(sunday.conflicts(monday.copy(apps = setOf("c"))))
        assertFalse(sunday.conflicts(sunday))
        assertTrue(sunday.contains(DayOfWeek.SUNDAY, 1080))
        assertTrue(sunday.contains(DayOfWeek.MONDAY, 479))
        assertFalse(sunday.contains(DayOfWeek.MONDAY, 480))
    }

    @Test
    fun resetBoundaries() {
        val now = ZonedDateTime.parse("2026-12-20T21:15:00Z")
        assertTrue(sunday.isActive(now))
        fun minutes(rule: Rule): Long = Duration.between(now, rule.blockEnd(now)).toMinutes()
        assertEquals(45L, minutes(sunday))
        assertEquals(165L, minutes(sunday.copy(daily = true)))
        assertEquals(645L, minutes(sunday.copy(limit = 0)))
        assertEquals(5L, minutes(sunday.copy(end = 1280)))
        assertFalse(sunday.copy(enabled = false).isActive(now))
    }
}
