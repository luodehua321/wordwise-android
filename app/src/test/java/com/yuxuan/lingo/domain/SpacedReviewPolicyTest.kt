package com.yuxuan.lingo.domain

import org.junit.Assert.*
import org.junit.Test

class SpacedReviewPolicyTest {
    private var now = 1_700_000_000_000L
    private val scheduler = LearningScheduler({ now })
    private val word = Word("sample", "sample", "/test/", "n.", "示例", 3, 1)
    private fun initial() = LearningSnapshot(listOf(word), emptyList(), emptyList(),
        UserProfile(createdAt = now), calibration = CalibrationSession("done", now, 1L, emptyList(), 0))
    private fun LearningSnapshot.answer(known: Boolean): LearningSnapshot {
        val result = scheduler.recordAnswer(this, word.id, known)
        return copy(profile = result.profile, logs = logs + result.log, progress = listOf(result.progress))
    }

    @Test fun successfulDueReviewsGrowFromAnHourToNinetyDayMaintenance() {
        var state = initial()
        val intervals = listOf(HOUR, DAY, 3 * DAY, 7 * DAY, 14 * DAY, 30 * DAY, 60 * DAY, 90 * DAY, 90 * DAY)
        intervals.forEachIndexed { index, interval ->
            state = state.answer(true)
            val progress = state.progress.single()
            assertEquals(index + 1, progress.consecutiveKnown)
            assertEquals(now + interval, scheduler.reviewEligibleAt(progress))
            if (index < 2) assertFalse(progress.isMastered) else assertTrue(progress.isMastered)
            now += interval - 1
            assertNull(scheduler.nextWord(state))
            now++
            assertEquals(word, scheduler.nextWord(state))
        }
    }

    @Test fun earlyRepeatedRecognitionDoesNotProduceSpacedEvidenceOrPostponeTheDeadline() {
        var state = initial().answer(true)
        val due = state.progress.single().nextReviewAt
        repeat(10) {
            now += 1_000
            state = state.answer(true)
            assertEquals(1, state.progress.single().consecutiveKnown)
            assertEquals(due, scheduler.reviewEligibleAt(state.progress.single()))
            assertFalse(state.progress.single().isMastered)
        }
        assertEquals(11, state.logs.size)
        now = due
        state = state.answer(true)
        assertEquals(2, state.progress.single().consecutiveKnown)
        assertFalse(state.progress.single().isMastered)
        now = state.progress.single().nextReviewAt
        state = state.answer(true)
        assertEquals(3, state.progress.single().consecutiveKnown)
        assertTrue(state.progress.single().isMastered)
    }

    @Test fun forgettingAConsolidatedWordReopensItAndRestartsTheShortInterval() {
        var state = initial().answer(true)
        repeat(2) {
            now = state.progress.single().nextReviewAt
            state = state.answer(true)
        }
        assertTrue(state.progress.single().isMastered)
        now = state.progress.single().nextReviewAt
        state = state.answer(false)
        val progress = state.progress.single()
        assertFalse(progress.isMastered)
        assertTrue(progress.isMistake)
        assertNull(progress.masteredAt)
        assertNull(progress.knownStreakStartedAt)
        assertEquals(0, progress.consecutiveKnown)
        assertEquals(now + LearningScheduler.REVIEW_DELAY, progress.nextReviewAt)
        now = progress.nextReviewAt
        assertEquals(word, scheduler.nextWord(state, reviewOnly = true))
    }

    @Test fun anEarlyRecognitionAfterForgettingKeepsTheFiveMinuteRetry() {
        var state = initial().answer(false)
        val retryAt = state.progress.single().nextReviewAt
        now += 1_000
        state = state.answer(true)
        assertEquals(0, state.progress.single().consecutiveKnown)
        assertNull(state.progress.single().knownStreakStartedAt)
        assertEquals(retryAt, scheduler.reviewEligibleAt(state.progress.single()))
        now = retryAt
        assertEquals(word, scheduler.nextWord(state, reviewOnly = true))
        state = state.answer(true)
        assertEquals(1, state.progress.single().consecutiveKnown)
        assertEquals(now + HOUR, state.progress.single().nextReviewAt)
    }

    @Test fun lifetimeCorrectCountsAloneDoNotCountAsSpacedMastery() {
        val historical = ReviewProgress(word.id, correctCount = 20, incorrectCount = 4)
        assertFalse(historical.isMastered)
        assertTrue(historical.isMistake)
        val state = initial().copy(progress = listOf(historical))
        assertEquals(word, scheduler.nextWord(state, reviewOnly = true))
    }

    @Test fun handExcludedConsolidatedWordsStayExcludedWhenTheirReviewBecomesDue() {
        var state = initial().answer(true)
        repeat(2) {
            now = state.progress.single().nextReviewAt
            state = state.answer(true)
        }
        now = state.progress.single().nextReviewAt
        assertEquals(word, scheduler.nextWord(state))
        state = state.copy(excludedWordIds = setOf(word.id))
        assertNull(scheduler.nextWord(state))
        assertEquals(0, scheduler.dueReviewCount(state))
    }

    companion object {
        private const val HOUR = 3_600_000L
        private const val DAY = 24 * HOUR
    }
}
