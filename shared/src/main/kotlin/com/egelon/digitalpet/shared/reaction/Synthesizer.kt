package com.egelon.digitalpet.shared.reaction

import com.egelon.digitalpet.core.content.Pitch
import com.egelon.digitalpet.core.content.SoundDef
import com.egelon.digitalpet.core.content.Wave
import kotlin.math.abs
import kotlin.random.Random

object Synthesizer {
    const val SAMPLE_RATE = 22_050
    private const val VOLUME = 0.35
    private const val EDGE_SAMPLES = 60

    fun render(sound: SoundDef): ShortArray {
        val lengths = sound.notes.map { it.lengthMs * SAMPLE_RATE / 1000 }
        val samples = ShortArray(lengths.sum())
        var start = 0
        sound.notes.zip(lengths).forEach { (note, length) ->
            if (note.pitch != Pitch.REST) {
                val noise = Random(start)
                var hiss = 1.0
                var half = 0
                val step = Pitch.hertz(note.pitch)!! / SAMPLE_RATE
                repeat(length) { index ->
                    val edge = minOf(index, length - index, EDGE_SAMPLES).toDouble() / EDGE_SAMPLES
                    val turn = (index * step * 2).toInt()
                    if (turn != half) {
                        half = turn
                        hiss = noise.nextDouble(-1.0, 1.0)
                    }
                    val value = level(sound.wave, index * step % 1.0, hiss) * edge * VOLUME
                    samples[start + index] = (value * Short.MAX_VALUE).toInt().toShort()
                }
            }
            start += length
        }
        return samples
    }

    private fun level(wave: Wave, phase: Double, hiss: Double): Double = when (wave) {
        Wave.SQUARE -> if (phase < 0.5) 1.0 else -1.0
        Wave.TRIANGLE -> 1 - 4 * abs(phase - 0.5)
        Wave.NOISE -> hiss
    }
}
