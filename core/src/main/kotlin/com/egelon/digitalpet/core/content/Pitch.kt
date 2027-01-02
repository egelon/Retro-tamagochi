package com.egelon.digitalpet.core.content

import kotlin.math.pow

object Pitch {
    const val REST = "-"
    private val NOTE = Regex("([A-G])(#?)([1-8])")
    private val SEMITONES = mapOf("C" to 0, "D" to 2, "E" to 4, "F" to 5, "G" to 7, "A" to 9, "B" to 11)
    private const val A4_HERTZ = 440.0
    private const val A4_INDEX = 57

    fun hertz(pitch: String): Double? {
        val (letter, sharp, octave) = NOTE.matchEntire(pitch)?.destructured ?: return null
        val index = octave.toInt() * 12 + SEMITONES.getValue(letter) + sharp.length
        return A4_HERTZ * 2.0.pow((index - A4_INDEX) / 12.0)
    }
}
