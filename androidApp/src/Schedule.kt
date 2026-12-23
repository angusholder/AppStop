package com.github.angusholder.appstop

import android.content.Context
import java.util.Calendar
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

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
    fun contains(day: Int, minute: Int): Boolean {
        fun selected(d: Int) = days and (1 shl ((d + 7) % 7)) != 0
        return when {
            all -> selected(day)
            start < end -> selected(day) && minute in start until end
            else -> selected(day) && minute >= start || selected(day - 1) && minute < end
        }
    }

    fun conflicts(other: Rule) =
        id != other.id &&
            apps.any { it in other.apps } &&
            (0..6).any { d ->
                listOf(0, start, other.start).any { contains(d, it) && other.contains(d, it) }
            }

    fun active(c: Calendar) = enabled && contains((c[Calendar.DAY_OF_WEEK] + 5) % 7, c.minuteOfDay)

    fun boundary(c: Calendar, reset: Boolean): Long {
        val target = c.clone() as Calendar
        val until = if (all) 1440 else end
        if (until <= c.minuteOfDay) target.add(Calendar.DATE, 1)
        target.set(Calendar.HOUR_OF_DAY, until / 60)
        target.set(Calendar.MINUTE, until % 60)
        target.set(Calendar.SECOND, 0)
        target.set(Calendar.MILLISECOND, 0)
        if (!reset || limit == 0) return target.timeInMillis
        val next = c.clone() as Calendar
        next.set(Calendar.MILLISECOND, 0)
        next.set(Calendar.SECOND, 0)
        next.set(Calendar.MINUTE, 0)
        if (daily) next.set(Calendar.HOUR_OF_DAY, 0)
        next.add(if (daily) Calendar.DATE else Calendar.HOUR_OF_DAY, 1)
        return minOf(next.timeInMillis, target.timeInMillis)
    }

    fun json() =
        JSONObject()
            .put("id", id)
            .put("name", name)
            .put("apps", JSONArray(apps))
            .put("days", days)
            .put("all", all)
            .put("start", start)
            .put("end", end)
            .put("daily", daily)
            .put("limit", limit)
            .put("enabled", enabled)
}

val Calendar.minuteOfDay
    get() = get(Calendar.HOUR_OF_DAY) * 60 + get(Calendar.MINUTE)

fun time(m: Int) = "%02d:%02d".format(m / 60, m % 60)

fun duration(ms: Long): String {
    val s = (ms.coerceAtLeast(0) + 999) / 1000
    return (if (s >= 3600) "${s/3600}h " else "") + "%dm%02d".format(s / 60 % 60, s % 60)
}

val Context.store
    get() = getSharedPreferences("schedules", Context.MODE_PRIVATE)

fun Context.rules(): List<Rule> {
    val data = JSONArray(store.getString("rules", "[]"))
    return List(data.length()) { i ->
        with(data.getJSONObject(i)) {
            val list = getJSONArray("apps")
            Rule(
                getString("id"),
                getString("name"),
                List(list.length()) { list.getString(it) }.toSet(),
                getInt("days"),
                getBoolean("all"),
                getInt("start"),
                getInt("end"),
                getBoolean("daily"),
                getInt("limit"),
                getBoolean("enabled"),
            )
        }
    }
}

// Keep both periods so switching modes never grants back time already spent.
fun Context.key(rule: Rule, c: Calendar, daily: Boolean = rule.daily) =
    rule.id +
        (if (daily) "day" else "hour") +
        c[Calendar.YEAR] +
        "-" +
        c[Calendar.DAY_OF_YEAR] +
        (if (daily) "" else "-" + c[Calendar.HOUR_OF_DAY])

fun Context.remaining(rule: Rule, c: Calendar) =
    (rule.limit * 60000L - Usage.read(this, key(rule, c))).coerceAtLeast(0)

// Activity and service access these counters on the main thread. Batch disk writes
// during uninterrupted usage and checkpoint immediately at a block or app switch.
object Usage {
    private val pending = mutableMapOf<String, Long>()
    private var lastFlush = 0L

    fun read(ctx: Context, key: String) = pending[key] ?: ctx.store.getLong(key, 0)

    fun add(ctx: Context, rule: Rule, c: Calendar, amount: Long) {
        for (daily in listOf(false, true)) {
            val key = ctx.key(rule, c, daily)
            pending[key] = read(ctx, key) + amount
        }
        if (c.timeInMillis - lastFlush >= 10000 || ctx.remaining(rule, c) == 0L) flush(ctx)
    }

    fun flush(ctx: Context) {
        if (pending.isEmpty()) return
        val edit = ctx.store.edit()
        // Only the current day and hour can affect future decisions.
        val now = Calendar.getInstance()
        val keep =
            ctx.rules().flatMap { listOf(ctx.key(it, now, true), ctx.key(it, now, false)) }.toSet()
        ctx.store.all.keys.filter { it != "rules" && it !in keep }.forEach { edit.remove(it) }
        pending.filterKeys { it in keep }.forEach { (key, value) -> edit.putLong(key, value) }
        edit.apply()
        pending.clear()
        lastFlush = System.currentTimeMillis()
    }
}
