package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState

object NapTimer : MinuteRule {
    override val id = "core:napTimer"

    override fun onMinute(s: PetState, ctx: RuleCtx): RuleResult =
        RuleResult.Continue(if (s.isBaby && s.napTimer > 0) s.copy(napTimer = s.napTimer - 1) else s)
}
