package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.engine.careCallStart
import com.egelon.digitalpet.core.engine.isOldAge
import com.egelon.digitalpet.core.engine.withCareMistake
import com.egelon.digitalpet.core.lang.Interpreter
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Step

object Bedtime : SchedulerCheck {
    override val id = "core:bedtime"
    private const val MAX_AGE = 99

    override fun check(s: PetState, ctx: RuleCtx): Step? = when {
        !s.isAlive -> null
        s.isWoken && !shouldSleep(s, ctx) -> wake(s.copy(wokenFor = 0), ctx)
        s.isWoken -> if (s.asleep) rouse(s, ctx) else null
        !s.asleep -> if (shouldSleep(s, ctx)) fallAsleep(s, ctx) else null
        shouldSleep(s, ctx) -> lightsMistake(s, ctx) ?: lightsOut(s, ctx)
        else -> wake(s, ctx)
    }

    private fun shouldSleep(s: PetState, ctx: RuleCtx): Boolean =
        !ctx.isActive(s, s.params.wakesLater, s.params.sleepsEarlier) || s.isNapping

    private fun fallAsleep(s: PetState, ctx: RuleCtx): Step {
        val isLate = !ctx.isActive(s)
        val asleep = s.copy(
            asleep = true,
            lightsOn = s.lightsOn && !isLate,
            lightsCounter = 0,
            lightsMistakeBooked = s.isBaby || isLate,
        )
        val call = ctx.event(EventName.Called, asleep, reason = "lights").takeIf { asleep.lightsOn && !s.isBaby }
        return Step(asleep, listOfNotNull(call, ctx.event(EventName.Slept, asleep)))
    }

    private fun lightsMistake(s: PetState, ctx: RuleCtx): Step? =
        if (s.lightsOn && !s.lightsMistakeBooked && s.lightsCounter >= ctx.globals.lightsWindow) {
            Step(withCareMistake(s, ctx).copy(lightsMistakeBooked = true))
        } else {
            null
        }

    private fun lightsOut(s: PetState, ctx: RuleCtx): Step? =
        if (s.lightsOn && !ctx.isActive(s)) Step(s.copy(lightsOn = false)) else null

    private fun rouse(s: PetState, ctx: RuleCtx): Step {
        val awake = s.copy(asleep = false, lightsOn = true)
        return Step(awake, listOf(ctx.event(EventName.Woke, awake)))
    }

    private fun wake(s: PetState, ctx: RuleCtx): Step {
        val awake = s.copy(asleep = false, lightsOn = true)
        val rested = if (s.napIsOver || ctx.localDay > s.lastMorningDay) nextDay(awake, s.napIsOver, ctx) else awake
        val call = ctx.event(EventName.Called, rested, reason = "morning").takeIf { wantsCare(rested, ctx) }
        return Step(rested, listOfNotNull(ctx.event(EventName.Woke, rested), call))
    }

    private fun nextDay(s: PetState, afterNap: Boolean, ctx: RuleCtx): PetState {
        val older = s.copy(
            age = minOf(MAX_AGE, s.age + 1),
            lastMorningDay = ctx.localDay,
            napTimer = if (afterNap) ctx.globals.napAfter else s.napTimer,
            careCall = if (s.careCall == 0) 0 else careCallStart(s, ctx),
            disciplineCall = if (s.disciplineCall == 0) 0 else 1,
        )
        if (!isOldAge(s, ctx)) return older
        val divisor = ctx.globals.oldAgeShrinkDivisor
        return older.copy(
            params = s.params.copy(
                hungerInterval = s.params.hungerInterval - s.params.hungerInterval / divisor,
                happyInterval = s.params.happyInterval - s.params.happyInterval / divisor,
            ),
        )
    }

    private fun wantsCare(s: PetState, ctx: RuleCtx): Boolean =
        ctx.content.needs.values.any { it.notify != null && Interpreter.test(it.condition, s, ctx).value }
}
