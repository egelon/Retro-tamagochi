package com.egelon.digitalpet.mobile

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import androidx.test.core.app.ApplicationProvider
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.DebugChange
import com.egelon.digitalpet.shared.CallNotifier
import com.egelon.digitalpet.shared.appGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class CallNotificationTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val graph = app.appGraph
    private val posted get() = app.getSystemService(NotificationManager::class.java).activeNotifications.map { it.notification }

    private fun need(vararg values: Pair<String, Int>) = runBlocking(Dispatchers.Default) {
        graph.clock = NoonClock
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        graph.repository.submit(Action.NewEgg("PIP", "egg"))
        graph.repository.submit(Action.Debug(DebugChange.SetSpecies("classic:child"), "species"))
        val calm = listOf("hunger" to 9, "happy" to 9, "poops" to 0, "asleep" to 0, "lightsOn" to 1)
        (calm + values).forEach { (name, value) ->
            graph.repository.submit(Action.Debug(DebugChange.SetValue(name, value), "$name-$value"))
        }
        graph.notifier.sync(requireNotNull(graph.repository.snapshot.value), notifiesHere = true)
    }

    @Test
    fun `a bored pet's notification opens the games and leaves the widget's tap alone`() {
        need("happy" to 0)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val widget = PendingIntent.getActivity(app, 0, CallNotifier.homeIntent(graph), flags)
        assertEquals("games", shadowOf(posted.single().contentIntent).savedIntent.getStringExtra(CallNotifier.OPEN))
        assertNull(shadowOf(widget).savedIntent.getStringExtra(CallNotifier.OPEN))
    }

    @Test
    fun `a sick and hungry pet's notification says so and offers medicine first`() {
        need("hunger" to 0, "sickCounter" to 0)
        assertEquals("Medicine", posted.single().actions.first().title.toString())
        assertEquals("Feeling sick! Hungry!", posted.single().extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test
    fun `a hungry pet's notification offers its quick care and goes away once fed`() {
        need("hunger" to 0)
        assertEquals(listOf("Meal", "Snack"), posted.single().actions.map { it.title.toString() })
        need("hunger" to 9, "hunger" to 8)
        assertEquals(0, posted.size)
    }
}
