package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Step

object LightsActivity : CodeActivity {
    override val id = "classic:lights"

    override fun perform(s: PetState, ctx: RuleCtx): Step = Step(s.copy(lightsOn = !s.lightsOn, wokenFor = if (s.lightsOn) 0 else s.wokenFor))
}
