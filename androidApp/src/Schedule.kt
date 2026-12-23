package com.github.angusholder.appstop

import android.content.Context
import android.content.SharedPreferences
import java.time.*
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class Rule(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val apps: Set<String> = emptySet(),
    @Serializable(with = WeekdaysSerializer::class)
    val days: Set<DayOfWeek> = DayOfWeek.entries.toSet(),
    val all: Boolean = true,
    @Serializable(with = TimeMinutesSerializer::class) val start: LocalTime = LocalTime.of(9, 0),
    @Serializable(with = TimeMinutesSerializer::class) val end: LocalTime = LocalTime.of(17, 0),
    val daily: Boolean = false,
    @Serializable(with = DurationMinutesSerializer::class)
    val limit: Duration = Duration.ofMinutes(15),
    val enabled: Boolean = true,
) {
    fun contains(day: DayOfWeek, time: LocalTime): Boolean {
        if (all) return day in days
        if (start < end) return day in days && time >= start && time < end
        // An overnight range belongs to the weekday on which it started.
        val beforeMidnight = day in days && time >= start
        val afterMidnight = day.minus(1) in days && time < end
        return beforeMidnight || afterMidnight
    }

    fun conflicts(other: Rule): Boolean {
        if (id == other.id || apps.none { it in other.apps }) return false
        // Overlap can only begin at midnight or when one of the two ranges starts.
        val possibleStarts = listOf(LocalTime.MIDNIGHT, start, other.start)
        return DayOfWeek.entries.any { day ->
            possibleStarts.any { time -> contains(day, time) && other.contains(day, time) }
        }
    }

    fun isActive(now: ZonedDateTime): Boolean {
        return enabled && contains(now.dayOfWeek, now.toLocalTime())
    }

    fun rangeEnd(now: ZonedDateTime): ZonedDateTime {
        val today = now.toLocalDate()
        if (all) return today.plusDays(1).atStartOfDay(now.zone)
        val endDate = if (now.toLocalTime() < end) today else today.plusDays(1)
        return ZonedDateTime.ofLocal(endDate.atTime(end), now.zone, now.offset)
    }

    fun blockEnd(now: ZonedDateTime): ZonedDateTime {
        val endOfRange = rangeEnd(now)
        if (limit.isZero) return endOfRange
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

fun Duration.countdownSeconds(): Long {
    if (isNegative) return 0
    return if (nano == 0) seconds else seconds + 1
}

fun Duration.formatCountdown(): String {
    val seconds = countdownSeconds()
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

fun Context.remainingTime(rule: Rule, now: ZonedDateTime): Duration {
    val used = Usage.read(this, rule.usageKey(now))
    return (rule.limit - used).coerceAtLeast(Duration.ZERO)
}

// Activity and service access these counters on the main thread. Batch disk writes
// during uninterrupted usage and checkpoint immediately at a block or app switch.
object Usage {
    private val pending = mutableMapOf<String, Duration>()
    private val flushInterval = Duration.ofSeconds(10)
    private var lastFlush: Instant = Instant.EPOCH

    fun read(context: Context, key: String): Duration =
        pending[key] ?: Duration.ofMillis(context.store.getLong(key, 0))

    fun add(context: Context, rule: Rule, now: ZonedDateTime, amount: Duration) {
        for (daily in listOf(false, true)) {
            val key = rule.usageKey(now, daily)
            pending[key] = read(context, key) + amount
        }
        val sinceLastFlush = Duration.between(lastFlush, now.toInstant())
        if (sinceLastFlush >= flushInterval || context.remainingTime(rule, now).isZero) {
            flush(context)
        }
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
        pending
            .filterKeys { it in keep }
            .forEach { (key, value) -> edit.putLong(key, value.toMillis()) }
        edit.apply()
        pending.clear()
        lastFlush = now.toInstant()
    }
}
