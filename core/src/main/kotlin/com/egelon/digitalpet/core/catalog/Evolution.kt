package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.become
import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.lang.Interpreter
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.core.model.Step

object Evolution : SchedulerCheck {
    override val id = "core:evolution"

    override fun check(s: PetState, ctx: RuleCtx): Step? {
        if (s.stage != Stage.EGG && !s.isAwake || s.evolutionTimer > 0) return null
        val pet = ctx.content.pet(s.species)
        if (pet.isFinal) return if (s.willLayEgg) null else Step(s.copy(willLayEgg = true))
        var current = s
        val target = pet.def.evolvesTo.first { row ->
            val outcome = row.condition?.let { Interpreter.test(it, current, ctx) }
            current = outcome?.state ?: current
            outcome?.value ?: true
        }
        val next = become(current, ctx.content.pet(target.to), ctx)
        val event = if (s.stage == Stage.EGG) EventName.Hatched else EventName.Evolved
        return Step(next, listOf(ctx.event(event, next, fromSpecies = s.species)))
    }
}
