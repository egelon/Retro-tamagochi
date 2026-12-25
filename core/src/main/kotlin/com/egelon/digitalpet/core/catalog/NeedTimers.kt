package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState

object NeedTimers : MinuteRule {
    override val id = "core:needTimers"

    override fun onMinute(s: PetState, ctx: RuleCtx): RuleResult = RuleResult.Continue(
        s.copy(hungerTimer = maxOf(0, s.hungerTimer - 1), happyTimer = maxOf(0, s.happyTimer - 1)),
    )
}
