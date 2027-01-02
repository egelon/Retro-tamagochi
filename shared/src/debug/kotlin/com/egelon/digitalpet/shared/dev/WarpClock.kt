package com.egelon.digitalpet.shared.dev

import android.content.Context
import androidx.core.content.edit
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.shared.PetClock
import com.egelon.digitalpet.shared.SystemPetClock

class WarpClock(context: Context) : PetClock {
    private val store = context.getSharedPreferences("warp", Context.MODE_PRIVATE)

    @Volatile
    private var warp = Warp(
        store.getLong(SYSTEM, 0),
        store.getLong(WARPED, 0),
        store.getInt(SPEED, NORMAL),
    )

    val speed: Int get() = warp.speed

    override val isSystem: Boolean get() = warp.speed == NORMAL && warp.system == warp.warped

    override fun now(): Now = SystemPetClock.nowAt(warp.at(System.currentTimeMillis()))

    override fun systemTimeOf(epochMs: Long): Long = warp.system + (epochMs - warp.warped) / warp.speed

    override fun reset() = set(Warp(0, 0, NORMAL))

    fun run(speed: Int) {
        val system = System.currentTimeMillis()
        set(Warp(system, warp.at(system), speed))
    }

    fun skipTo(epochMs: Long) = set(Warp(System.currentTimeMillis(), epochMs, warp.speed))

    private fun set(next: Warp) {
        warp = next
        store.edit {
            putLong(SYSTEM, next.system)
            putLong(WARPED, next.warped)
            putInt(SPEED, next.speed)
        }
    }

    private class Warp(val system: Long, val warped: Long, val speed: Int) {
        fun at(systemMs: Long): Long = warped + (systemMs - system) * speed
    }

    companion object {
        const val NORMAL = 1
        val SPEEDS = listOf(NORMAL, 60, 600)
        private const val SYSTEM = "system"
        private const val WARPED = "warped"
        private const val SPEED = "speed"
    }
}
