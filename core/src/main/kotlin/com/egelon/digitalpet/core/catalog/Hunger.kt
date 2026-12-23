package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.careCallStart
import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.Step
import com.egelon.digitalpet.core.model.UNITS_PER_HEART

object Hunger : SchedulerCheck {
    override val id = "core:hunger"

    override fun check(s: PetState, ctx: RuleCtx): Step? {
        if (!s.isAwake || s.hungerTimer > 0) return null
        val reloaded = s.copy(hungerTimer = s.params.hungerInterval)
        if (s.hunger < UNITS_PER_HEART) {
            val calling = reloaded.copy(hunger = 0, careCall = careCallStart(s, ctx))
            return Step(calling, listOf(ctx.event(EventName.Called, calling, reason = "hunger")))
        }
        return Step(
            reloaded.copy(
                hunger = s.hunger - UNITS_PER_HEART,
                disciplineCountdown = maxOf(0, s.disciplineCountdown - 1),
            ),
        )
    }
}
