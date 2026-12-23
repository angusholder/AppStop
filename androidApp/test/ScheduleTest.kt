package com.github.angusholder.appstop

import java.util.Calendar
import java.util.GregorianCalendar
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
        assertTrue(sunday.contains(6, 1080))
        assertTrue(sunday.contains(0, 479))
        assertFalse(sunday.contains(0, 480))
    }

    @Test
    fun resetBoundaries() {
        val now = GregorianCalendar(2026, Calendar.DECEMBER, 20, 21, 15)
        assertTrue(sunday.active(now))
        fun minutes(rule: Rule) = (rule.boundary(now, true) - now.timeInMillis) / 60000
        assertEquals(45L, minutes(sunday))
        assertEquals(165L, minutes(sunday.copy(daily = true)))
        assertEquals(645L, minutes(sunday.copy(limit = 0)))
        assertEquals(5L, minutes(sunday.copy(end = 1280)))
        assertFalse(sunday.copy(enabled = false).active(now))
    }
}
