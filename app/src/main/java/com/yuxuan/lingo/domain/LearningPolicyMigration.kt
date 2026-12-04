package com.yuxuan.lingo.domain

/** One-time reinterpretation of the former two-recognitions retirement policy. */
internal object LearningPolicyMigration {
    const val VERSION = "2"
    private const val DAY = 24 * 60 * 60_000L

    fun migrate(progress: ReviewProgress, now: Long): ReviewProgress {
        if (progress.answerCount == 0) return progress
        val last = progress.lastReviewedAt
        val start = progress.knownStreakStartedAt
        val consolidated = progress.masteredAt != null &&
            progress.consecutiveKnown >= LearningScheduler.MASTERY_STREAK &&
            last != null && start != null && last >= start && last - start >= LearningScheduler.MASTERY_MIN_SPAN
        // Formerly retired cards return gradually instead of flooding the first session.
        val wasRetired = progress.masteredAt != null || progress.correctCount >= 2
        val due = if (wasRetired) {
            maxOf(now, last ?: now) + (1L + Math.floorMod(progress.wordId.hashCode(), 7)) * DAY
        } else if (last != null) {
            val lastWasKnown = progress.correctCount > 0 &&
                (progress.consecutiveKnown > 0 || progress.lastUnknownAt == null || progress.lastUnknownAt < last)
            last + if (lastWasKnown) LearningScheduler.knownReviewInterval(progress.consecutiveKnown.coerceAtLeast(1))
                else LearningScheduler.REVIEW_DELAY
        } else {
            // Incomplete imports must not keep an effectively infinite review deadline.
            val horizon = now + LearningScheduler.knownReviewInterval(Int.MAX_VALUE)
            progress.nextReviewAt.takeIf { it in 1L..horizon } ?: (now + LearningScheduler.REVIEW_DELAY)
        }
        return progress.copy(masteredAt = progress.masteredAt.takeIf { consolidated }, nextReviewAt = due)
    }
}
