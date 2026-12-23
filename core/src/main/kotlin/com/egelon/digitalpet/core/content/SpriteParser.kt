package com.egelon.digitalpet.core.content

import com.egelon.digitalpet.core.pixel.Sprite

class SpriteFormatException(val line: Int, message: String) : Exception(message)

object SpriteParser {
    private const val DIGITS = "0123456789abcdef"
    private const val TWO_CHARACTER_COLORS = 256

    fun parse(text: String, colors: Int): List<Sprite> {
        val cell = if (colors == TWO_CHARACTER_COLORS) 2 else 1
        val frames = mutableListOf<Sprite>()
        var rows = mutableListOf<IntArray>()

        fun finish(line: Int) {
            if (rows.isEmpty()) return
            val width = rows.first().size
            if (rows.any { it.size != width }) throw SpriteFormatException(line, "rows of different widths in one frame")
            frames += Sprite(width, rows.size, rows.flatMap { it.asList() }.toIntArray())
            rows = mutableListOf()
        }

        text.lines().forEachIndexed { index, raw ->
            val line = raw.trimEnd()
            when {
                line.startsWith("#") -> Unit
                line.isBlank() -> finish(index + 1)
                else -> rows += parseRow(line, cell, index + 1)
            }
        }
        finish(text.lines().size)
        if (frames.isEmpty()) throw SpriteFormatException(1, "no frames")
        return frames
    }

    private fun parseRow(line: String, cell: Int, number: Int): IntArray {
        if (line.length % cell != 0) throw SpriteFormatException(number, "incomplete pixel at the end of the row")
        return IntArray(line.length / cell) { x ->
            val pixel = line.substring(x * cell, x * cell + cell)
            if (pixel.all { it == '.' }) {
                Sprite.TRANSPARENT
            } else {
                pixel.fold(0) { value, char ->
                    val digit = DIGITS.indexOf(char)
                    if (digit < 0) throw SpriteFormatException(number, "unknown pixel '$char'")
                    value * DIGITS.length + digit
                }
            }
        }
    }

    fun write(value: Int, colors: Int): String = when {
        colors == TWO_CHARACTER_COLORS && value < 0 -> ".."
        colors == TWO_CHARACTER_COLORS -> "${DIGITS[value / DIGITS.length]}${DIGITS[value % DIGITS.length]}"
        value < 0 -> "."
        else -> DIGITS[value].toString()
    }
}
