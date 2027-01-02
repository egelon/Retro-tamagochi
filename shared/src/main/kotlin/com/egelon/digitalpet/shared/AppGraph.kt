package com.egelon.digitalpet.shared

import android.app.Activity
import android.app.Application
import android.content.Context
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.shared.reaction.ReactionPlayer
import com.egelon.digitalpet.shared.sync.PetSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

interface AppGraphOwner {
    val graph: AppGraph
}

val Context.appGraph: AppGraph get() = (applicationContext as AppGraphOwner).graph

class AppProfile(
    val isWatch: Boolean,
    val appVersion: Int,
    val homeActivity: Class<out Activity>,
    val onPictureChanged: (Context) -> Unit,
)

class AppGraph(val context: Context, val profile: AppProfile) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    var clock: PetClock = SystemPetClock

    private val loaded = MutableStateFlow<GameContent?>(null)
    val content: StateFlow<GameContent?> = loaded.asStateFlow()

    private val preferencesStore = preferencesStore(context, scope)
    val preferences: StateFlow<AppPreferences?> = preferencesStore.data.stateIn(scope, SharingStarted.Eagerly, null)

    val repository = PetRepository(
        store = saveStore(context, scope),
        content = ::content,
        clock = { clock },
        allowDebug = BuildConfig.DEBUG,
        appVersion = profile.appVersion,
        afterChange = ::afterChange,
    )
    private val openApp = OpenApp(profile.homeActivity)
    val isOpen: Boolean get() = openApp.isOpen
    val alarm = CallAlarm(context)
    val notifier = CallNotifier(this)
    val reactions = ReactionPlayer(this)
    val sync = PetSync(this)

    @Volatile
    private var picture: Any? = null

    init {
        (context.applicationContext as Application).registerActivityLifecycleCallbacks(openApp)
        scope.launch { reload() }
    }

    suspend fun content(): GameContent = loaded.filterNotNull().first()

    suspend fun reload() {
        loaded.value = withContext(Dispatchers.IO) { GameContent.load(context) }
    }

    suspend fun preferences(): AppPreferences = preferences.filterNotNull().first()

    suspend fun updatePreferences(change: (AppPreferences) -> AppPreferences) {
        preferencesStore.updateData { change(it) }
        picture = null
        repository.refresh()
    }

    val canCall: Boolean get() = notifier.isAllowed && alarm.isExact

    fun soundOn(preferences: AppPreferences): Boolean = preferences.sound ?: !profile.isWatch

    private suspend fun afterChange(snapshot: PetSnapshot, outcome: Outcome?) {
        snapshot.pet?.let { alarm.schedule(clock.systemTimeOf(content().simulation.nextEventAt(it, snapshot.now))) }
        val notifiesHere = sync.notifiesHere()
        val buzzed = notifier.sync(snapshot, notifiesHere, isCalling = outcome != null && reactions.isCall(outcome))
        outcome?.let { reactions.play(it, silent = it.origin == Origin.BACKGROUND && !notifiesHere, buzzed) }
        val shown = snapshot.pet?.let(::pictureOf)
        if (shown != picture) {
            picture = shown
            profile.onPictureChanged(context)
        }
        sync.announce()
        sync.publish()
    }

    private fun pictureOf(pet: PetState): List<Any?> = with(pet) {
        listOf(lifeId, species, stage, hunger, happy, poops, sick, asleep, lightsOn, isPaused, isMisbehaving)
    }
}
