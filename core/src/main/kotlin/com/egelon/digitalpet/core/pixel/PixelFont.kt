package com.egelon.digitalpet.core.pixel

import com.egelon.digitalpet.core.content.FontDef

class PixelFont(val def: FontDef, private val glyphs: Map<Char, Sprite>) {
    val height: Int get() = def.height
    val lineHeight: Int get() = def.height + def.lineGap

    fun glyph(char: Char): Sprite? = glyphs[char] ?: glyphs[char.uppercaseChar()]

    fun missing(text: String): Set<Char> = text.filter { !it.isWhitespace() && glyph(it) == null }.toSet()

    fun width(text: String): Int {
        if (text.isEmpty()) return 0
        return text.sumOf { advance(it) } - def.spacing
    }

    fun advance(char: Char): Int = (glyph(char)?.width ?: SPACE_WIDTH) + def.spacing

    fun wrap(text: String, maxWidth: Int): List<String> = text.split('\n').flatMap { paragraph ->
        val lines = mutableListOf<String>()
        var line = ""
        for (word in paragraph.split(' ')) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (width(candidate) <= maxWidth || line.isEmpty()) {
                line = candidate
            } else {
                lines += line
                line = word
            }
        }
        lines + line
    }

    private companion object {
        const val SPACE_WIDTH = 2
    }
}
