package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Step

object ClearCallIfMetersFilled : CustomEffect {
    override val id = "classic:clearCallIfMetersFilled"

    override fun apply(s: PetState, ctx: RuleCtx): Step =
        Step(if (s.hunger > 0 && s.happy > 0) s.copy(careCall = 0) else s)
}
