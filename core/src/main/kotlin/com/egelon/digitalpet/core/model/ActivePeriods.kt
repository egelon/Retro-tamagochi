package com.egelon.digitalpet.core.model

import kotlinx.serialization.Serializable

const val MINUTES_PER_DAY = 24 * 60

@Serializable
enum class DayKind { WEEKDAYS, WEEKEND }

@Serializable
data class ActivePeriod(val from: Int, val to: Int) {
    val length: Int get() = Math.floorMod(to - from, MINUTES_PER_DAY)
    val isAllowed: Boolean get() = from in DAY && to in DAY && length in SHORTEST..LONGEST

    fun startingAt(minute: Int): ActivePeriod = lasting(minute, length)

    fun lengthenedBy(minutes: Int): ActivePeriod = lasting(from, length + minutes)

    companion object {
        const val SHORTEST = 8 * 60
        const val LONGEST = 18 * 60
        const val STEP = 30
        val DEFAULT = ActivePeriod(9 * 60, 22 * 60 + 30)
        private val DAY = 0 until MINUTES_PER_DAY

        private fun lasting(from: Int, length: Int): ActivePeriod {
            val start = Math.floorMod(from, MINUTES_PER_DAY)
            return ActivePeriod(start, (start + length.coerceIn(SHORTEST, LONGEST)) % MINUTES_PER_DAY)
        }
    }
}

@Serializable
data class ActivePeriods(
    val weekdays: ActivePeriod = ActivePeriod.DEFAULT,
    val weekend: ActivePeriod = ActivePeriod.DEFAULT,
) {
    operator fun get(days: DayKind): ActivePeriod = when (days) {
        DayKind.WEEKDAYS -> weekdays
        DayKind.WEEKEND -> weekend
    }

    fun with(days: DayKind, period: ActivePeriod): ActivePeriods = when (days) {
        DayKind.WEEKDAYS -> copy(weekdays = period)
        DayKind.WEEKEND -> copy(weekend = period)
    }

    fun on(now: Now): ActivePeriod = get(kindOf(localDay(now.epochMs, now.utcOffsetMinutes)))

    fun contains(now: Now, wakesLater: Int = 0, sleepsEarlier: Int = 0): Boolean {
        val minute = localMinute(now)
        return around(minute).any { minute >= it.first + wakesLater && minute < it.last + 1 - sleepsEarlier }
    }

    fun endAfter(now: Now): Long? {
        val start = localMinute(now)
        if (around(start).none { start in it }) return null
        var end = start
        repeat(MAX_JOINED) {
            end = around(end).filter { end in it }.maxOfOrNull { it.last + 1 } ?: return@repeat
        }
        return now.minuteEpochMs + (end - start) * MINUTE_MS
    }

    private fun around(minute: Long): List<LongRange> {
        val today = Math.floorDiv(minute, MINUTES_PER_DAY.toLong())
        return listOf(today - 1, today).map { day ->
            val period = get(kindOf(day))
            val start = day * MINUTES_PER_DAY + period.from
            start until start + period.length
        }
    }

    private fun localMinute(now: Now): Long = Math.floorDiv(now.epochMs, MINUTE_MS) + now.utcOffsetMinutes

    private companion object {
        const val MAX_JOINED = 7
        const val DAYS_PER_WEEK = 7L
        const val MONDAY_BEFORE_EPOCH = 3
        const val SATURDAY = 5

        fun kindOf(day: Long): DayKind =
            if (Math.floorMod(day + MONDAY_BEFORE_EPOCH, DAYS_PER_WEEK) >= SATURDAY) DayKind.WEEKEND else DayKind.WEEKDAYS
    }
}
