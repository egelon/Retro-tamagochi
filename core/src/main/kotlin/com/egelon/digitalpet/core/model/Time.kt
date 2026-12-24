package com.egelon.digitalpet.core.model

import kotlinx.serialization.Serializable

const val MINUTE_MS = 60_000L
const val HOUR_MS = 60 * MINUTE_MS
const val DAY_MS = 24 * HOUR_MS

@Serializable
data class Now(val epochMs: Long, val utcOffsetMinutes: Int) {
    val minuteEpochMs: Long get() = floorToMinute(epochMs)
}

fun floorToMinute(epochMs: Long): Long = Math.floorDiv(epochMs, MINUTE_MS) * MINUTE_MS

fun minuteOfDay(epochMs: Long, utcOffsetMinutes: Int): Int =
    Math.floorMod(Math.floorDiv(epochMs, MINUTE_MS) + utcOffsetMinutes, 24L * 60L).toInt()

fun localDay(epochMs: Long, utcOffsetMinutes: Int): Long =
    Math.floorDiv(Math.floorDiv(epochMs, MINUTE_MS) + utcOffsetMinutes, 24L * 60L)

fun hourOfDay(epochMs: Long, utcOffsetMinutes: Int): Int = minuteOfDay(epochMs, utcOffsetMinutes) / 60
