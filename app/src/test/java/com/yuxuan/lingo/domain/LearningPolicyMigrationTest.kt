package com.yuxuan.lingo.domain

import org.junit.Assert.*
import org.junit.Test

class LearningPolicyMigrationTest {
    private val now = 1_800_000_000_000L
    private val day = 24 * 60 * 60_000L

    @Test fun formerTwoRecognitionCardsReturnGraduallyWithoutLosingTheirEvidence() {
        val old = ReviewProgress("legacy", correctCount = 2, consecutiveKnown = 2,
            firstSeenAt = now - 20 * day, lastReviewedAt = now - 10 * day,
            knownStreakStartedAt = now - 20 * day, masteredAt = now - 10 * day,
            nextReviewAt = Long.MAX_VALUE, lastAnsweredSequence = 12)
        val updated = LearningPolicyMigration.migrate(old, now)
        assertFalse(updated.isMastered)
        assertTrue(updated.nextReviewAt in now + day..now + 7 * day)
        assertEquals(old.copy(masteredAt = null, nextReviewAt = updated.nextReviewAt), updated)
        assertEquals(updated, LearningPolicyMigration.migrate(old, now))
    }

    @Test fun onlyGenuinelySpacedThreeRecognitionsRetainConsolidation() {
        val mature = ReviewProgress("mature", correctCount = 3, consecutiveKnown = 3,
            lastReviewedAt = now - day, knownStreakStartedAt = now - 3 * day, masteredAt = now - day)
        assertTrue(LearningPolicyMigration.migrate(mature, now).isMastered)
        assertFalse(LearningPolicyMigration.migrate(mature.copy(knownStreakStartedAt = now - day), now).isMastered)
        assertFalse(LearningPolicyMigration.migrate(mature.copy(consecutiveKnown = 1), now).isMastered)
    }

    @Test fun ordinaryOldSchedulesAreRecomputedFromTheLastAnswerAndCountsArePreserved() {
        val failed = ReviewProgress("failed", incorrectCount = 1, lastReviewedAt = now,
            lastUnknownAt = now, nextReviewAt = now + 100 * day)
        assertEquals(now + LearningScheduler.REVIEW_DELAY, LearningPolicyMigration.migrate(failed, now).nextReviewAt)
        val known = failed.copy(correctCount = 1, incorrectCount = 0, consecutiveKnown = 1, lastUnknownAt = null)
        assertEquals(now + LearningScheduler.KNOWN_REVIEW_DELAY, LearningPolicyMigration.migrate(known, now).nextReviewAt)
        assertEquals(ReviewProgress("empty"), LearningPolicyMigration.migrate(ReviewProgress("empty"), now))
    }

    @Test fun incompleteImportsCannotKeepAnInfiniteReviewDeadline() {
        val incomplete = ReviewProgress("imported", incorrectCount = 1, nextReviewAt = Long.MAX_VALUE)
        val updated = LearningPolicyMigration.migrate(incomplete, now)
        assertEquals(now + LearningScheduler.REVIEW_DELAY, updated.nextReviewAt)
        val scheduler = LearningScheduler({ updated.nextReviewAt })
        assertEquals(updated.nextReviewAt, scheduler.reviewEligibleAt(updated))
        assertEquals(incomplete.copy(nextReviewAt = updated.nextReviewAt), updated)
    }

    @Test fun missingTimestampsAndFutureClocksHaveFiniteDeterministicDeadlines() {
        val noTime = LearningPolicyMigration.migrate(ReviewProgress("no-time", incorrectCount = 1), now)
        assertEquals(now + LearningScheduler.REVIEW_DELAY, noTime.nextReviewAt)
        val future = ReviewProgress("future", correctCount = 2, lastReviewedAt = now + day)
        assertTrue(LearningPolicyMigration.migrate(future, now).nextReviewAt in now + 2 * day..now + 8 * day)
    }
}
