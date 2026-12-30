package com.egelon.digitalpet.shared.reaction

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import com.egelon.digitalpet.core.content.SoundDef
import kotlinx.coroutines.delay

internal class Speaker(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)

    val isMuted: Boolean
        get() = audio.ringerMode != AudioManager.RINGER_MODE_NORMAL || STREAMS.any { audio.getStreamVolume(it) == 0 }

    suspend fun play(sound: SoundDef, usage: Int) {
        val samples = Synthesizer.render(sound)
        if (isMuted) return
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(Synthesizer.SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * Short.SIZE_BYTES)
                .build()
        } catch (error: UnsupportedOperationException) {
            Log.w("Speaker", "no audio output", error)
            return
        }
        try {
            track.write(samples, 0, samples.size)
            track.play()
            delay(samples.size * 1000L / Synthesizer.SAMPLE_RATE + TAIL_MS)
        } catch (error: IllegalStateException) {
            Log.w("Speaker", "could not play ${sound.id}", error)
        } finally {
            track.release()
        }
    }

    private companion object {
        const val TAIL_MS = 100L
        val STREAMS = listOf(AudioManager.STREAM_MUSIC, AudioManager.STREAM_NOTIFICATION)
    }
}
