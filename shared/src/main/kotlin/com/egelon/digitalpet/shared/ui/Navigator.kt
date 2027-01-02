package com.egelon.digitalpet.shared.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.egelon.digitalpet.core.model.DayKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
sealed interface Route {
    @Serializable
    data object Home : Route

    @Serializable
    data object Care : Route

    @Serializable
    data class Choice(val group: String) : Route

    @Serializable
    data class Answers(val need: String) : Route

    @Serializable
    data class Play(val gameId: String) : Route

    @Serializable
    data object Status : Route

    @Serializable
    data object Settings : Route

    @Serializable
    data object ActiveHours : Route

    @Serializable
    data class AwakeFrom(val days: DayKind) : Route

    @Serializable
    data class AsleepBy(val days: DayKind, val from: Int) : Route

    @Serializable
    data object Looks : Route

    @Serializable
    data object More : Route

    @Serializable
    data object ConfirmPause : Route

    @Serializable
    data object ConfirmNewEgg : Route

    @Serializable
    data object PickKind : Route

    @Serializable
    data class PickPet(val screenId: String) : Route

    @Serializable
    data class PickName(val rulesetId: String) : Route
}

@Stable
class Navigator(val routes: SnapshotStateList<Route>) {
    val current: Route get() = routes.last()

    fun open(route: Route) {
        if (current != route) routes += route
    }

    fun back() {
        if (routes.size > 1) routes.removeAt(routes.lastIndex)
    }

    fun home() {
        if (routes.size > 1) routes.removeRange(1, routes.size)
    }

    companion object {
        private val serializer = ListSerializer(Route.serializer())

        val saver: Saver<Navigator, String> = Saver(
            save = { Json.encodeToString(serializer, it.routes.toList()) },
            restore = { Navigator(mutableStateListOf(*Json.decodeFromString(serializer, it).toTypedArray())) },
        )
    }
}

@Composable
fun rememberNavigator(): Navigator =
    rememberSaveable(saver = Navigator.saver) { Navigator(mutableStateListOf(Route.Home)) }
