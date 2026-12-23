package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState

object StrokeCooldown : MinuteRule {
    override val id = "classic:strokeCooldown"
    private const val VARIABLE = "strokeCooldown"

    override fun onMinute(s: PetState, ctx: RuleCtx): RuleResult {
        val left = s.vars[VARIABLE] ?: 0
        return RuleResult.Continue(if (left > 0) s.copy(vars = s.vars + (VARIABLE to left - 1)) else s)
    }
}
