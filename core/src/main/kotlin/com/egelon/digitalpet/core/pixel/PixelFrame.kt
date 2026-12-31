package com.egelon.digitalpet.core.pixel

import com.egelon.digitalpet.core.content.SpriteParser

class Sprite(val width: Int, val height: Int, private val pixels: IntArray) {
    val colors: Set<Int> get() = pixels.filter { it != TRANSPARENT }.toSet()

    operator fun get(x: Int, y: Int): Int = pixels[y * width + x]

    fun enlarged(scale: Int, recolor: (Int) -> Int): Sprite = Sprite(
        width * scale,
        height * scale,
        IntArray(pixels.size * scale * scale) { index ->
            val value = this[index % (width * scale) / scale, index / (width * scale) / scale]
            if (value == TRANSPARENT) TRANSPARENT else recolor(value)
        },
    )

    companion object {
        const val TRANSPARENT = -1
    }
}

class PixelFrame(val width: Int, val height: Int, private val pixels: IntArray = IntArray(width * height)) {
    operator fun get(x: Int, y: Int): Int = pixels[y * width + x]

    operator fun set(x: Int, y: Int, value: Int) {
        if (x in 0 until width && y in 0 until height) pixels[y * width + x] = value
    }

    fun copy(): PixelFrame = PixelFrame(width, height, pixels.copyOf())

    fun fill(value: Int) = pixels.fill(value)

    fun draw(sprite: Sprite, left: Int, top: Int, mirrored: Boolean = false, recolor: (Int) -> Int = { it }) {
        for (y in 0 until sprite.height) {
            for (x in 0 until sprite.width) {
                val value = sprite[if (mirrored) sprite.width - 1 - x else x, y]
                if (value != Sprite.TRANSPARENT) set(left + x, top + y, recolor(value))
            }
        }
    }

    inline fun map(transform: (x: Int, y: Int) -> Int): PixelFrame {
        val result = PixelFrame(width, height)
        for (y in 0 until height) for (x in 0 until width) result[x, y] = transform(x, y)
        return result
    }

    fun toText(colors: Int): String = (0 until height).joinToString("\n") { y ->
        (0 until width).joinToString("") { x -> SpriteParser.write(this[x, y], colors) }
    }

    override fun equals(other: Any?): Boolean =
        other is PixelFrame && other.width == width && other.height == height && other.pixels.contentEquals(pixels)

    override fun hashCode(): Int = pixels.contentHashCode()

    companion object {
        private const val GREYS = 4

        fun inverted(value: Int, colors: Int): Int = when {
            colors == GREYS || value == 0 || value == colors - 1 -> colors - 1 - value
            else -> value
        }
    }
}
