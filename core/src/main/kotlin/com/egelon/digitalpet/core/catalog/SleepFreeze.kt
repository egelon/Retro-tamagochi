package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState

object SleepFreeze : MinuteRule {
    override val id = "core:sleepFreeze"

    override fun onMinute(s: PetState, ctx: RuleCtx): RuleResult = when {
        !s.asleep -> RuleResult.Continue(s)
        s.isBaby -> RuleResult.Stop(s.copy(napLength = maxOf(0, s.napLength - 1)))
        else -> RuleResult.Stop(s.copy(lightsCounter = minOf(ctx.globals.lightsWindow, s.lightsCounter + 1)))
    }
}
