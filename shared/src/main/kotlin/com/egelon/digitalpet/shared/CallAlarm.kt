package com.egelon.digitalpet.shared

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.launch

class CallAlarm(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    val isExact: Boolean get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    fun schedule(systemTimeMs: Long) {
        val at = maxOf(systemTimeMs, System.currentTimeMillis() + SHORTEST_WAIT_MS)
        try {
            if (isExact) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, wakeUp())
                return
            }
        } catch (_: SecurityException) {
        }
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, wakeUp())
    }

    private fun wakeUp(): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, CallAlarmReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private companion object {
        const val SHORTEST_WAIT_MS = 1_000L
    }
}

class CallAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = handleAsync(context) { graph ->
        graph.sync.pull()
        graph.repository.refresh(Origin.BACKGROUND)
    }
}

fun BroadcastReceiver.handleAsync(context: Context, work: suspend (AppGraph) -> Unit) {
    val pending = goAsync()
    val graph = context.appGraph
    graph.scope.launch {
        try {
            work(graph)
        } finally {
            pending.finish()
        }
    }
}
