package com.egelon.digitalpet.shared

import com.egelon.digitalpet.core.model.MINUTE_MS
import com.egelon.digitalpet.core.model.Now
import java.util.TimeZone

interface PetClock {
    val isSystem: Boolean

    fun now(): Now

    fun systemTimeOf(epochMs: Long): Long

    fun reset()

    fun untilNextMinute(): Long {
        val now = now()
        return systemTimeOf(now.minuteEpochMs + MINUTE_MS) - System.currentTimeMillis()
    }
}

object SystemPetClock : PetClock {
    override val isSystem = true

    override fun now(): Now = nowAt(System.currentTimeMillis())

    override fun systemTimeOf(epochMs: Long): Long = epochMs

    override fun reset() = Unit

    fun nowAt(epochMs: Long): Now = Now(epochMs, TimeZone.getDefault().getOffset(epochMs) / MINUTE_MS.toInt())
}
