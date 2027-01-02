package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.METER_FULL
import com.egelon.digitalpet.core.model.Step

object Discipline : SchedulerCheck {
    override val id = "core:discipline"
    private const val GATE_SIZE = METER_FULL + 1

    override fun check(s: PetState, ctx: RuleCtx): Step? {
        if (!s.isAwake || s.disciplineCountdown > 0) return null
        val gate = s.discipline + s.disciplineGate + 1
        val next = s.copy(disciplineCountdown = s.params.disciplineCountdown, disciplineGate = gate % GATE_SIZE)
        if (gate > METER_FULL || s.isBaby) return Step(next)
        val calling = next.copy(disciplineCall = 1)
        return Step(calling, listOf(ctx.event(EventName.Called, calling, reason = "discipline")))
    }
}
