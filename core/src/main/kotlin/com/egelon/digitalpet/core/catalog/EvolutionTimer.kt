package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState

object EvolutionTimer : MinuteRule {
    override val id = "core:evolutionTimer"

    override fun onMinute(s: PetState, ctx: RuleCtx): RuleResult =
        RuleResult.Continue(if (s.evolutionTimer > 0) s.copy(evolutionTimer = s.evolutionTimer - 1) else s)
}
