package com.egelon.digitalpet.mobile

import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.shared.PetClock

object NoonClock : PetClock {
    private const val NOON = 1_800_014_400_000

    override val isSystem = true

    override fun now() = Now(NOON, 0)

    override fun systemTimeOf(epochMs: Long): Long = System.currentTimeMillis() + epochMs - NOON

    override fun reset() = Unit
}
