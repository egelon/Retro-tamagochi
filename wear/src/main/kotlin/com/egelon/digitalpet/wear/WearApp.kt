package com.egelon.digitalpet.wear

import android.os.Build
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.foundation.BasicSwipeToDismissBox
import androidx.wear.compose.foundation.edgeSwipeToDismiss
import androidx.wear.compose.foundation.rememberSwipeToDismissBoxState
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.navigation3.rememberSwipeDismissableSceneStrategy
import com.egelon.digitalpet.shared.ui.MenuScreen
import com.egelon.digitalpet.shared.ui.Navigator
import com.egelon.digitalpet.shared.ui.NoticeScreen
import com.egelon.digitalpet.shared.ui.PetMenu
import com.egelon.digitalpet.shared.ui.PetPhase
import com.egelon.digitalpet.shared.ui.PetUi
import com.egelon.digitalpet.shared.ui.PetViewModel
import com.egelon.digitalpet.shared.ui.Route
import com.egelon.digitalpet.shared.ui.WelcomeScreen
import com.egelon.digitalpet.shared.ui.pet.PetPicker
import com.egelon.digitalpet.shared.ui.rememberNavigator
import com.egelon.digitalpet.shared.ui.retro.RetroScreen

@Composable
fun WearApp(
    model: PetViewModel,
    isAmbient: Boolean,
    asked: String? = null,
    navigator: Navigator = rememberNavigator(),
    onAnswered: () -> Unit = {},
    onLeave: () -> Unit = {},
) {
    val shown by model.ui.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    if (!isAmbient) {
        LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { model.watchTheClock() } }
    }
    val ui = shown ?: return
    LaunchedEffect(asked) {
        if (asked != null) PetMenu(model, navigator).open(ui, asked)
        onAnswered()
    }
    RetroScreen(ui.game, ui.preferences.look, ui.preferences.largePixels) {
        if (isAmbient) {
            AmbientScreen(ui, model.now())
        } else {
            NavDisplay(
                backStack = navigator.routes,
                onBack = navigator::back,
                sceneStrategies = listOf(rememberSwipeDismissableSceneStrategy()),
                entryProvider = { route ->
                    NavEntry(route) {
                        val current by model.ui.collectAsStateWithLifecycle()
                        Screen(route, current ?: return@NavEntry, model, navigator, onLeave)
                    }
                },
            )
        }
    }
}

@Composable
private fun Screen(route: Route, ui: PetUi, model: PetViewModel, navigator: Navigator, onLeave: () -> Unit) {
    when (route) {
        Route.Home -> EdgeSwipe(onLeave) { Home(ui, model, navigator) }
        Route.Status -> StatusPager(ui)
        is Route.Play -> GamePage(route, ui, model, navigator)
        is Route.PickPet -> PetPicker(route, ui, navigator) { turnsBySteps(enabled = true, it) }
        else -> {
            val list = rememberLazyListState()
            MenuScreen(route, ui, model, navigator, list, Modifier.turnsWith(list))
        }
    }
}

@Composable
private fun Home(ui: PetUi, model: PetViewModel, navigator: Navigator) {
    val list = rememberLazyListState()
    val turning = Modifier.turnsWith(list)
    var seen by rememberSaveable { mutableStateOf(false) }
    val notice = ui.notice
    when {
        ui.phase == PetPhase.WELCOME -> WelcomeScreen(ui, model, list, turning)
        notice != null && !seen -> NoticeScreen(notice, ui, model, list, turning) { seen = true }
        ui.phase == PetPhase.NO_PET -> MenuScreen(Route.PickKind, ui, model, navigator, list, turning)
        ui.phase == PetPhase.DEAD -> FarewellScreen(ui, model, navigator, list, turning)
        ui.phase == PetPhase.PAUSED -> PausedScreen(ui, model)
        else -> HomeScreen(ui, model, navigator)
    }
}

@Composable
internal fun Modifier.turnsWith(list: LazyListState): Modifier {
    val focus = remember { FocusRequester() }
    return requestFocusOnHierarchyActive().rotaryScrollable(RotaryScrollableDefaults.behavior(list), focus)
}

@Composable
private fun EdgeSwipe(onLeave: () -> Unit, content: @Composable () -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
        content()
        return
    }
    val state = rememberSwipeToDismissBoxState()
    BasicSwipeToDismissBox(onDismissed = onLeave, state = state) { isBackground ->
        if (!isBackground) Box(Modifier.fillMaxSize().edgeSwipeToDismiss(state)) { content() }
    }
}
