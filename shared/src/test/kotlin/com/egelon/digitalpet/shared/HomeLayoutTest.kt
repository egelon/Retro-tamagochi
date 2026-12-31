package com.egelon.digitalpet.shared

import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.core.pixel.HomeView
import com.egelon.digitalpet.core.pixel.PixelRect
import com.egelon.digitalpet.core.pixel.ScreenArt
import com.egelon.digitalpet.shared.ui.retro.HomeLayout
import com.egelon.digitalpet.shared.ui.retro.PixelGrid
import com.egelon.digitalpet.shared.ui.retro.WatchFace
import kotlin.math.hypot
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    private class Case(val name: String, val face: WatchFace, val kind: HomeLayoutKind, val large: Boolean, val art: ScreenArt) {
        val pixel = PixelGrid.pixel(face.width, face.density, 64, large)
        val font = TestGame.game.font
        val layout = HomeLayout.of(
            kind, face, art.screen.width, art.screen.height, HomeView.MIN_LEFT * art.scale,
            clockWidth = font.width("00:00") * pixel,
            clockHeight = font.height * pixel,
            careWidth = (font.width("CARE") + 20) * pixel,
        )
        override fun toString() = "$name ${art.screen.id} $kind large=$large pixel=$pixel lcd=${layout.lcd} x${layout.lcdPixel}"
    }

    private val content = TestGame.game.content
    private val arts = content.rulesets.values.map { content.art(it.screen) }
    private val cases = listOf(
        "small round" to WatchFace(384, 384, 2f, true),
        "Galaxy Watch5 44 mm" to WatchFace(450, 450, 2f, true),
        "Galaxy Watch5 Pro" to WatchFace(450, 450, 2f, true),
        "large round" to WatchFace(480, 480, 2f, true),
        "square" to WatchFace(360, 360, 2f, false),
    ).flatMap { (name, face) ->
        HomeLayoutKind.entries.flatMap { kind -> listOf(false, true).flatMap { large -> arts.map { Case(name, face, kind, large, it) } } }
    }

    @Test
    fun `everything fits on every watch`() = cases.forEach { case ->
        println(case)
        assertTrue("$case", case.layout.fits)
        assertTrue("$case", case.face.holds(case.layout.lcd))
        assertTrue("$case", case.layout.lcdPixel * case.art.scale >= 4)
        assertFalse("$case", case.layout.lcd.overlaps(case.layout.clock))
    }

    @Test
    fun `the pet and the poop stay out of the system edge zones`() = cases.forEach { case ->
        everyLivingRect(case.art).forEach { rect ->
            val drawn = case.layout.onGlass(rect)
            assertFalse("$case $rect", drawn.overlaps(case.face.leftZone))
            assertFalse("$case $rect", drawn.overlaps(case.face.topZone))
        }
    }

    @Test
    fun `strip targets do not touch each other, the pet's screen or the edge`() = cases.forEach { case ->
        val strip = case.layout.strip ?: return@forEach
        val spots = (-4..4).mapNotNull { strip.spot(it.toFloat()) }
        assertTrue("$case", spots.size >= 2)
        spots.forEach { spot ->
            assertFalse("$case", case.layout.lcd.touchesCircle(spot, strip.radius))
            if (case.face.isRound) {
                assertTrue("$case", hypot(spot.x - case.face.center.x, spot.y - case.face.center.y) + strip.radius <= case.face.radius)
            }
        }
        spots.zipWithNext().forEach { (a, b) ->
            assertTrue("$case", hypot(a.x - b.x, a.y - b.y) >= 2 * strip.radius)
        }
    }

    private val living = arts.associateWith(::livingRects)

    private fun everyLivingRect(art: ScreenArt): Set<PixelRect> = living.getValue(art)

    private fun livingRects(art: ScreenArt): Set<PixelRect> {
        val ruleset = content.rulesets.values.first { it.screen == art.screen.id }
        val start = TestGame.game.simulation.start(Action.NewEgg("PIP", "a"), TestClock(0).now(), ruleset.id).state
        return content.pets.values.filter { it.def.stage != Stage.EGG && content.shows(ruleset, it) }.flatMap { pet ->
            listOf(0, 3, 8).flatMap { poops ->
                val state: PetState = start.copy(species = pet.id, stage = pet.def.stage, poops = poops)
                (0L..60_000L step 500).flatMap { time ->
                    val picture = TestGame.game.homeView.picture(state, time, withBubble = time % 1000 == 0L)
                    listOfNotNull(picture.pet) + picture.poops
                }
            }
        }.toSet()
    }
}
