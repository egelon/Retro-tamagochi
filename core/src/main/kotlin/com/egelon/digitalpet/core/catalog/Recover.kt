package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Step

object Recover : CustomEffect {
    override val id = "classic:recover"

    override fun apply(s: PetState, ctx: RuleCtx): Step =
        Step(s.copy(sick = false, dosesLeft = 0, sickCounter = s.params.sicknessTime))
}
