package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState

object SickCounter : MinuteRule {
    override val id = "core:sickCounter"

    override fun onMinute(s: PetState, ctx: RuleCtx): RuleResult = RuleResult.Continue(
        s.copy(
            sickCounter = if (s.sick) {
                minOf(ctx.globals.untreatedSicknessLimit, s.sickCounter + 1)
            } else {
                maxOf(0, s.sickCounter - 1)
            },
        ),
    )
}
