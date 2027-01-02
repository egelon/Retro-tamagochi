package com.egelon.digitalpet.wear

import android.content.Context
import android.graphics.Bitmap
import androidx.concurrent.futures.SuspendToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.shared.Origin
import com.egelon.digitalpet.shared.R as SharedR
import com.egelon.digitalpet.shared.appGraph
import com.egelon.digitalpet.shared.ui.retro.PixelBitmaps
import com.google.common.util.concurrent.ListenableFuture
import java.io.ByteArrayOutputStream

class PetTileService : TileService() {
    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        SuspendToFutureAdapter.launchFuture {
            val pet = appGraph.repository.refresh(Origin.BACKGROUND).pet
            TileBuilders.Tile.Builder()
                .setResourcesVersion(versionOf(pet))
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout(pet)))
                .build()
        }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> = SuspendToFutureAdapter.launchFuture {
        val graph = appGraph
        val game = graph.content()
        val look = graph.preferences().look
        val resources = ResourceBuilders.Resources.Builder().setVersion(requestParams.version)
        (graph.repository.snapshot.value ?: graph.repository.refresh(Origin.BACKGROUND)).pet?.let { pet ->
            resources.addIdToImageMapping(PET, image(PixelBitmaps.pet(game, pet, look, PET_PIXEL)))
            resources.addIdToImageMapping(HEARTS, image(PixelBitmaps.hearts(game, pet, HEART_PIXEL)))
        }
        resources.build()
    }

    private fun layout(pet: PetState?): LayoutElementBuilders.LayoutElement {
        val open = ActionBuilders.LaunchAction.Builder().setAndroidActivity(
            ActionBuilders.AndroidActivity.Builder()
                .setPackageName(packageName)
                .setClassName(MainActivity::class.java.name)
                .build(),
        ).build()
        val clickable = ModifiersBuilders.Clickable.Builder().setId(PET).setOnClick(open).build()
        val column = LayoutElementBuilders.Column.Builder()
        if (pet == null) {
            column.addContent(LayoutElementBuilders.Text.Builder().setText(getString(SharedR.string.app_name)).build())
        } else {
            column.addContent(picture(PET, PET_WIDTH_DP, PET_HEIGHT_DP))
            column.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(GAP_DP)).build())
            column.addContent(picture(HEARTS, HEARTS_WIDTH_DP, HEARTS_HEIGHT_DP))
        }
        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(clickable).build())
            .addContent(column.build())
            .build()
    }

    private fun picture(id: String, width: Float, height: Float) = LayoutElementBuilders.Image.Builder()
        .setResourceId(id)
        .setWidth(dp(width))
        .setHeight(dp(height))
        .setContentScaleMode(LayoutElementBuilders.CONTENT_SCALE_MODE_FIT)
        .build()

    private fun image(bitmap: Bitmap): ResourceBuilders.ImageResource {
        val png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, BEST_QUALITY, it) }.toByteArray()
        return ResourceBuilders.ImageResource.Builder().setInlineResource(
            ResourceBuilders.InlineImageResource.Builder()
                .setData(png)
                .setWidthPx(bitmap.width)
                .setHeightPx(bitmap.height)
                .build(),
        ).build()
    }

    private fun versionOf(pet: PetState?): String = "${pet?.lifeId}-${pet?.lastProcessedEpochMs}-${pet.hashCode()}"

    companion object {
        private const val PET = "pet"
        private const val HEARTS = "hearts"
        private const val PET_PIXEL = 9
        private const val HEART_PIXEL = 5
        private const val PET_WIDTH_DP = 144f
        private const val PET_HEIGHT_DP = 72f
        private const val HEARTS_WIDTH_DP = 105f
        private const val HEARTS_HEIGHT_DP = 50f
        private const val GAP_DP = 8f
        private const val BEST_QUALITY = 100

        fun requestUpdate(context: Context) = getUpdater(context).requestUpdate(PetTileService::class.java)
    }
}
