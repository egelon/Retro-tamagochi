package com.egelon.digitalpet.wear

import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.egelon.digitalpet.core.content.GameCue
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.ActivePeriod
import com.egelon.digitalpet.core.model.ActivePeriods
import com.egelon.digitalpet.core.model.DayKind
import com.egelon.digitalpet.core.model.DebugChange
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.shared.HomeLayoutKind
import com.egelon.digitalpet.shared.appGraph
import com.egelon.digitalpet.shared.ui.Navigator
import com.egelon.digitalpet.shared.ui.PetViewModel
import com.egelon.digitalpet.shared.ui.Route
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val FRAME_MS = 50L
private const val PREVIEW_MS = 3_000L

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w225dp-h225dp-round-watch-xhdpi")
class WearScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val graph = ApplicationProvider.getApplicationContext<WearPetApplication>().appGraph
    private val navigator = Navigator(mutableStateListOf(Route.Home))
    private val ambient = mutableStateOf(false)
    private lateinit var model: PetViewModel

    @Before
    fun raisePet() = runBlocking {
        graph.clock = NoonClock
        graph.updatePreferences { it.copy(welcomed = true, callsDeclined = true) }
        graph.repository.submit(Action.NewEgg("PIP", UUID.randomUUID().toString()))
        edit(DebugChange.SetSpecies("classic:child"))
        listOf("hunger" to 0, "happy" to 9, "poops" to 2, "asleep" to 0, "lightsOn" to 1).forEach { (name, value) ->
            edit(DebugChange.SetValue(name, value))
        }
    }

    private suspend fun edit(change: DebugChange) =
        graph.repository.submit(Action.Debug(change, UUID.randomUUID().toString()))

    private fun show() {
        model = PetViewModel(graph)
        compose.mainClock.autoAdvance = false
        compose.setContent { WearApp(model, ambient.value, navigator = navigator) }
        settle()
    }

    private fun settle() {
        repeat(12) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(100)
        }
    }

    private fun settleUntil(condition: () -> Boolean) {
        repeat(20) { if (!condition()) settle() }
        assertTrue(condition())
    }

    private fun shoot(name: String) {
        val folder = File("build/screens").apply { mkdirs() }
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        folder.resolve("$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tour(prefix: String) {
        show()
        shoot("$prefix-home")
        navigator.open(Route.Choice("food"))
        settle()
        shoot("$prefix-food")
        navigator.home()
        navigator.open(Route.Care)
        settle()
        shoot("$prefix-care")
        navigator.home()
        navigator.open(Route.Status)
        settle()
        shoot("$prefix-status")
        navigator.home()
        navigator.open(Route.Settings)
        settle()
        shoot("$prefix-settings")
        navigator.home()
        navigator.open(Route.AwakeFrom(DayKind.WEEKEND))
        settle()
        shoot("$prefix-awake-from")
        navigator.home()
        navigator.open(Route.ConfirmNewEgg)
        settle()
        shoot("$prefix-new-egg")
        navigator.home()
        settle()
        ambient.value = true
        settle()
        shoot("$prefix-ambient")
    }

    @Test
    fun `Galaxy Watch5 44 mm`() = tour("watch5")

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-watch-xhdpi")
    fun `small round watch`() = tour("small")

    @Test
    @Config(qualifiers = "w180dp-h180dp-notround-watch-xhdpi")
    fun `square watch`() = tour("square")

    @Test
    fun `pet first and paused`() {
        runBlocking { graph.updatePreferences { it.copy(homeLayout = HomeLayoutKind.PET_FIRST) } }
        show()
        shoot("watch5-pet-first")
        model.pause()
        settleUntil { graph.repository.snapshot.value?.pet?.isPaused == true }
        settle()
        shoot("watch5-paused")
        compose.onNode(hasContentDescription("Resume") and hasClickAction()).performClick()
        settleUntil { graph.repository.snapshot.value?.pet?.isPaused == false }
    }

    @Test
    fun `large pixels`() {
        runBlocking { graph.updatePreferences { it.copy(largePixels = true) } }
        tour("large")
    }

    @Test
    fun `a sick and hungry pet asks for medicine`() {
        runBlocking { edit(DebugChange.SetValue("sickCounter", 0)) }
        show()
        shoot("watch5-sick")
        compose.onNodeWithContentDescription("Feeling sick!").performClick()
        settleUntil { graph.repository.snapshot.value?.pet?.dosesLeft == 1 }
    }

    @Test
    fun `poop jump`() {
        runBlocking { edit(DebugChange.SetValue("hunger", 9)) }
        show()
        navigator.open(Route.Choice("games"))
        settle()
        shoot("watch5-games")
        model.play("classic:poop-jump") { navigator.open(Route.Play("classic:poop-jump")) }
        settleUntil { model.gamePlay != null }
        settle()
        shoot("watch5-poop-jump")
        val play = requireNotNull(model.gamePlay)
        val cues = generateSequence { play.tick() ?: GameCue() }.take(600).filter { it.sound != null }.toList()
        assertEquals(setOf("classic:splat"), cues.map { it.sound }.toSet())
        settle()
        shoot("watch5-poop-jump-hits")
    }

    private fun colour(prefix: String) {
        runBlocking {
            edit(DebugChange.SetSpecies("pocket:teen"))
            edit(DebugChange.SetValue("poops", 1))
        }
        show()
        assertEquals("pocket:standard", graph.repository.snapshot.value?.pet?.rulesetId)
        shoot("$prefix-colour-home")
        model.care("classic:snack")
        settleUntil { model.scenes.value.isNotEmpty() }
        shoot("$prefix-colour-snack")
        settleUntil { model.scenes.value.isEmpty() }
        runBlocking { edit(DebugChange.SetValue("poops", 0)) }
        settle()
        shoot("$prefix-colour-calm")
        listOf("classic:left-right", "classic:higher-lower", "classic:poop-jump", "classic:rocket").forEach { game ->
            navigator.home()
            settle()
            model.play(game) { navigator.open(Route.Play(game)) }
            settleUntil { model.gamePlay?.gameId == game }
            repeat(50) { model.gamePlay?.tick() }
            settle()
            shoot("$prefix-colour-${game.substringAfter(':')}")
        }
        navigator.home()
        settle()
        ambient.value = true
        settle()
        shoot("$prefix-colour-ambient")
    }

    @Test
    fun `colour pet`() = colour("watch5")

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-watch-xhdpi")
    fun `colour pet on a small round watch`() = colour("small")

    @Test
    fun `too many snacks make a colour pet sick, and its flame goes out when it dies`() {
        runBlocking {
            edit(DebugChange.SetSpecies("pocket:child"))
            edit(DebugChange.SetValue("poops", 0))
            edit(DebugChange.SetValue("snackLoad", 200))
        }
        show()
        model.care("classic:snack")
        settleUntil { model.scenes.value.isNotEmpty() }
        assertEquals("classic:feed-snack-too-many", model.scenes.value.first().play.scene.id)
        assertEquals(true, graph.repository.snapshot.value?.pet?.sick)
        repeat(12) { settle() }
        shoot("watch5-colour-too-many-snacks")
        repeat(2) { if (model.scenes.value.isNotEmpty()) settleUntil { model.scenes.value.size <= 1 - it } }
        shoot("watch5-colour-sick")
        runBlocking { edit(DebugChange.SetStage(Stage.DEAD)) }
        settle()
        shoot("watch5-colour-farewell")
    }

    @Test
    fun `a new egg asks which pet`() {
        show()
        navigator.open(Route.PickKind)
        settle()
        shoot("watch5-pick-kind")
        compose.onNodeWithContentDescription("Colour").performClick()
        settleUntil { navigator.current == Route.PickPet("pocket:color") }
        shootPreviews("watch5-pick-classic")
        compose.onNodeWithContentDescription("Next").performClick()
        settle()
        shootPreviews("watch5-pick-lizard")
        compose.onNodeWithContentDescription("Ok").performClick()
        settleUntil { navigator.current is Route.PickName }
        settle()
        compose.onNodeWithContentDescription(model.ui.value!!.game.content.names.first()).performClick()
        settleUntil { graph.repository.snapshot.value?.pet?.species == "pocket:egg" }
        settle()
        shoot("watch5-colour-egg")
    }

    private fun shootPreviews(prefix: String) {
        val start = compose.mainClock.currentTime
        listOf("child", "adult", "sad").forEachIndexed { index, name ->
            drawUntil(start + index * PREVIEW_MS + PREVIEW_MS / 3)
            shoot("$prefix-$name")
        }
    }

    private fun drawUntil(time: Long) {
        while (compose.mainClock.currentTime < time) {
            shadowOf(Looper.getMainLooper()).idle()
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(FRAME_MS)
            compose.onRoot().captureToImage()
        }
    }

    @Test
    fun `the bezel turns the list of pets`() {
        show()
        navigator.open(Route.PickPet("pocket:color"))
        settle()
        compose.onNodeWithContentDescription("Classic").assertExists()
        compose.onRoot().performRotaryScrollInput { rotateToScrollVertically(60f) }
        settle()
        compose.onNodeWithContentDescription("Lizard").assertExists()
        compose.onRoot().performRotaryScrollInput { rotateToScrollVertically(-60f) }
        settle()
        compose.onNodeWithContentDescription("Classic").assertExists()
        compose.onRoot().performTouchInput { swipeUp() }
        settle()
        compose.onNodeWithContentDescription("Lizard").assertExists()
    }

    @Test
    fun `a kind with one pet asks for the name at once`() {
        show()
        navigator.open(Route.PickKind)
        settle()
        compose.onNodeWithContentDescription("Classic").performClick()
        settleUntil { navigator.current == Route.PickName("core:standard") }
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-watch-xhdpi")
    fun `pet preview on a small round watch`() {
        show()
        navigator.open(Route.PickPet("pocket:color"))
        settle()
        shootPreviews("small-pick-classic")
    }

    @Test
    fun `pet preview with large pixels`() {
        runBlocking { graph.updatePreferences { it.copy(largePixels = true) } }
        show()
        navigator.open(Route.PickPet("pocket:color"))
        settle()
        shootPreviews("large-pick-classic")
    }

    private fun vivid(prefix: String) {
        runBlocking {
            edit(DebugChange.SetRuleset("core:vivid"))
            edit(DebugChange.SetSpecies("classic:child"))
            edit(DebugChange.SetValue("poops", 0))
        }
        show()
        assertEquals("core:vivid", graph.repository.snapshot.value?.pet?.rulesetId)
        fun shootNeed(icon: String, vararg changes: Pair<String, Int>) {
            runBlocking {
                edit(DebugChange.SetSpecies("classic:adult"))
                changes.forEach { (name, value) -> edit(DebugChange.SetValue(name, value)) }
            }
            while (model.scenes.value.isNotEmpty()) model.scenes.value.size.let { left -> settleUntil { model.scenes.value.size < left } }
            settle()
            shoot("$prefix-vivid-$icon")
        }
        shootNeed("food", "hunger" to 0, "happy" to 15)
        shootNeed("flush", "hunger" to 15, "poops" to 1)
        shootNeed("game", "happy" to 0, "poops" to 0)
        shootNeed("discipline", "happy" to 15, "disciplineCall" to 1)
        shootNeed("medicine", "disciplineCall" to 0, "sickCounter" to 0)
        val morning = ActivePeriod(4 * 60, 12 * 60 + 15)
        runBlocking { DayKind.entries.forEach { graph.repository.submit(Action.SetActivePeriod(it, morning, "hours-$it")) } }
        settleUntil { graph.repository.snapshot.value?.pet?.asleep == true }
        shootNeed("light")
        model.care("classic:wake")
        settleUntil { model.scenes.value.isNotEmpty() }
        repeat(10) { settle() }
        shoot("$prefix-vivid-waking")
        settleUntil { model.scenes.value.isEmpty() }
        assertEquals(false, graph.repository.snapshot.value?.pet?.asleep)
        navigator.open(Route.Choice("lights"))
        settle()
        shoot("$prefix-vivid-lights")
    }

    @Test
    fun `classic pet in colour`() = vivid("watch5")

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-watch-xhdpi")
    fun `classic pet in colour on a small round watch`() = vivid("small")

    private fun rocket(prefix: String) {
        runBlocking { edit(DebugChange.SetValue("hunger", 9)) }
        show()
        model.play("classic:rocket") { navigator.open(Route.Play("classic:rocket")) }
        settleUntil { model.gamePlay != null }
        settle()
        val play = requireNotNull(model.gamePlay)
        repeat(20) { play.tick() }
        val middle = play.frame.toText(4)
        compose.onNodeWithContentDescription("Up").performTouchInput { down(center) }
        settle()
        assertNotEquals(middle.lines()[8].takeLast(7), play.frame.toText(4).lines()[8].takeLast(7))
        shoot("$prefix-rocket")
        val cues = generateSequence { play.tick() ?: GameCue() }.takeWhile { play.result == null }.mapNotNull { it.sound }.toList()
        assertEquals(setOf("classic:crash"), cues.toSet())
    }

    @Test
    fun `rocket`() = rocket("watch5")

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-watch-xhdpi")
    fun `rocket on a small round watch`() = rocket("small")

    @Test
    @Config(qualifiers = "w180dp-h180dp-notround-watch-xhdpi")
    fun `rocket on a square watch`() = rocket("square")

    @Test
    fun `farewell and names`() {
        runBlocking { edit(DebugChange.SetStage(Stage.DEAD)) }
        show()
        shoot("watch5-farewell")
        navigator.open(Route.PickName("core:standard"))
        settle()
        shoot("watch5-names")
    }

    @Test
    fun `the weekend gets its own hours`() {
        show()
        navigator.open(Route.Settings)
        navigator.open(Route.ActiveHours)
        settle()
        shoot("watch5-active-period")
        tap("Weekend")
        repeat(3) { tap("Later") }
        shoot("watch5-weekend-from")
        tap("Ok")
        repeat(2) { tap("Later") }
        shoot("watch5-weekend-to")
        navigator.back()
        settle()
        assertEquals(ActivePeriods(), graph.repository.snapshot.value?.pet?.activePeriods)
        tap("Ok")
        repeat(3) { tap("Later") }
        tap("Ok")
        val weekend = ActivePeriod(10 * 60 + 30, 90)
        settleUntil { graph.repository.snapshot.value?.pet?.activePeriods == ActivePeriods(weekend = weekend) }
        assertEquals(Route.ActiveHours, navigator.current)
        settle()
        shoot("watch5-active-period-changed")
    }

    private fun tap(label: String) {
        compose.onNode(hasContentDescription(label) and hasClickAction()).performClick()
        settle()
    }

    @Test
    fun `welcome`() {
        runBlocking { graph.updatePreferences { it.copy(welcomed = true, callsDeclined = false) } }
        show()
        shoot("watch5-welcome")
    }

    @Test
    fun `tapping the middle of the strip opens the food choice and feeding fills the hearts`() {
        show()
        compose.onNodeWithContentDescription("Food").performClick()
        settle()
        assertEquals(Route.Choice("food"), navigator.current)
        compose.onNodeWithContentDescription("Meal").performClick()
        settleUntil { graph.repository.snapshot.value?.pet?.hunger == 4 }
        settle()
        shoot("watch5-eating")
        assertEquals(Route.Home, navigator.current)
    }

    @Test
    fun `a game opens and plays`() {
        show()
        runBlocking { edit(DebugChange.SetValue("hunger", 9)) }
        model.play("classic:left-right") { navigator.open(Route.Play("classic:left-right")) }
        settleUntil { navigator.current == Route.Play("classic:left-right") }
        settle()
        shoot("watch5-game")
    }
}
