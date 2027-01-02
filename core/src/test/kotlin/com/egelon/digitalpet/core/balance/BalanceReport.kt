package com.egelon.digitalpet.core.balance

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.content.RulesetDef
import com.egelon.digitalpet.core.model.ActivePeriod
import com.egelon.digitalpet.core.model.ActivePeriods
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.core.scenarios.Scenario
import com.egelon.digitalpet.core.scenarios.perfectCare
import com.egelon.digitalpet.core.scenarios.scenario
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes

private const val LIVES = 12
private const val MAX_DAYS = 60
private const val MINUTES_PER_DAY = 24 * 60

private class Owner(val name: String, val care: Scenario.(minute: Int, random: Random) -> Unit)

private val owners = listOf(
    Owner("perfect") { _, _ -> perfectCare() },
    Owner("casual") { minute, random -> if (minute % 45 == 0 && random.nextInt(4) != 0) perfectCare() },
    Owner("neglectful") { minute, random -> if (minute % 240 == 0 && random.nextInt(2) == 0) perfectCare() },
    Owner("game-spammer") { minute, random ->
        if (minute % 10 == 0) play("classic:left-right", score = random.nextInt(6))
        if (minute % 60 == 0) perfectCare()
    },
)

private class Outcome(val days: Double, val species: String, val callsPerDay: Double, val careMistakes: Int)

private val weeks = listOf(
    "shortest" to ActivePeriod(9 * 60, 17 * 60),
    "default" to ActivePeriod.DEFAULT,
    "longest" to ActivePeriod(6 * 60, 0),
)

private fun live(ruleset: String, period: ActivePeriod, owner: Owner, seed: Int): Outcome {
    lateinit var outcome: Outcome
    scenario("${owner.name} $seed", ruleset) {
        val random = Random(seed)
        start(at = "10:%02d".format(seed % 60))
        keepHours(ActivePeriods(period, period))
        var minute = 0
        while (pet.stage != Stage.DEAD && minute < MAX_DAYS * MINUTES_PER_DAY) {
            wait(1.minutes)
            owner.care(this, minute++, random)
        }
        val days = minute.toDouble() / MINUTES_PER_DAY
        outcome = Outcome(days, pet.species, count(EventName.Called) / days, pet.careMistakes)
    }
    return outcome
}

fun main() = TestContent.content.rulesets.values.forEach { ruleset ->
    weeks.forEach { (name, period) -> report(ruleset, name, period) }
}

private fun report(ruleset: RulesetDef, name: String, period: ActivePeriod) {
    println("${ruleset.id}, starting from ${ruleset.start}, $LIVES lives per owner, $name active period (${period.length / 60.0} hours)")
    owners.forEach { owner ->
        val outcomes = (0 until LIVES).toList().parallelStream().map { live(ruleset.id, period, owner, it) }.toList()
        val lifespans = outcomes.map { it.days }.sorted()
        println("  ${owner.name}")
        println("    lifespan in days: min %.1f, median %.1f, max %.1f".format(lifespans.first(), lifespans[LIVES / 2], lifespans.last()))
        println("    calls per day: %.1f".format(outcomes.map { it.callsPerDay }.average()))
        println("    care mistakes: %.1f".format(outcomes.map { it.careMistakes }.average()))
        println("    ended as: " + outcomes.groupingBy { it.species }.eachCount().entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value}" })
    }
}
