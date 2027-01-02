package com.egelon.digitalpet.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass
import com.egelon.digitalpet.shared.ui.Navigator
import com.egelon.digitalpet.shared.ui.PetMenu
import com.egelon.digitalpet.shared.ui.PetPhase
import com.egelon.digitalpet.shared.ui.PetUi
import com.egelon.digitalpet.shared.ui.PetViewModel
import com.egelon.digitalpet.shared.ui.Route
import com.egelon.digitalpet.shared.ui.game.GameScreen
import com.egelon.digitalpet.shared.ui.pet.PetPicker
import com.egelon.digitalpet.shared.ui.rememberNavigator
import com.egelon.digitalpet.shared.ui.retro.RetroScreen

@Composable
fun PhoneApp(
    model: PetViewModel,
    hinge: Hinge?,
    asked: String? = null,
    navigator: Navigator = rememberNavigator(),
    onAnswered: () -> Unit = {},
) {
    val shown by model.ui.collectAsStateWithLifecycle()
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { model.watchTheClock() } }
    val ui = shown ?: return
    LaunchedEffect(asked) {
        if (asked != null) PetMenu(model, navigator).open(ui, asked)
        onAnswered()
    }
    BackHandler(navigator.routes.size > 1) { navigator.back() }
    RetroScreen(ui.game, ui.preferences.look, ui.preferences.largePixels) {
        val size = WindowSizeClass.BREAKPOINTS_V2.computeWindowSizeClass(maxWidth.value, maxHeight.value)
        Panes(PhoneLayout.of(size, maxWidth > maxHeight, maxWidth >= NARROWEST_PANE * 2, hinge), ui, model, navigator)
    }
}

@Composable
private fun Panes(layout: PhoneLayout, ui: PetUi, model: PetViewModel, navigator: Navigator) {
    val holder = rememberSaveableStateHolder()
    val route = navigator.current
    val content: @Composable () -> Unit = {
        holder.SaveableStateProvider(route.toString()) { RoutePane(route, ui, model, navigator, layout) }
        DisposableEffect(route) { onDispose { if (route !in navigator.routes) holder.removeState(route.toString()) } }
    }
    val pet: @Composable () -> Unit = { PetPane(ui, model, navigator, isPetHere = route !is Route.Play) }
    when (layout) {
        PhoneLayout.Stacked -> when {
            route == Route.Home && ui.showsPet -> Stack(pet, content)
            else -> Safe(WindowInsetsSides.Horizontal + WindowInsetsSides.Vertical, Modifier.fillMaxSize(), content)
        }
        PhoneLayout.SideBySide -> when (route) {
            is Route.Play -> Safe(WindowInsetsSides.Horizontal + WindowInsetsSides.Vertical, Modifier.fillMaxSize(), content)
            else -> Row(Modifier.fillMaxSize()) {
                Safe(WindowInsetsSides.Start + WindowInsetsSides.Vertical, Modifier.weight(1f).fillMaxHeight(), pet)
                Safe(WindowInsetsSides.End + WindowInsetsSides.Vertical, Modifier.weight(1f).fillMaxHeight(), content)
            }
        }
        is PhoneLayout.Book -> Row(Modifier.fillMaxSize()) {
            Safe(WindowInsetsSides.Start + WindowInsetsSides.Vertical, Modifier.width(layout.hinge.left.toDp()).fillMaxHeight(), pet)
            Spacer(Modifier.width(layout.hinge.width.toDp()))
            Safe(WindowInsetsSides.End + WindowInsetsSides.Vertical, Modifier.weight(1f).fillMaxHeight(), content)
        }
        is PhoneLayout.Tabletop -> Column(Modifier.fillMaxSize()) {
            Safe(WindowInsetsSides.Horizontal + WindowInsetsSides.Top, Modifier.height(layout.hinge.top.toDp()).fillMaxWidth(), pet)
            Spacer(Modifier.height(layout.hinge.height.toDp()))
            Safe(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom, Modifier.weight(1f).fillMaxWidth(), content)
        }
    }
}

@Composable
private fun Stack(pet: @Composable () -> Unit, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val top = minOf(maxHeight * PET_SHARE, maxWidth * PET_ASPECT)
        Column {
            Safe(WindowInsetsSides.Horizontal + WindowInsetsSides.Top, Modifier.height(top).fillMaxWidth(), pet)
            Safe(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom, Modifier.weight(1f).fillMaxWidth(), content)
        }
    }
}

@Composable
private fun Safe(sides: WindowInsetsSides, modifier: Modifier, content: @Composable () -> Unit) {
    val insets = WindowInsets.safeDrawing.only(sides)
    Box(modifier.windowInsetsPadding(insets).consumeWindowInsets(insets)) { content() }
}

@Composable
private fun RoutePane(route: Route, ui: PetUi, model: PetViewModel, navigator: Navigator, layout: PhoneLayout) {
    when (route) {
        Route.Home -> HomeControls(ui, model, navigator, if (layout == PhoneLayout.Stacked) Alignment.TopCenter else Alignment.Center)
        is Route.Play -> {
            DisposableEffect(route) { onDispose { if (navigator.current != route) model.leaveGame() } }
            GameScreen(model, ui, onLeave = navigator::home)
        }
        Route.Status -> StatusPane(ui)
        is Route.PickPet -> PetPicker(route, ui, navigator)
        else -> MenuPane(route, ui, model, navigator)
    }
}

private val PetUi.showsPet: Boolean
    get() = notice == null && phase != PetPhase.WELCOME && phase != PetPhase.NO_PET

@Composable
private fun Int.toDp(): Dp = with(LocalDensity.current) { this@toDp.toDp() }

private val NARROWEST_PANE = 260.dp
private const val PET_SHARE = 0.5f
private const val PET_ASPECT = 0.9f
