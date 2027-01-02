package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.Step

object Poop : SchedulerCheck {
    override val id = "core:poop"

    override fun check(s: PetState, ctx: RuleCtx): Step? {
        if (!s.isAwake || s.poopTimer > 0) return null
        val poops = minOf(ctx.globals.maxPoops, s.poops + 1)
        val next = s.copy(
            poops = poops,
            poopTimer = if (s.isBaby) ctx.globals.babyPoopInterval else ctx.globals.poopInterval,
            sickCounter = if (poops == ctx.globals.maxPoops && !s.sick) 0 else s.sickCounter,
        )
        return Step(next, listOf(ctx.event(EventName.Pooped, next)))
    }
}
