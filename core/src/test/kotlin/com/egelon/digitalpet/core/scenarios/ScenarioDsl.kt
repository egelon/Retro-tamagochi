package com.egelon.digitalpet.core.scenarios

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.engine.PetSimulation
import com.egelon.digitalpet.core.engine.after
import com.egelon.digitalpet.core.engine.become
import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.catalog.Catalog
import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.ActivePeriods
import com.egelon.digitalpet.core.model.DAY_MS
import com.egelon.digitalpet.core.model.DayKind
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.GameResult
import com.egelon.digitalpet.core.model.MINUTE_MS
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.PetEvent
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.PlayerRecord
import com.egelon.digitalpet.core.model.Step
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertTrue

fun scenario(name: String, ruleset: String = Content.DEFAULT_RULESET, script: Scenario.() -> Unit) {
    val scenario = Scenario(name, ruleset)
    scenario.script()
}

class Scenario(private val name: String, private val ruleset: String) {
    private val simulation: PetSimulation = TestContent.simulation
    private var actions = 0
    var nowMs: Long = 20_000 * DAY_MS
        private set
    lateinit var pet: PetState
        private set
    var record: PlayerRecord = PlayerRecord()
        private set
    val events = mutableListOf<PetEvent>()

    val now: Now get() = Now(nowMs, 0)

    fun keepHours(hours: ActivePeriods) = DayKind.entries.forEach { submit(Action.SetActivePeriod(it, hours[it], uuid())) }

    fun start(species: String = "classic:egg", at: String = "10:00", day: Int = 0, change: PetState.() -> PetState = { this }) {
        val (hour, minute) = at.split(':').map(String::toInt)
        nowMs = (20_000 + day) * DAY_MS + (hour * 60 + minute) * MINUTE_MS
        val step = simulation.start(Action.NewEgg("PIP", uuid()), now, ruleset)
        record = record.after(step)
        val egg = step.state
        val ctx = RuleCtx(TestContent.content, Catalog, TestContent.content.ruleset(ruleset), nowMs, 0)
        pet = (if (species == egg.species) egg else become(egg, TestContent.content.pet(species), ctx)).change()
    }

    fun wait(duration: Duration) {
        nowMs += duration.inWholeMilliseconds
        accept(simulation.advanceTo(pet, now))
    }

    fun waitEachMinute(duration: Duration, care: Scenario.() -> Unit) {
        repeat(duration.inWholeMinutes.toInt()) {
            wait(1.minutes)
            care()
        }
    }

    fun act(activity: String): Step = submit(Action.Do(activity, uuid()))

    fun play(game: String, score: Int): Step {
        val started = submit(Action.StartGame(game, uuid()))
        return if (started.refusal != null) started else submit(Action.FinishGame(game, GameResult(score), uuid()))
    }

    fun submit(action: Action): Step = simulation.apply(pet, action, now).also(::accept)

    fun count(event: EventName): Int = events.count { it.name == event }

    fun expect(what: String = "expectation", check: (PetState) -> Boolean) = assertTrue("$name: $what failed for $pet", check(pet))

    fun uuid(): String = "action-${actions++}"

    private fun accept(step: Step) {
        pet = step.state
        record = record.after(step)
        events += step.events
    }
}
