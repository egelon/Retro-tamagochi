package com.egelon.digitalpet.mobile

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.DebugChange
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.MINUTE_MS
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.shared.CallAlarmReceiver
import com.egelon.digitalpet.shared.PetClock
import com.egelon.digitalpet.shared.appGraph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(RobolectricTestRunner::class)
class WakeUpTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val graph = app.appGraph
    private val alarms = app.getSystemService(AlarmManager::class.java)
    private val clock = MovingClock()
    private val texts get() = app.getSystemService(NotificationManager::class.java).activeNotifications
        .map { it.notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString() }

    @Before
    fun allowAlarms() = ShadowAlarmManager.setCanScheduleExactAlarms(true)

    private fun raise(vararg values: Pair<String, Int>) = runBlocking(Dispatchers.Default) {
        graph.clock = clock
        graph.repository.submit(Action.NewEgg("PIP", "egg"))
        graph.repository.submit(Action.Debug(DebugChange.SetSpecies("classic:child"), "species"))
        val calm = listOf("hunger" to 15, "happy" to 15, "poops" to 0, "asleep" to 0, "lightsOn" to 1, "sickCounter" to 900)
        (calm + values).forEach { (name, value) ->
            graph.repository.submit(Action.Debug(DebugChange.SetValue(name, value), "$name-$value"))
        }
    }

    private fun wakeUp() {
        clock.time = requireNotNull(shadowOf(alarms).peekNextScheduledAlarm()).triggerAtMs
        CallAlarmReceiver().onReceive(app, Intent())
        Thread.sleep(SETTLE_MS)
    }

    @Test
    fun `the alarm wakes the app and posts the call`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        raise("hunger" to 1, "hungerTimer" to 5)
        assertEquals(emptyList<String>(), texts)
        wakeUp()
        assertEquals(listOf("Hungry!"), texts)
        assertTrue(alerts())
    }

    @Test
    fun `falling sick wakes the app and calls at once`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        raise("sickCounter" to 7)
        wakeUp()
        assertEquals(listOf("Feeling sick!"), texts)
        assertTrue(alerts())
    }

    @Test
    fun `a poop wakes the app and offers to clean it`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        raise("poopTimer" to 5)
        wakeUp()
        assertEquals(listOf("Needs cleaning!"), texts)
        assertTrue(alerts())
    }

    @Test
    fun `a dismissed call comes back only when the pet calls again`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        raise("hunger" to 1, "hungerTimer" to 5)
        wakeUp()
        app.getSystemService(NotificationManager::class.java).cancelAll()
        clock.time += MINUTE_MS
        runBlocking(Dispatchers.Default) { graph.repository.refresh() }
        assertEquals(emptyList<String>(), texts)
        runBlocking(Dispatchers.Default) { graph.repository.submit(Action.Debug(DebugChange.Raise(EventName.Called), "again")) }
        assertEquals(listOf("Hungry!"), texts)
    }

    @Test
    fun `no permission means no call and the app knows it`() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(graph.canCall)
        raise("hunger" to 1, "hungerTimer" to 5)
        wakeUp()
        assertEquals(emptyList<String>(), texts)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(graph.canCall)
        runBlocking(Dispatchers.Default) { graph.repository.refresh() }
        assertEquals(listOf("Hungry!"), texts)
    }

    @Test
    fun `a call missed in the evening stays silent at night`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        raise("hunger" to 1, "hungerTimer" to 5)
        clock.time += NIGHT_MS
        CallAlarmReceiver().onReceive(app, Intent())
        Thread.sleep(SETTLE_MS)
        assertEquals(emptyList<String>(), texts)
        wakeUp()
        assertEquals(1, texts.size)
        assertTrue(alerts())
    }

    @Test
    fun `a call goes away at the end of the period`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        raise("hunger" to 1, "hungerTimer" to 5)
        wakeUp()
        val posted = app.getSystemService(NotificationManager::class.java).activeNotifications.single().notification
        val end = System.currentTimeMillis() + posted.timeoutAfter
        assertEquals(NOON_MS + ACTIVE_AFTERNOON_MS, end.toDouble(), 10_000.0)
    }

    @Test
    fun `an open app never notifies, not even for the needs that are left`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        raise("hunger" to 1, "hungerTimer" to 5, "poops" to 2, "happy" to 0)
        wakeUp()
        assertEquals(1, texts.size)
        val screen = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertTrue(graph.isOpen)
        runBlocking(Dispatchers.Default) {
            graph.repository.refresh()
            assertEquals(emptyList<String>(), texts)
            graph.repository.submit(Action.Do("classic:meal", "meal"))
            assertEquals(emptyList<String>(), texts)
            graph.repository.submit(Action.Debug(DebugChange.Raise(EventName.Called), "open"))
            assertEquals(emptyList<String>(), texts)
        }
        screen.pause().stop()
        assertFalse(graph.isOpen)
        runBlocking(Dispatchers.Default) {
            graph.repository.submit(Action.Do("classic:flush", "flush"))
            assertEquals(emptyList<String>(), texts)
            graph.repository.submit(Action.Debug(DebugChange.Raise(EventName.Called), "closed"))
        }
        assertEquals(listOf("Bored!"), texts)
        screen.destroy()
    }

    private fun alerts(): Boolean {
        val manager = app.getSystemService(NotificationManager::class.java)
        val notification = manager.activeNotifications.single().notification
        val channel = manager.getNotificationChannel(notification.channelId)
        return channel.shouldVibrate() && channel.importance == NotificationManager.IMPORTANCE_HIGH &&
            notification.groupAlertBehavior == Notification.GROUP_ALERT_ALL
    }
}

private const val SETTLE_MS = 1_500L
private const val NOON_MS = 1_800_014_400_000
private const val NIGHT_MS = 11 * 3_600_000L
private const val ACTIVE_AFTERNOON_MS = 37_800_000.0

private class MovingClock : PetClock {
    var time = NOON_MS
    override val isSystem = true
    override fun now() = Now(time, 0)
    override fun systemTimeOf(epochMs: Long): Long = epochMs
    override fun reset() = Unit
}
