package com.egelon.digitalpet.core.lang

import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.PetEvent
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Rng
import com.egelon.digitalpet.core.model.Step

data class Outcome(val state: PetState, val value: Boolean)

object Interpreter {
    fun test(condition: Condition, state: PetState, ctx: RuleCtx): Outcome = when (condition) {
        is Condition.Stat -> Outcome(state, inRange(stat(condition.name).get(state), condition.min, condition.max))
        is Condition.Var -> Outcome(state, inRange(readVar(condition.name, state, ctx), condition.min, condition.max))
        is Condition.Flag -> Outcome(state, flag(condition.name).get(state) == condition.expected)
        is Condition.Hour -> Outcome(state, inHours(ctx.hour, condition.from, condition.to))
        is Condition.StageIs -> Outcome(state, state.stage == condition.stage)
        is Condition.Score -> Outcome(state, ctx.score?.let { inRange(it, condition.min, condition.max) } ?: false)
        is Condition.All -> fold(condition.of, state, ctx, stopOn = false)
        is Condition.AnyOf -> fold(condition.of, state, ctx, stopOn = true)
        is Condition.Not -> test(condition.of, state, ctx).let { it.copy(value = !it.value) }
        is Condition.Chance -> {
            val rng = Rng(state.rngSeed)
            val hit = rng.nextInt(100) < condition.percent
            Outcome(state.copy(rngSeed = rng.seed), hit)
        }
        is Condition.Custom -> Outcome(state, ctx.catalog.condition(condition.id).test(state, ctx))
    }

    fun run(effects: List<Effect>, state: PetState, ctx: RuleCtx): Step {
        var current = state
        val events = mutableListOf<PetEvent>()
        for (effect in effects) {
            val step = run(effect, current, ctx)
            current = step.state
            events += step.events
        }
        return Step(current, events, state)
    }

    private fun run(effect: Effect, state: PetState, ctx: RuleCtx): Step = when (effect) {
        is Effect.Add -> Step(add(effect, state, ctx))
        is Effect.Set -> Step(write(effect.name, effect.value, state, ctx))
        is Effect.If -> {
            val outcome = test(effect.cond, state, ctx)
            run(if (outcome.value) effect.then else effect.otherwise, outcome.state, ctx)
        }
        is Effect.Emit -> Step(state, listOf(ctx.event(effect.event, state)))
        is Effect.Code -> ctx.catalog.effect(effect.id).apply(state, ctx)
    }

    private fun add(effect: Effect.Add, state: PetState, ctx: RuleCtx): PetState {
        val old = read(effect.name, state, ctx)
        var value = old + effect.by
        effect.max?.let { value = minOf(value, maxOf(it, old)) }
        effect.min?.let { value = maxOf(value, minOf(it, old)) }
        return write(effect.name, value, state, ctx)
    }

    private fun read(name: String, state: PetState, ctx: RuleCtx): Int =
        Stats.stats[name]?.get?.invoke(state)
            ?: Stats.flags[name]?.let { if (it.get(state)) 1 else 0 }
            ?: readVar(name, state, ctx)

    fun write(name: String, value: Int, state: PetState, ctx: RuleCtx): PetState {
        Stats.stats[name]?.let { return it.set(state, value) }
        Stats.flags[name]?.let { flag ->
            return requireNotNull(flag.set) { "flag \"$name\" is read-only" }(state, value != 0)
        }
        val declared = requireNotNull(ctx.ruleset.vars[name]) { "unknown variable \"$name\"" }
        return state.copy(vars = state.vars + (name to value.coerceIn(0, declared.max)))
    }

    private fun readVar(name: String, state: PetState, ctx: RuleCtx): Int =
        state.vars[name] ?: requireNotNull(ctx.ruleset.vars[name]) { "unknown variable \"$name\"" }.default

    private fun fold(conditions: List<Condition>, state: PetState, ctx: RuleCtx, stopOn: Boolean): Outcome {
        var current = state
        for (condition in conditions) {
            val outcome = test(condition, current, ctx)
            current = outcome.state
            if (outcome.value == stopOn) return Outcome(current, stopOn)
        }
        return Outcome(current, !stopOn)
    }

    private fun stat(name: String) = requireNotNull(Stats.stats[name]) { "unknown stat \"$name\"" }

    private fun flag(name: String) = requireNotNull(Stats.flags[name]) { "unknown flag \"$name\"" }

    private fun inRange(value: Int, min: Int?, max: Int?) =
        (min == null || value >= min) && (max == null || value <= max)

    private fun inHours(hour: Int, from: Int, to: Int) =
        if (from <= to) hour in from until to else hour >= from || hour < to
}
