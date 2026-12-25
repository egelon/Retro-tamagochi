package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState

object Neglect : MinuteRule {
    override val id = "core:neglect"

    override fun onMinute(s: PetState, ctx: RuleCtx): RuleResult = RuleResult.Continue(
        when {
            s.hunger == 0 || s.happy == 0 -> s.copy(neglect = minOf(ctx.globals.neglectLimit, s.neglect + 1))
            s.neglect != 0 -> s.copy(neglect = 0)
            else -> s
        },
    )
}
