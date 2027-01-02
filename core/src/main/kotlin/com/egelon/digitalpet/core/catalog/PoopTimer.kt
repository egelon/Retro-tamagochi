package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState

object PoopTimer : MinuteRule {
    override val id = "core:poopTimer"

    override fun onMinute(s: PetState, ctx: RuleCtx): RuleResult =
        RuleResult.Continue(if (s.poopTimer > 0) s.copy(poopTimer = s.poopTimer - 1) else s)
}
