package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.METER_FULL
import com.egelon.digitalpet.core.model.Step

object DisciplineActivity : CodeActivity {
    override val id = "classic:discipline"

    override fun perform(s: PetState, ctx: RuleCtx): Step {
        if (!s.isMisbehaving) return Step(s)
        return Step(s.copy(disciplineCall = 0, discipline = minOf(METER_FULL, s.discipline + ctx.globals.disciplineStep)))
    }
}
