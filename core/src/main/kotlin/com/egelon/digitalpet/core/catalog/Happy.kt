package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.careCallStart
import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.Step
import com.egelon.digitalpet.core.model.UNITS_PER_HEART

object Happy : SchedulerCheck {
    override val id = "core:happy"

    override fun check(s: PetState, ctx: RuleCtx): Step? {
        if (!s.isAwake || s.happyTimer > 0) return null
        val reloaded = s.copy(happyTimer = s.params.happyInterval)
        if (s.happy < UNITS_PER_HEART) {
            val calling = reloaded.copy(happy = 0, careCall = careCallStart(s, ctx))
            return Step(calling, listOf(ctx.event(EventName.Called, calling, reason = "happy")))
        }
        val drained = reloaded.copy(
            happy = s.happy - UNITS_PER_HEART,
            disciplineCountdown = maxOf(0, s.disciplineCountdown - 1),
        )
        return Step(drained, listOfNotNull(ctx.event(EventName.Called, drained, reason = "happy").takeIf { drained.happy == 0 }))
    }
}
