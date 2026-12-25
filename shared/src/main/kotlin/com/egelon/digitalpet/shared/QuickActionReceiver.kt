package com.egelon.digitalpet.shared

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.egelon.digitalpet.core.model.Action
import java.util.UUID

class QuickActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val activityId = intent.getStringExtra(ACTIVITY_ID) ?: return
        handleAsync(context) {
            it.repository.submit(Action.Do(activityId, UUID.randomUUID().toString()), Origin.BACKGROUND)
        }
    }

    companion object {
        private const val ACTIVITY_ID = "activityId"

        fun intent(context: Context, activityId: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            activityId.hashCode(),
            Intent(context, QuickActionReceiver::class.java).setAction(activityId).putExtra(ACTIVITY_ID, activityId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
