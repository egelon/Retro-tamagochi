package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState

object CallWindows : MinuteRule {
    override val id = "core:callWindows"

    override fun onMinute(s: PetState, ctx: RuleCtx): RuleResult {
        if (s.careCall == 0 && s.disciplineCall == 0 || !ctx.isActive(s)) return RuleResult.Continue(s)
        return RuleResult.Continue(
            s.copy(
                careCall = advance(s.careCall, ctx.globals.careCallWindow),
                disciplineCall = advance(s.disciplineCall, ctx.globals.disciplineCallWindow),
            ),
        )
    }

    private fun advance(call: Int, window: Int) = if (call == 0) 0 else minOf(window + 1, call + 1)
}
