package com.egelon.digitalpet.shared

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.egelon.digitalpet.core.content.Haptic
import com.egelon.digitalpet.core.content.NeedDef
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.shared.reaction.vibrationPattern
import com.egelon.digitalpet.shared.ui.retro.PixelBitmaps
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CallNotifier(private val graph: AppGraph) {
    private val context = graph.context
    private val notifications = NotificationManagerCompat.from(context)

    private val syncing = Mutex()
    private var known: Calls? = null

    val isAllowed: Boolean
        get() = hasPermission && notifications.areNotificationsEnabled() &&
            notifications.getNotificationChannelCompat(CHANNEL)?.importance != NotificationManagerCompat.IMPORTANCE_NONE

    private val hasPermission: Boolean
        get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    suspend fun sync(snapshot: PetSnapshot, notifiesHere: Boolean, isCalling: Boolean = false): Boolean = syncing.withLock {
        val pet = snapshot.pet
        val isActive = pet?.activePeriods?.contains(snapshot.now) == true
        val calls = snapshot.needs.filter { isActive && it.second.notify != null }
        if (pet == null || calls.isEmpty() || !notifiesHere || !isAllowed) {
            known = null
            notifications.cancel(ID)
            return@withLock false
        }
        val end = pet.activePeriods.endAfter(snapshot.now)?.let(graph.clock::systemTimeOf)
        val current = Calls(pet.lifeId, end, calls.map { it.first }.toSet())
        if (graph.isOpen) {
            known = current
            notifications.cancel(ID)
            return@withLock false
        }
        if (!isCalling && (current == known || current.isPartOf(known) && !isPosted())) {
            known = current
            return@withLock false
        }
        val alerts = isCalling && graph.preferences().haptics
        if (!post(pet, calls.map { it.second }, alerts, end)) return@withLock false
        known = current
        alerts
    }

    private fun isPosted(): Boolean = notifications.activeNotifications.any { it.id == ID }

    private suspend fun post(pet: PetState, needs: List<NeedDef>, alerts: Boolean, endMs: Long?): Boolean {
        val game = graph.content()
        notifications.deleteNotificationChannel(SILENT_CHANNEL)
        notifications.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(game.text("ui:notification-channel"))
                .setSound(null, null)
                .setVibrationEnabled(true)
                .setVibrationPattern(vibrationPattern(Haptic.ATTENTION))
                .build(),
        )
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_call)
            .setLargeIcon(PixelBitmaps.petSquare(game, pet, graph.preferences().look, LARGE_ICON_PIXEL))
            .setContentTitle(pet.name)
            .setContentText(needs.joinToString(" ") { game.text(requireNotNull(it.notify)) })
            .setContentIntent(open(needs.first().open))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setSilent(!alerts)
        if (endMs != null) builder.setTimeoutAfter(maxOf(1, endMs - System.currentTimeMillis()))
        needs.flatMap { it.quickActions }.distinct().take(MAX_ACTIONS).forEach { activityId ->
            builder.addAction(0, game.text(activityId), QuickActionReceiver.intent(context, activityId))
        }
        return try {
            notifications.notify(ID, builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun open(screen: String?): PendingIntent = PendingIntent.getActivity(
        context,
        ID,
        homeIntent(graph).apply { if (screen != null) putExtra(OPEN, screen) },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private data class Calls(val lifeId: String, val endMs: Long?, val needs: Set<String>) {
        fun isPartOf(other: Calls?): Boolean =
            other != null && lifeId == other.lifeId && endMs == other.endMs && other.needs.containsAll(needs)
    }

    companion object {
        const val OPEN = "open"
        private const val CHANNEL = "pet-calls"
        private const val SILENT_CHANNEL = "calls"
        private const val ID = 1
        private const val MAX_ACTIONS = 3
        private const val LARGE_ICON_PIXEL = 8

        fun homeIntent(graph: AppGraph): Intent = Intent(graph.context, graph.profile.homeActivity)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
}
