package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Stage

object Dead : MinuteRule {
    override val id = "core:dead"

    override fun onMinute(s: PetState, ctx: RuleCtx): RuleResult =
        if (s.stage == Stage.DEAD) RuleResult.Stop(s) else RuleResult.Continue(s)
}
