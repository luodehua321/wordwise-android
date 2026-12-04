package com.yuxuan.lingo.speech

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class OfflineVoiceSelectionTest {
    private fun voice(name: String, locale: Locale, network: Boolean = false, features: Set<String> = emptySet()) =
        Voice(name, locale, Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, network, features)

    @Test fun prefersRequestedAccentAndNeverSelectsNetworkOrUninstalledVoices() {
        val us = voice("us", Locale.US)
        val uk = voice("uk", Locale.UK)
        val online = voice("online", Locale.US, true)
        val missing = voice("missing", Locale.US, features = setOf(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))
        assertEquals(us, selectOfflineVoice(listOf(uk, online, missing, us), "US"))
        assertEquals(uk, selectOfflineVoice(listOf(us, uk), "GB"))
        assertEquals(uk, selectOfflineVoice(listOf(uk), "US"))
        assertNull(selectOfflineVoice(listOf(online, missing, voice("zh", Locale.CHINA)), "US"))
    }
}
