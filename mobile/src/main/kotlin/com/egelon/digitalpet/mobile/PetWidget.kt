package com.egelon.digitalpet.mobile

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.widget.RemoteViews
import com.egelon.digitalpet.shared.CallNotifier
import com.egelon.digitalpet.shared.Origin
import com.egelon.digitalpet.shared.appGraph
import com.egelon.digitalpet.shared.handleAsync
import com.egelon.digitalpet.shared.ui.retro.PixelBitmaps

class PetWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = handleAsync(context) {
        it.repository.refresh(Origin.BACKGROUND)
        show(context)
    }

    companion object {
        private const val PET_PIXEL = 10
        private const val HEART_PIXEL = 6

        suspend fun show(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val widget = ComponentName(context, PetWidget::class.java)
            if (manager.getAppWidgetIds(widget).isEmpty()) return
            val graph = context.appGraph
            val game = graph.content()
            val open = PendingIntent.getActivity(
                context, 0, CallNotifier.homeIntent(graph), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val views = RemoteViews(context.packageName, R.layout.pet_widget)
            views.setOnClickPendingIntent(R.id.widget, open)
            graph.repository.snapshot.value?.pet?.let { pet ->
                views.setImageViewBitmap(R.id.pet, PixelBitmaps.pet(game, pet, graph.preferences().look, PET_PIXEL))
                views.setImageViewBitmap(R.id.hearts, PixelBitmaps.hearts(game, pet, HEART_PIXEL))
            }
            manager.updateAppWidget(widget, views)
        }
    }
}
