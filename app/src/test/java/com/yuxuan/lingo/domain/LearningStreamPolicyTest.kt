package com.yuxuan.lingo.domain

import org.junit.Assert.*
import org.junit.Test

class LearningStreamPolicyTest {
    private val day = 24 * 60 * 60_000L

    @Test fun adaptiveReviewProbabilityRespondsToBacklogOverdueAndRecognition() {
        assertEquals(
            LearningStreamPolicy.DEFAULT_REVIEW_PROBABILITY,
            LearningStreamPolicy.reviewProbability(dueCount = 5, maxOverdueMillis = 0L, recentEvidence = emptyList()),
            0.0,
        )
        assertEquals(
            LearningStreamPolicy.HIGH_PRESSURE_REVIEW_PROBABILITY,
            LearningStreamPolicy.reviewProbability(dueCount = 20, maxOverdueMillis = 0L, recentEvidence = emptyList()),
            0.0,
        )
        assertEquals(
            LearningStreamPolicy.HIGH_PRESSURE_REVIEW_PROBABILITY,
            LearningStreamPolicy.reviewProbability(dueCount = 1, maxOverdueMillis = day, recentEvidence = emptyList()),
            0.0,
        )
        val struggling = List(8) { .70 to false }
        assertEquals(
            LearningStreamPolicy.HIGH_PRESSURE_REVIEW_PROBABILITY,
            LearningStreamPolicy.reviewProbability(dueCount = 1, maxOverdueMillis = 0L, recentEvidence = struggling),
            0.0,
        )
        val confident = List(8) { .70 to true }
        assertEquals(
            LearningStreamPolicy.LOW_PRESSURE_REVIEW_PROBABILITY,
            LearningStreamPolicy.reviewProbability(dueCount = 3, maxOverdueMillis = 0L, recentEvidence = confident),
            0.0,
        )
        // High backlog still overrides high recent recognition.
        assertEquals(
            LearningStreamPolicy.HIGH_PRESSURE_REVIEW_PROBABILITY,
            LearningStreamPolicy.reviewProbability(dueCount = 25, maxOverdueMillis = 0L, recentEvidence = confident),
            0.0,
        )
    }

    @Test fun streakGuardCapsConsecutiveNewAndReviewCards() {
        assertFalse(LearningStreamPolicy.chooseReview(.35, emptyList(), .35))
        assertTrue(LearningStreamPolicy.chooseReview(.35, emptyList(), .349999))
        assertTrue(LearningStreamPolicy.chooseReview(0.0, List(3) { LearningCardKind.NEW }, .99))
        assertFalse(LearningStreamPolicy.chooseReview(1.0, List(2) { LearningCardKind.REVIEW }, 0.0))
    }

    @Test fun reviewWeightHasPositiveBaseClampsErrorRateAndDecaysWithConsecutiveKnown() {
        assertEquals(1.0, LearningStreamPolicy.reviewWeight(0.0, 0), 0.0)
        assertEquals(2.0, LearningStreamPolicy.reviewWeight(.5, 0), 0.0)
        assertEquals(5.0, LearningStreamPolicy.reviewWeight(1.0, 0), 0.0)
        assertEquals(1.0, LearningStreamPolicy.reviewWeight(-1.0, 0), 0.0)
        assertEquals(5.0, LearningStreamPolicy.reviewWeight(2.0, 0), 0.0)
        assertTrue(LearningStreamPolicy.reviewWeight(1.0, 0, consecutiveKnown = 1) < LearningStreamPolicy.reviewWeight(1.0, 0, consecutiveKnown = 0))
        assertTrue(LearningStreamPolicy.reviewWeight(1.0, 0, consecutiveKnown = 2) < LearningStreamPolicy.reviewWeight(1.0, 0, consecutiveKnown = 1))
    }

    @Test fun reviewWeightCapsLatenessWithoutBreakingCooldown() {
        assertEquals(1.0, LearningStreamPolicy.reviewWeight(0.0, -day), 0.0)
        assertEquals(1.5, LearningStreamPolicy.reviewWeight(0.0, day / 2), 0.0)
        assertEquals(2.0, LearningStreamPolicy.reviewWeight(0.0, day), 0.0)
        assertEquals(3.0, LearningStreamPolicy.reviewWeight(0.0, 2 * day), 0.0)
        assertEquals(3.0, LearningStreamPolicy.reviewWeight(0.0, Long.MAX_VALUE), 0.0)
        assertEquals(15.0, LearningStreamPolicy.reviewWeight(1.0, Long.MAX_VALUE), 0.0)
    }
}
