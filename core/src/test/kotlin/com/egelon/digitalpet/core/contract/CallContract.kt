package com.egelon.digitalpet.core.contract

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.content.Haptic
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.core.scenarios.Scenario
import com.egelon.digitalpet.core.scenarios.perfectCare
import com.egelon.digitalpet.core.scenarios.scenario
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertEquals
import org.junit.Test

private const val DAYS = 14
private const val MINUTES_IN_A_DAY = 24 * 60

class CallContract {
    private val owners = listOf<Scenario.(Int, Random) -> Unit>(
        { _, _ -> perfectCare() },
        { minute, random -> if (minute % 45 == 0 && random.nextInt(4) != 0) perfectCare() },
        { _, _ -> if (pet.hunger == 0) act("classic:meal") },
        { _, _ -> if (pet.isAwake && pet.happy == 0) play("classic:left-right", score = 5) },
    )

    private fun Scenario.notifying(): Set<String> =
        TestContent.simulation.activeNeeds(pet, now).filter { it.second.notify != null }.map { it.first }.toSet()

    @Test
    fun `every need that notifies is called out the minute it starts`() {
        val reactions = TestContent.content.reactions
        val silent = owners.flatMapIndexed { owner, care ->
            (0 until 4).flatMap { seed ->
                val missed = mutableListOf<String>()
                scenario("owner $owner, seed $seed") {
                    start(at = "09:%02d".format(seed * 7))
                    val random = Random(seed)
                    var shown = emptySet<String>()
                    repeat(DAYS * MINUTES_IN_A_DAY) { minute ->
                        if (pet.stage == Stage.DEAD) return@repeat
                        val heard = events.size
                        wait(1.minutes)
                        val needs = notifying()
                        val called = events.drop(heard).any { reactions[it.name]?.haptic == Haptic.ATTENTION }
                        if (!called) missed += needs - shown
                        care(minute, random)
                        shown = notifying()
                    }
                }
                missed
            }
        }
        assertEquals(emptyMap<String, Int>(), silent.groupingBy { it }.eachCount())
    }
}
