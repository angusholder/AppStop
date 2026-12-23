package com.github.angusholder.appstop

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

// Keep existing schedules readable. Only the storage format uses minutes and a weekday bitmask.
internal object TimeMinutesSerializer : KSerializer<LocalTime> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("MinutesSinceMidnight", PrimitiveKind.INT)

    override fun serialize(encoder: Encoder, value: LocalTime) {
        encoder.encodeInt(value.hour * 60 + value.minute)
    }

    override fun deserialize(decoder: Decoder): LocalTime {
        val minutes = decoder.decodeInt()
        return LocalTime.of(minutes / 60, minutes % 60)
    }
}

internal object DurationMinutesSerializer : KSerializer<Duration> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("LimitMinutes", PrimitiveKind.LONG)

    override fun serialize(encoder: Encoder, value: Duration) {
        encoder.encodeLong(value.toMinutes())
    }

    override fun deserialize(decoder: Decoder): Duration = Duration.ofMinutes(decoder.decodeLong())
}

internal object WeekdaysSerializer : KSerializer<Set<DayOfWeek>> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("WeekdayMask", PrimitiveKind.INT)

    private val DayOfWeek.bit: Int
        get() = 1 shl (value - 1)

    override fun serialize(encoder: Encoder, value: Set<DayOfWeek>) {
        encoder.encodeInt(value.sumOf { it.bit })
    }

    override fun deserialize(decoder: Decoder): Set<DayOfWeek> {
        val mask = decoder.decodeInt()
        return DayOfWeek.values().filterTo(mutableSetOf()) { mask and it.bit != 0 }
    }
}
