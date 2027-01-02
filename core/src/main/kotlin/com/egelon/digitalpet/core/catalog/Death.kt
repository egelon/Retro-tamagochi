package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.core.model.Step

object Death : SchedulerCheck {
    override val id = "core:death"

    override fun check(s: PetState, ctx: RuleCtx): Step? {
        if (!s.isAwake || !isDue(s, ctx)) return null
        val dead = s.copy(stage = Stage.DEAD, laidEgg = s.willLayEgg)
        return Step(
            dead,
            listOfNotNull(
                ctx.event(EventName.LaidEgg, dead).takeIf { s.willLayEgg },
                ctx.event(EventName.Died, dead),
            ),
        )
    }

    private fun isDue(s: PetState, ctx: RuleCtx): Boolean {
        val limits = ctx.globals
        if (s.sicknessesThisStage >= limits.sicknessLimit) return true
        if (s.adultCareMistakes >= limits.oldAgeMistakeLimit) return true
        if (s.isBaby) return false
        return s.neglect >= limits.neglectLimit || s.sick && s.sickCounter >= limits.untreatedSicknessLimit
    }
}
