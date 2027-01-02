package com.egelon.digitalpet.mobile

import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.IntRect
import androidx.test.core.app.ApplicationProvider
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.DayKind
import com.egelon.digitalpet.core.model.DebugChange
import com.egelon.digitalpet.shared.appGraph
import com.egelon.digitalpet.shared.ui.Navigator
import com.egelon.digitalpet.shared.ui.PetViewModel
import com.egelon.digitalpet.shared.ui.Route
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhoneScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private val graph = ApplicationProvider.getApplicationContext<PhonePetApplication>().appGraph
    private val navigator = Navigator(mutableStateListOf(Route.Home))
    private val hinge = mutableStateOf<Hinge?>(null)
    private val model by lazy { PetViewModel(graph) }

    @Before
    fun raisePet() = runBlocking<Unit> {
        graph.clock = NoonClock
        graph.updatePreferences { it.copy(welcomed = true, callsDeclined = true) }
        graph.repository.submit(Action.NewEgg("PIP", UUID.randomUUID().toString()))
        edit(DebugChange.SetSpecies("classic:teen"))
        listOf("hunger" to 0, "happy" to 9, "poops" to 1, "asleep" to 0, "lightsOn" to 1).forEach { (name, value) ->
            edit(DebugChange.SetValue(name, value))
        }
    }

    private suspend fun edit(change: DebugChange) =
        graph.repository.submit(Action.Debug(change, UUID.randomUUID().toString()))

    private fun settle() {
        repeat(10) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(100)
        }
    }

    private fun shoot(name: String) {
        settle()
        val folder = File("build/screens").apply { mkdirs() }
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        folder.resolve("$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tour(prefix: String, fold: IntRect? = null, isVertical: Boolean = false) {
        hinge.value = fold?.let { Hinge(it, isVertical, separates = true) }
        compose.mainClock.autoAdvance = false
        compose.setContent { PhoneApp(model, hinge.value, navigator = navigator) }
        listOf(
            "home" to Route.Home,
            "food" to Route.Choice("food"),
            "settings" to Route.Settings,
            "active-period" to Route.ActiveHours,
            "asleep-by" to Route.AsleepBy(DayKind.WEEKDAYS, 420),
            "status" to Route.Status,
        ).forEach { (name, route) ->
            navigator.home()
            if (route != Route.Home) navigator.open(route)
            shoot("$prefix-$name")
            if (fold != null) nothingTouches(fold)
        }
        navigator.home()
        runBlocking { edit(DebugChange.SetValue("hunger", 8)) }
        model.play("classic:higher-lower") { navigator.open(Route.Play("classic:higher-lower")) }
        shoot("$prefix-game")
        if (fold != null) nothingTouches(fold)
        navigator.home()
        settle()
        model.play("classic:rocket") { navigator.open(Route.Play("classic:rocket")) }
        shoot("$prefix-rocket")
        assertEquals(2, listOf("Up", "Down").sumOf { compose.onAllNodesWithContentDescription(it).fetchSemanticsNodes().size })
        if (fold != null) nothingTouches(fold)
        navigator.home()
        runBlocking { edit(DebugChange.SetSpecies("pocket:adult")) }
        shoot("$prefix-colour-home")
        if (fold != null) nothingTouches(fold)
        model.play("classic:rocket") { navigator.open(Route.Play("classic:rocket")) }
        shoot("$prefix-colour-rocket")
        if (fold != null) nothingTouches(fold)
        navigator.home()
        runBlocking {
            edit(DebugChange.SetRuleset("core:vivid"))
            edit(DebugChange.SetSpecies("classic:adult-sage"))
        }
        shoot("$prefix-vivid-home")
        if (fold != null) nothingTouches(fold)
        navigator.open(Route.PickPet("pocket:color"))
        shoot("$prefix-pick-pet")
        if (fold != null) nothingTouches(fold)
        navigator.home()
    }

    private fun nothingTouches(fold: IntRect) {
        val nodes = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)).fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty())
        nodes.map { it.boundsInRoot }.forEach { bounds ->
            assertTrue("$bounds crosses $fold", bounds.right <= fold.left || bounds.left >= fold.right || bounds.bottom <= fold.top || bounds.top >= fold.bottom)
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h914dp-port-xhdpi")
    fun `cover screen, portrait`() = tour("cover-portrait")

    @Test
    @Config(qualifiers = "w914dp-h411dp-land-xhdpi")
    fun `cover screen, landscape`() = tour("cover-landscape")

    @Test
    @Config(qualifiers = "w720dp-h800dp-port-xhdpi")
    fun `main screen, portrait`() = tour("main-portrait")

    @Test
    @Config(qualifiers = "w800dp-h720dp-land-xhdpi")
    fun `main screen, landscape`() = tour("main-landscape")

    @Test
    @Config(qualifiers = "w720dp-h800dp-port-xhdpi")
    fun `half-folded as a book`() = tour("book", IntRect(710, 0, 730, 1600), isVertical = true)

    @Test
    @Config(qualifiers = "w800dp-h720dp-land-xhdpi")
    fun `half-folded on a table`() = tour("tabletop", IntRect(0, 710, 1600, 730))

    @Test
    @Config(qualifiers = "w360dp-h390dp-xhdpi")
    fun `split screen`() = tour("split")

    @Test
    @Config(qualifiers = "w280dp-h250dp-xhdpi")
    fun `small free-form window`() = tour("small-window")

    @Test
    @Config(qualifiers = "w720dp-h800dp-port-xhdpi")
    fun `folding keeps the open screen`() {
        compose.mainClock.autoAdvance = false
        compose.setContent { PhoneApp(model, hinge.value, navigator = navigator) }
        navigator.open(Route.Settings)
        settle()
        hinge.value = Hinge(IntRect(710, 0, 730, 1600), isVertical = true, separates = true)
        settle()
        hinge.value = null
        settle()
        assertEquals(Route.Settings, navigator.current)
    }

    @Test
    @Config(qualifiers = "w411dp-h914dp-port-xhdpi")
    fun `a cancelled time is forgotten`() {
        compose.mainClock.autoAdvance = false
        compose.setContent { PhoneApp(model, hinge.value, navigator = navigator) }
        settle()
        repeat(2) {
            navigator.open(Route.AwakeFrom(DayKind.WEEKDAYS))
            settle()
            compose.onNodeWithContentDescription("9am").assertExists()
            compose.onNodeWithContentDescription("Earlier").performClick()
            settle()
            compose.onNodeWithContentDescription("8:30am").assertExists()
            navigator.back()
            settle()
        }
    }
}
