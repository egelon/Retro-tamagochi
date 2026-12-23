package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Step

object Sickness : SchedulerCheck {
    override val id = "core:sickness"

    override fun check(s: PetState, ctx: RuleCtx): Step? {
        if (!s.isAwake || s.sick || s.sickCounter > 0) return null
        return Step(
            s.copy(sick = true, dosesLeft = s.params.medicineDoses, sicknessesThisStage = s.sicknessesThisStage + 1),
        )
    }
}
