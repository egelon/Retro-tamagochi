package com.egelon.digitalpet.core.engine

import com.egelon.digitalpet.core.catalog.Catalog
import com.egelon.digitalpet.core.catalog.GameSetup
import com.egelon.digitalpet.core.catalog.MiniGame
import com.egelon.digitalpet.core.content.ActivityDef
import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.content.NeedDef
import com.egelon.digitalpet.core.content.Pet
import com.egelon.digitalpet.core.content.RulesetDef
import com.egelon.digitalpet.core.content.SceneRow
import com.egelon.digitalpet.core.lang.Condition
import com.egelon.digitalpet.core.lang.Interpreter
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.ActivePeriods
import com.egelon.digitalpet.core.model.DebugChange
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.HOUR_MS
import com.egelon.digitalpet.core.model.MINUTE_MS
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.PetEvent
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.ResetOn
import com.egelon.digitalpet.core.model.Rng
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.core.model.Step
import com.egelon.digitalpet.core.model.floorToMinute

class PetSimulation(val content: Content, private val catalog: Catalog = Catalog) {
    private val runners = content.rulesets.mapValues { RulesetRunner(it.value, catalog) }

    fun start(action: Action.NewEgg, now: Now, rulesetId: String = Content.DEFAULT_RULESET): Step {
        val state = newLife(action, now, action.rulesetId ?: rulesetId, previous = null)
        return Step(state, before = state)
    }

    fun advanceTo(s: PetState, now: Now): Step {
        val target = now.minuteEpochMs
        if (target <= s.lastProcessedEpochMs) return Step(s)
        if (s.isPaused) return Step(s.copy(lastProcessedEpochMs = target), before = s)
        val events = mutableListOf<PetEvent>()
        var current = s
        while (current.lastProcessedEpochMs < target) current = nextMinute(current, now.utcOffsetMinutes, events)
        return Step(current, events, s)
    }

    fun apply(s: PetState, a: Action, now: Now): Step {
        val caughtUp = advanceTo(s, now)
        val before = caughtUp.state
        val ctx = context(before, maxOf(now.epochMs, before.lastProcessedEpochMs), now.utcOffsetMinutes)
        val acted = perform(before, a, now, ctx)
        val events = mutableListOf<PetEvent>()
        val settled = if (acted.refusal == null && !acted.state.isPaused) {
            runner(acted.state).settle(acted.state, ctxFor(acted.state, ctx), events)
        } else {
            acted.state
        }
        return Step(settled, caughtUp.events + acted.events + events, before)
    }

    fun nextEventAt(s: PetState, now: Now): Long {
        val limit = now.minuteEpochMs + SEARCH_LIMIT_MS
        var current = advanceTo(s, now).state
        if (current.isPaused || current.stage == Stage.DEAD) return limit
        val events = mutableListOf<PetEvent>()
        while (current.lastProcessedEpochMs < limit) {
            current = nextMinute(current, now.utcOffsetMinutes, events)
            if (events.isNotEmpty()) return current.lastProcessedEpochMs
        }
        return limit
    }

    fun activeNeeds(s: PetState, now: Now): List<Pair<String, NeedDef>> {
        if (!s.isAlive || s.isPaused) return emptyList()
        val ctx = context(s, now.epochMs, now.utcOffsetMinutes)
        return content.needs.filterValues { Interpreter.test(it.condition, s, ctx).value }.toList()
    }

    fun sceneOf(rows: List<SceneRow>, before: PetState, now: Now): String {
        val ctx = context(before, now.epochMs, now.utcOffsetMinutes)
        return rows.first { row -> row.condition?.let { Interpreter.test(it, before, ctx).value } ?: true }.scene
    }

    fun startGame(gameId: String, s: PetState): GameSession<*> {
        val def = content.games.getValue(gameId)
        return GameSession(def, catalog.game(def.logic), s, GameSetup(gameId, content, content.ruleset(s.rulesetId).screen))
    }

    private fun nextMinute(s: PetState, utcOffsetMinutes: Int, events: MutableList<PetEvent>): PetState {
        val at = s.lastProcessedEpochMs + MINUTE_MS
        val next = runner(s).minute(s, context(s, at, utcOffsetMinutes), events)
        return next.copy(lastProcessedEpochMs = at)
    }

    private fun perform(s: PetState, a: Action, now: Now, ctx: RuleCtx): Step = when (a) {
        is Action.NewEgg -> Step(newLife(a, now, a.rulesetId ?: s.rulesetId, previous = s))
        is Action.Pause -> if (s.isPaused || s.stage == Stage.DEAD) refuse(s, ctx, "cannot-pause") else Step(s.copy(pausedAtEpochMs = now.epochMs))
        is Action.Resume -> Step(s.copy(pausedAtEpochMs = null))
        is Action.SetActivePeriod -> if (a.period.isAllowed) {
            Step(s.copy(activePeriods = s.activePeriods.with(a.days, a.period)))
        } else {
            refuse(s, ctx, "active-period")
        }
        is Action.Debug -> debug(s, a.change, ctx)
        is Action.Do -> unavailable(s, ctx) ?: care(s, a.activityId, ctx)
        is Action.StartGame -> unavailable(s, ctx) ?: startGame(s, a.gameId, ctx)
        is Action.FinishGame -> unavailable(s, ctx) ?: finishGame(s, a, ctx)
    }

    private fun unavailable(s: PetState, ctx: RuleCtx): Step? = when {
        s.isPaused -> refuse(s, ctx, "paused")
        !s.isAlive -> refuse(s, ctx, s.stage.name.lowercase())
        else -> null
    }

    private fun care(s: PetState, activityId: String, ctx: RuleCtx): Step {
        val activity = content.activities[activityId]?.takeIf { it.id in ctx.ruleset.activities }
            ?: return refuse(s, ctx, MISSING_CONTENT)
        return unlessRefused(s, activity.refuseIf, activityId, ctx) { run(activity, it, ctx) }
    }

    private fun run(activity: ActivityDef, s: PetState, ctx: RuleCtx): Step =
        activity.code?.let { catalog.activity(it).perform(s, ctx) } ?: Interpreter.run(activity.effects.orEmpty(), s, ctx)

    private fun startGame(s: PetState, gameId: String, ctx: RuleCtx): Step {
        val game = content.games[gameId]?.takeIf { it.id in ctx.ruleset.games } ?: return refuse(s, ctx, MISSING_CONTENT)
        return unlessRefused(s, game.refuseIf, gameId, ctx) { state ->
            val rng = Rng(state.rngSeed)
            rng.nextLong()
            Step(state.copy(rngSeed = rng.seed))
        }
    }

    private fun finishGame(s: PetState, a: Action.FinishGame, ctx: RuleCtx): Step {
        val game = content.games[a.gameId] ?: return refuse(s, ctx, MISSING_CONTENT)
        val scored = RuleCtx(content, catalog, ctx.ruleset, ctx.epochMs, ctx.utcOffsetMinutes, a.result.score)
        return Interpreter.run(game.rewards, s, scored)
    }

    private fun unlessRefused(
        s: PetState,
        refuseIf: Condition?,
        reason: String,
        ctx: RuleCtx,
        accept: (PetState) -> Step,
    ): Step {
        val outcome = refuseIf?.let { Interpreter.test(it, s, ctx) } ?: return accept(s)
        return if (outcome.value) refuse(outcome.state, ctx, reason) else accept(outcome.state)
    }

    private fun refuse(s: PetState, ctx: RuleCtx, reason: String): Step =
        Step(s, listOf(ctx.event(EventName.Refused, s, reason = reason)))

    private fun newLife(a: Action.NewEgg, now: Now, rulesetId: String, previous: PetState?): PetState {
        val ruleset = content.ruleset(rulesetId)
        val egg = content.pet(ruleset.start)
        val start = ruleset.globals
        val kept = previous?.vars.orEmpty()
        return PetState(
            rulesetId = rulesetId,
            species = egg.id,
            stage = egg.def.stage,
            params = egg.def.params,
            hunger = start.startHunger,
            happy = start.startHappy,
            weight = egg.def.params.minWeight,
            hungerTimer = start.firstHunger,
            happyTimer = start.firstHappy,
            poopTimer = start.firstPoop,
            evolutionTimer = egg.def.params.evolutionTime,
            sickCounter = egg.def.params.sicknessTime,
            disciplineCountdown = egg.def.params.disciplineCountdown,
            napTimer = start.napAfter,
            napLength = start.napLength,
            rngSeed = Rng.seedFrom(a.uuid),
            vars = kept + ruleset.vars.filter { (name, declared) -> name !in kept || declared.resetOn != ResetOn.NEVER }
                .mapValues { it.value.default },
            lastProcessedEpochMs = maxOf(floorToMinute(now.epochMs), previous?.lastProcessedEpochMs ?: Long.MIN_VALUE),
            lifeId = a.uuid,
            parentLifeId = previous?.takeIf { it.laidEgg }?.lifeId,
            name = a.name,
            activePeriods = previous?.activePeriods ?: ActivePeriods(),
        )
    }

    private fun debug(s: PetState, change: DebugChange, ctx: RuleCtx): Step = when (change) {
        is DebugChange.SetSpecies -> Step(debugSpecies(s, content.pet(change.species), ctx))
        is DebugChange.SetStage -> Step(s.copy(stage = change.stage))
        is DebugChange.SetRuleset -> Step(debugRuleset(s, content.ruleset(change.rulesetId), ctx))
        is DebugChange.SetValue -> Step(Interpreter.write(change.name, change.value, s, ctx))
        is DebugChange.SetSeed -> Step(s.copy(rngSeed = change.seed))
        is DebugChange.Raise -> Step(s, listOf(ctx.event(change.event, s)))
    }

    private fun debugSpecies(s: PetState, pet: Pet, ctx: RuleCtx): PetState {
        val ruleset = content.rulesets.values.filter { content.shows(it, pet) }.sortedBy { it.id != s.rulesetId }.firstOrNull() ?: ctx.ruleset
        val moved = s.copy(rulesetId = ruleset.id)
        return become(moved, pet, ctxFor(moved, ctx))
    }

    private fun debugRuleset(s: PetState, ruleset: RulesetDef, ctx: RuleCtx): PetState {
        val moved = s.copy(rulesetId = ruleset.id)
        if (content.shows(ruleset, content.pet(s.species))) return moved
        return become(moved, content.fallback(ruleset, s.stage), ctxFor(moved, ctx)).copy(stage = s.stage)
    }

    private fun runner(s: PetState): RulesetRunner = runners.getValue(s.rulesetId)

    private fun context(s: PetState, epochMs: Long, utcOffsetMinutes: Int): RuleCtx =
        RuleCtx(content, catalog, content.ruleset(s.rulesetId), epochMs, utcOffsetMinutes)

    private fun ctxFor(s: PetState, ctx: RuleCtx): RuleCtx =
        if (s.rulesetId == ctx.ruleset.id) ctx else context(s, ctx.epochMs, ctx.utcOffsetMinutes)

    companion object {
        const val SEARCH_LIMIT_MS = 48 * HOUR_MS
        const val MISSING_CONTENT = "missing-content"
    }
}

class GameSession<G>(
    val def: com.egelon.digitalpet.core.content.GameDef,
    private val logic: MiniGame<G>,
    pet: PetState,
    setup: GameSetup,
) {
    private var game: G = logic.start(pet, def.params, Rng(pet.rngSeed), setup)

    val result get() = logic.result(game)

    fun input(input: com.egelon.digitalpet.core.catalog.GameInput) {
        game = logic.onInput(game, input)
    }

    fun tick(): String? {
        game = logic.onTick(game)
        return logic.cue(game)
    }

    fun frame() = logic.frame(game)
}
