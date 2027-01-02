package com.egelon.digitalpet.wear

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.PhotoImageComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.egelon.digitalpet.shared.CallNotifier
import com.egelon.digitalpet.shared.Origin
import com.egelon.digitalpet.shared.R as SharedR
import com.egelon.digitalpet.shared.appGraph
import com.egelon.digitalpet.shared.ui.retro.PixelBitmaps

class PetComplicationService : SuspendingComplicationDataSourceService() {
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val graph = appGraph
        val pet = graph.repository.refresh(Origin.BACKGROUND).pet ?: return null
        val picture = PixelBitmaps.petSquare(graph.content(), pet, graph.preferences().look, PIXEL)
        return data(request.complicationType, picture)
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        data(type, Icon.createWithResource(this, R.drawable.tile_preview))

    private fun data(type: ComplicationType, picture: Bitmap): ComplicationData? = data(type, Icon.createWithBitmap(picture))

    private fun data(type: ComplicationType, icon: Icon): ComplicationData? {
        val description = PlainComplicationText.Builder(getString(SharedR.string.app_name)).build()
        val open = PendingIntent.getActivity(
            this, 0, CallNotifier.homeIntent(appGraph), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return when (type) {
            ComplicationType.SMALL_IMAGE ->
                SmallImageComplicationData.Builder(SmallImage.Builder(icon, SmallImageType.PHOTO).build(), description)
                    .setTapAction(open)
                    .build()
            ComplicationType.PHOTO_IMAGE ->
                PhotoImageComplicationData.Builder(icon, description).setTapAction(open).build()
            else -> null
        }
    }

    companion object {
        private const val PIXEL = 6

        fun requestUpdate(context: Context) = ComplicationDataSourceUpdateRequester
            .create(context, ComponentName(context, PetComplicationService::class.java))
            .requestUpdateAll()
    }
}
