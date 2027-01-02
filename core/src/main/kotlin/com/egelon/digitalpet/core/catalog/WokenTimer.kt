package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState

object WokenTimer : MinuteRule {
    override val id = "core:wokenTimer"

    override fun onMinute(s: PetState, ctx: RuleCtx): RuleResult =
        RuleResult.Continue(if (s.isWoken) s.copy(wokenFor = s.wokenFor - 1) else s)
}
