package com.yuxuan.lingo.speech

import org.junit.Assert.*
import org.junit.Test

class VoiceNoticeTrackerTest {
    @Test fun repeatedFallbackOnlyNotifiesOnceUntilConditionChanges() {
        val notices = VoiceNoticeTracker()
        assertTrue(notices.shouldNotify("US:uk"))
        repeat(50) { assertFalse(notices.shouldNotify("US:uk")) }
        assertTrue(notices.shouldNotify("GB:missing"))
        assertFalse(notices.shouldNotify("GB:missing"))
        notices.clear()
        assertTrue(notices.shouldNotify("US:uk"))
    }

    @Test fun resumeRefreshOnlyRebuildsSingleAccentEnginesWhenReturningFromSettings() {
        assertFalse(shouldRefreshSpeechOnResume(SpeechStatus.UNKNOWN, returnedFromSettings = false))
        assertFalse(shouldRefreshSpeechOnResume(SpeechStatus.READY_BOTH, returnedFromSettings = false))
        assertFalse(shouldRefreshSpeechOnResume(SpeechStatus.READY_US_ONLY, returnedFromSettings = false))
        assertFalse(shouldRefreshSpeechOnResume(SpeechStatus.READY_UK_ONLY, returnedFromSettings = false))
        assertFalse(shouldRefreshSpeechOnResume(SpeechStatus.READY_GENERIC, returnedFromSettings = false))
        assertTrue(shouldRefreshSpeechOnResume(SpeechStatus.MISSING_VOICE, returnedFromSettings = false))
        assertTrue(shouldRefreshSpeechOnResume(SpeechStatus.ENGINE_UNAVAILABLE, returnedFromSettings = false))

        assertFalse(shouldRefreshSpeechOnResume(SpeechStatus.UNKNOWN, returnedFromSettings = true))
        assertTrue(shouldRefreshSpeechOnResume(SpeechStatus.READY_US_ONLY, returnedFromSettings = true))
        assertTrue(shouldRefreshSpeechOnResume(SpeechStatus.READY_UK_ONLY, returnedFromSettings = true))
        assertTrue(shouldRefreshSpeechOnResume(SpeechStatus.READY_GENERIC, returnedFromSettings = true))
        assertTrue(shouldRefreshSpeechOnResume(SpeechStatus.MISSING_VOICE, returnedFromSettings = true))
        assertTrue(shouldRefreshSpeechOnResume(SpeechStatus.ENGINE_UNAVAILABLE, returnedFromSettings = true))
    }
}
