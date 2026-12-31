package com.egelon.digitalpet.shared.ui.retro

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.egelon.digitalpet.core.model.HEARTS
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.heartsOf
import com.egelon.digitalpet.core.pixel.Sprite
import com.egelon.digitalpet.shared.GameContent

object PixelBitmaps {
    private const val ICON_GAP = 2

    fun pet(game: GameContent, pet: PetState, look: String?, pixel: Int): Bitmap =
        painter(game, pet, look).bitmap(game.homeView.picture(pet, 0).frame, pixel / game.artOf(pet).scale)

    fun petSquare(game: GameContent, pet: PetState, look: String?, pixel: Int): Bitmap =
        painter(game, pet, look).square(game.homeView.picture(pet, 0).frame, pixel / game.artOf(pet).scale)

    fun hearts(game: GameContent, pet: PetState, pixel: Int): Bitmap {
        val colors = RetroColors(game.theme)
        val icons = game.content.icons
        val rows = listOf(icons.getValue("food") to pet.hunger, icons.getValue("game") to pet.happy)
        val full = icons.getValue("heart")
        val empty = icons.getValue("heart-empty")
        val iconWidth = rows.maxOf { it.first.width } + ICON_GAP
        val rowHeight = rows.maxOf { it.first.height } + 1
        val width = iconWidth + HEARTS * (full.width + 1) - 1
        val bitmap = Bitmap.createBitmap(width * pixel, rowHeight * rows.size * pixel, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        rows.forEachIndexed { row, (icon, units) ->
            canvas.draw(icon, 0, row * rowHeight, pixel, colors.text)
            repeat(HEARTS) { index ->
                val isFull = index < heartsOf(units)
                val left = iconWidth + index * (full.width + 1)
                val top = row * rowHeight + (rowHeight - 1 - full.height) / 2
                canvas.draw(if (isFull) full else empty, left, top, pixel, if (isFull) colors.heart else colors.dim)
            }
        }
        return bitmap
    }

    private fun painter(game: GameContent, pet: PetState, look: String?): LcdPainter {
        val screen = game.screenOf(pet)
        return LcdPainter(screen, game.look(screen, look))
    }

    private fun Canvas.draw(sprite: Sprite, left: Int, top: Int, pixel: Int, color: Color) {
        val paint = Paint().apply { this.color = color.toArgb() }
        for (y in 0 until sprite.height) {
            for (x in 0 until sprite.width) {
                if (sprite[x, y] <= 0) continue
                val from = (left + x) * pixel.toFloat()
                val above = (top + y) * pixel.toFloat()
                drawRect(from, above, from + pixel, above + pixel, paint)
            }
        }
    }
}
