package com.egelon.digitalpet.core.engine

import com.egelon.digitalpet.core.catalog.Catalog
import com.egelon.digitalpet.core.catalog.MinuteRule
import com.egelon.digitalpet.core.catalog.RuleResult
import com.egelon.digitalpet.core.catalog.SchedulerCheck
import com.egelon.digitalpet.core.content.RulesetDef
import com.egelon.digitalpet.core.model.PetEvent
import com.egelon.digitalpet.core.model.PetState

class RulesetRunner(ruleset: RulesetDef, catalog: Catalog) {
    private val minuteRules: List<MinuteRule> = ruleset.minuteRules.map(catalog::minuteRule)
    private val schedulerChecks: List<SchedulerCheck> = ruleset.schedulerChecks.map(catalog::schedulerCheck)

    fun minute(state: PetState, ctx: RuleCtx, events: MutableList<PetEvent>): PetState {
        var current = state
        for (rule in minuteRules) {
            val result = rule.onMinute(current, ctx)
            current = result.state
            if (result is RuleResult.Stop) break
        }
        return settle(current, ctx, events)
    }

    fun settle(state: PetState, ctx: RuleCtx, events: MutableList<PetEvent>): PetState {
        var current = state
        repeat(MAX_PASSES) {
            val step = schedulerChecks.firstNotNullOfOrNull { it.check(current, ctx) } ?: return current
            current = step.state
            events += step.events
        }
        error("the scheduler of ${ctx.ruleset.id} does not settle")
    }

    private companion object {
        const val MAX_PASSES = 100
    }
}
