package com.egelon.digitalpet.core.contract

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.model.ActivePeriod
import com.egelon.digitalpet.core.model.ActivePeriods
import com.egelon.digitalpet.core.model.DAY_MS
import com.egelon.digitalpet.core.model.DayKind
import com.egelon.digitalpet.core.model.HOUR_MS
import com.egelon.digitalpet.core.model.MINUTE_MS
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.core.scenarios.Scenario
import com.egelon.digitalpet.core.scenarios.perfectCare
import com.egelon.digitalpet.core.scenarios.scenario
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DAYS = 21
private const val MINUTES_IN_A_DAY = 24 * 60
private const val MONDAY = 20_003 * DAY_MS

class ActivePeriodContract {
    private val weeks = listOf(
        ActivePeriods(),
        ActivePeriods(period("08:00", "16:00"), period("12:00", "20:00")),
        ActivePeriods(period("06:00", "00:00"), period("10:00", "04:00")),
        ActivePeriods(period("14:00", "06:00"), period("09:00", "22:30")),
        ActivePeriods(period("22:00", "06:00"), period("23:30", "17:30")),
    )

    private val owners = listOf<Scenario.(Int, Random) -> Unit>(
        { _, _ -> perfectCare() },
        { minute, random -> if (minute % 45 == 0 && random.nextInt(4) != 0) perfectCare() },
        { minute, random -> if (minute % 240 == 0 && random.nextInt(2) == 0) perfectCare() },
        { _, _ -> },
    )

    @Test
    fun `nothing sounds or buzzes outside the active period`() {
        val reactions = TestContent.content.reactions
        val runs = TestContent.content.rulesets.keys.flatMap { ruleset ->
            weeks.flatMap { week -> owners.flatMap { owner -> listOf("03:10", "10:00", "21:55").map { Run(ruleset, week, owner, it) } } }
        }
        runs.parallelStream().forEach { run ->
            scenario("$run", run.ruleset) {
                start(at = run.bornAt)
                keepHours(run.week)
                val random = Random(3)
                repeat(DAYS * MINUTES_IN_A_DAY) { minute ->
                    if (pet.stage == Stage.DEAD) return@repeat
                    val heard = events.size
                    wait(1.minutes)
                    val isActive = run.week.contains(now)
                    events.drop(heard).forEach { event ->
                        val reaction = reactions[event.name]
                        val isSilent = reaction?.haptic == null && reaction?.sound == null
                        assertTrue("$event at $now for ${run.week}", isActive || isSilent)
                    }
                    if (!isActive && pet.isAlive) {
                        assertTrue("awake at $now for ${run.week}", pet.asleep && !pet.lightsOn)
                        assertEquals(emptyList<Any>(), TestContent.simulation.activeNeeds(pet, now))
                    }
                    if (isActive) run.care(this, minute, random)
                }
            }
        }
    }

    private class Run(val ruleset: String, val week: ActivePeriods, val care: Scenario.(Int, Random) -> Unit, val bornAt: String) {
        override fun toString() = "$ruleset $week from $bornAt"
    }

    @Test
    fun `saturday and sunday keep the weekend hours`() {
        val week = ActivePeriods(period("07:00", "22:00"), period("10:00", "01:00"))
        assertTrue(week.contains(at(0, "07:00")))
        assertFalse(week.contains(at(4, "22:00")))
        assertFalse(week.contains(at(5, "09:59")))
        assertTrue(week.contains(at(5, "10:00")))
        assertTrue(week.contains(at(6, "00:59")))
        assertFalse(week.contains(at(6, "01:00")))
        assertTrue(week.contains(at(7, "00:59")))
        assertFalse(week.contains(at(7, "01:00")))
        assertTrue(week.contains(at(7, "07:00")))
        assertEquals(period("10:00", "01:00"), week.on(at(5, "03:00")))
    }

    @Test
    fun `the end of the period is found across midnight and across days that join`() {
        val week = ActivePeriods(period("14:00", "06:00"), period("05:00", "20:00"))
        assertEquals(at(1, "06:00").epochMs, week.endAfter(at(0, "23:00")))
        assertEquals(null, week.endAfter(at(1, "06:00")))
        assertEquals(at(5, "20:00").epochMs, week.endAfter(at(4, "15:00")))
    }

    @Test
    fun `the period is kept in local time`() {
        val week = ActivePeriods()
        val sixUtc = Now(MONDAY + 6 * HOUR_MS, 180)
        assertTrue(week.contains(sixUtc))
        assertFalse(week.contains(sixUtc.copy(utcOffsetMinutes = 0)))
        assertEquals(MONDAY + 19 * HOUR_MS + 30 * MINUTE_MS, week.endAfter(sixUtc))
    }

    @Test
    fun `editing keeps the period between eight and eighteen hours`() {
        val short = period("08:00", "16:00")
        assertEquals(short, short.lengthenedBy(-ActivePeriod.STEP))
        assertEquals(period("23:30", "07:30"), short.startingAt(-ActivePeriod.STEP))
        val long = period("06:00", "00:00")
        assertEquals(long, long.lengthenedBy(ActivePeriod.STEP))
        assertFalse(period("09:00", "16:30").isAllowed)
        assertFalse(period("09:00", "09:00").isAllowed)
        assertTrue(DayKind.entries.all { ActivePeriods()[it].isAllowed })
    }

    private fun at(day: Int, time: String) = Now(MONDAY + day * DAY_MS + minute(time) * MINUTE_MS, 0)
}

internal fun minute(time: String): Int = time.split(':').let { (hour, minute) -> hour.toInt() * 60 + minute.toInt() }

internal fun period(from: String, to: String) = ActivePeriod(minute(from), minute(to))
