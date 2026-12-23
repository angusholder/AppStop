package com.github.angusholder.appstop

import android.content.Context
import android.content.SharedPreferences
import java.time.*
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class Rule(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val apps: Set<String> = emptySet(),
    val days: Int = 127,
    val all: Boolean = true,
    val start: Int = 540,
    val end: Int = 1020,
    val daily: Boolean = false,
    val limit: Int = 15,
    val enabled: Boolean = true,
) {
    // Monday is bit zero. Overnight ranges use the weekday on which they start.
    private fun includesDay(day: DayOfWeek): Boolean {
        val mask = 1 shl (day.value - 1)
        return days and mask != 0
    }

    fun contains(day: DayOfWeek, minute: Int): Boolean {
        if (all) return includesDay(day)
        if (start < end) return includesDay(day) && minute in start until end
        val beforeMidnight = includesDay(day) && minute >= start
        val afterMidnight = includesDay(day.minus(1)) && minute < end
        return beforeMidnight || afterMidnight
    }

    fun conflicts(other: Rule): Boolean {
        if (id == other.id || apps.none { it in other.apps }) return false
        // Overlap can only begin at midnight or when one of the two ranges starts.
        val possibleStarts = listOf(0, start, other.start)
        return DayOfWeek.values().any { day ->
            possibleStarts.any { minute -> contains(day, minute) && other.contains(day, minute) }
        }
    }

    fun isActive(now: ZonedDateTime): Boolean {
        return enabled && contains(now.dayOfWeek, now.toLocalTime().toSecondOfDay() / 60)
    }

    fun rangeEnd(now: ZonedDateTime): ZonedDateTime {
        val today = now.toLocalDate()
        if (all) return today.plusDays(1).atStartOfDay(now.zone)
        val endTime = LocalTime.of(end / 60, end % 60)
        val endDate = if (now.toLocalTime() < endTime) today else today.plusDays(1)
        return ZonedDateTime.ofLocal(endDate.atTime(endTime), now.zone, now.offset)
    }

    fun blockEnd(now: ZonedDateTime): ZonedDateTime {
        val endOfRange = rangeEnd(now)
        if (limit == 0) return endOfRange
        val nextReset: ZonedDateTime =
            if (daily) {
                now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
            } else {
                now.truncatedTo(ChronoUnit.HOURS).plusHours(1)
            }
        return minOf(endOfRange, nextReset)
    }

    fun usageKey(now: ZonedDateTime, dailyPeriod: Boolean = daily): String {
        val date = "${now.year}-${now.dayOfYear}"
        return if (dailyPeriod) "${id}day$date" else "${id}hour$date-${now.hour}"
    }
}

fun time(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)

fun duration(milliseconds: Long): String {
    val seconds = (milliseconds.coerceAtLeast(0) + 999) / 1000
    val hours = if (seconds >= 3600) "${seconds / 3600}h " else ""
    return hours + "%dm%02d".format(seconds / 60 % 60, seconds % 60)
}

private val Context.store: SharedPreferences
    get() = getSharedPreferences("schedules", Context.MODE_PRIVATE)

internal val scheduleJson: Json = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
}

fun Context.loadSchedules(): List<Rule> {
    val encoded = store.getString("rules", null) ?: return emptyList()
    return scheduleJson.decodeFromString<List<Rule>>(encoded)
}

fun Context.saveSchedules(schedules: List<Rule>) {
    val encoded = scheduleJson.encodeToString(schedules)
    store.edit().putString("rules", encoded).apply()
}

fun Context.remainingMillis(rule: Rule, now: ZonedDateTime): Long {
    val usedMillis = Usage.read(this, rule.usageKey(now))
    return (Duration.ofMinutes(rule.limit.toLong()).toMillis() - usedMillis).coerceAtLeast(0)
}

// Activity and service access these counters on the main thread. Batch disk writes
// during uninterrupted usage and checkpoint immediately at a block or app switch.
object Usage {
    private val pending = mutableMapOf<String, Long>()
    private var lastFlush = 0L

    fun read(context: Context, key: String): Long = pending[key] ?: context.store.getLong(key, 0)

    fun add(context: Context, rule: Rule, now: ZonedDateTime, amount: Long) {
        for (daily in listOf(false, true)) {
            val key = rule.usageKey(now, daily)
            pending[key] = read(context, key) + amount
        }
        if (
            now.toInstant().toEpochMilli() - lastFlush >= 10000 ||
                context.remainingMillis(rule, now) == 0L
        )
            flush(context)
    }

    fun flush(context: Context) {
        if (pending.isEmpty()) return
        val edit = context.store.edit()
        // Only the current day and hour can affect future decisions.
        val now = ZonedDateTime.now()
        val keep: Set<String> =
            context
                .loadSchedules()
                .flatMap { rule ->
                    listOf(
                        rule.usageKey(now, dailyPeriod = true),
                        rule.usageKey(now, dailyPeriod = false),
                    )
                }
                .toSet()
        context.store.all.keys.filter { it != "rules" && it !in keep }.forEach { edit.remove(it) }
        pending.filterKeys { it in keep }.forEach { (key, value) -> edit.putLong(key, value) }
        edit.apply()
        pending.clear()
        lastFlush = System.currentTimeMillis()
    }
}
