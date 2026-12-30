package com.egelon.digitalpet.shared

import android.app.Application
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import com.egelon.digitalpet.shared.reaction.Speaker
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SpeakerTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val audio = app.getSystemService(AudioManager::class.java)
    private val speaker = Speaker(app)

    private fun muted(ringer: Int, media: Int, notification: Int): Boolean {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, media, 0)
        audio.setStreamVolume(AudioManager.STREAM_NOTIFICATION, notification, 0)
        audio.ringerMode = ringer
        return speaker.isMuted
    }

    @Test
    fun `sounds play only with the ringer on and the volume up`() {
        assertEquals(false, muted(AudioManager.RINGER_MODE_NORMAL, 5, 5))
        assertEquals(true, muted(AudioManager.RINGER_MODE_VIBRATE, 5, 5))
        assertEquals(true, muted(AudioManager.RINGER_MODE_SILENT, 5, 5))
        assertEquals(true, muted(AudioManager.RINGER_MODE_NORMAL, 0, 5))
        assertEquals(true, muted(AudioManager.RINGER_MODE_NORMAL, 5, 0))
    }
}
