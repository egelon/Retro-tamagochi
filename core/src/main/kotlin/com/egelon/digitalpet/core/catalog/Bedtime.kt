package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.engine.isOldAge
import com.egelon.digitalpet.core.engine.withCareMistake
import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.Step

object Bedtime : SchedulerCheck {
    override val id = "core:bedtime"
    private const val MAX_AGE = 99

    override fun check(s: PetState, ctx: RuleCtx): Step? = when {
        !s.isAlive -> null
        s.asleep -> if (shouldWake(s, ctx)) Step(wake(s, ctx)) else lightsMistake(s, ctx)
        shouldSleep(s, ctx) -> {
            val asleep = s.copy(asleep = true, lightsCounter = 0, lightsMistakeBooked = s.isBaby)
            Step(asleep, listOf(ctx.event(EventName.Slept, asleep)))
        }
        else -> null
    }

    private fun shouldSleep(s: PetState, ctx: RuleCtx): Boolean =
        if (s.isBaby) s.napLength > 0 && s.napTimer == 0 else isNight(s, ctx)

    private fun shouldWake(s: PetState, ctx: RuleCtx): Boolean =
        if (s.isBaby) s.napLength == 0 else !isNight(s, ctx)

    private fun isNight(s: PetState, ctx: RuleCtx): Boolean =
        ctx.hour >= s.params.sleepHour || ctx.hour < s.params.wakeHour

    private fun wake(s: PetState, ctx: RuleCtx): PetState {
        val awake = s.copy(asleep = false, lightsOn = true, age = minOf(MAX_AGE, s.age + 1))
        if (!isOldAge(s, ctx)) return awake
        val divisor = ctx.globals.oldAgeShrinkDivisor
        return awake.copy(
            params = s.params.copy(
                hungerInterval = s.params.hungerInterval - s.params.hungerInterval / divisor,
                happyInterval = s.params.happyInterval - s.params.happyInterval / divisor,
            ),
        )
    }

    private fun lightsMistake(s: PetState, ctx: RuleCtx): Step? =
        if (s.lightsOn && !s.lightsMistakeBooked && s.lightsCounter >= ctx.globals.lightsWindow) {
            Step(withCareMistake(s, ctx).copy(lightsMistakeBooked = true))
        } else {
            null
        }
}
