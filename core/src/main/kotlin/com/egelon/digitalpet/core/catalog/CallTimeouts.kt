package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.engine.withCareMistake
import com.egelon.digitalpet.core.model.METER_FULL
import com.egelon.digitalpet.core.model.Step

object CallTimeouts : SchedulerCheck {
    override val id = "core:callTimeouts"

    override fun check(s: PetState, ctx: RuleCtx): Step? {
        if (!s.isAwake) return null
        if (s.careCall > ctx.globals.careCallWindow) {
            val cleared = s.copy(careCall = 0)
            return Step(if (s.isBaby) cleared else withCareMistake(cleared, ctx))
        }
        if (s.disciplineCall > ctx.globals.disciplineCallWindow) {
            return Step(s.copy(disciplineCall = 0, disciplineMistakes = minOf(METER_FULL, s.disciplineMistakes + 1)))
        }
        return null
    }
}
