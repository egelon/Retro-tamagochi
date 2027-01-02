package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Stage

object Egg : MinuteRule {
    override val id = "core:egg"

    override fun onMinute(s: PetState, ctx: RuleCtx): RuleResult =
        when {
            s.stage != Stage.EGG -> RuleResult.Continue(s)
            ctx.isActive(s) -> RuleResult.Stop(s.copy(evolutionTimer = maxOf(0, s.evolutionTimer - 1)))
            else -> RuleResult.Stop(s)
        }
}
