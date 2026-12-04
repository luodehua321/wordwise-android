package com.yuxuan.lingo.domain

internal enum class LearningCardKind { NEW, REVIEW }

/** Adaptive stream split and streak protection whenever both pools contain an eligible card. */
internal object LearningStreamPolicy {
    private const val DAY_MILLIS = 24 * 60 * 60_000L
    const val DEFAULT_REVIEW_PROBABILITY = .35
    const val HIGH_PRESSURE_REVIEW_PROBABILITY = .55
    const val LOW_PRESSURE_REVIEW_PROBABILITY = .25
    const val MAX_CONSECUTIVE_NEW = 3
    const val MAX_CONSECUTIVE_REVIEW = 2

    fun reviewProbability(
        dueCount: Int,
        maxOverdueMillis: Long,
        recentEvidence: List<Pair<Double, Boolean>>,
    ): Double {
        val adjustedRecognition = if (recentEvidence.size >= 8) {
            val residualSum = recentEvidence.sumOf { (expected, known) ->
                (if (known) 1.0 else 0.0) - expected
            }
            (.70 + residualSum / recentEvidence.size).coerceIn(0.0, 1.0)
        } else null

        return when {
            dueCount >= 20 || maxOverdueMillis >= DAY_MILLIS ||
                (adjustedRecognition != null && adjustedRecognition < .60) -> HIGH_PRESSURE_REVIEW_PROBABILITY
            dueCount < 8 && adjustedRecognition != null && adjustedRecognition >= .85 -> LOW_PRESSURE_REVIEW_PROBABILITY
            else -> DEFAULT_REVIEW_PROBABILITY
        }
    }

    fun chooseReview(
        reviewProbability: Double,
        recentKinds: List<LearningCardKind>,
        draw: Double,
    ): Boolean {
        require(draw.isFinite() && draw >= 0.0 && draw < 1.0)
        if (recentKinds.size >= MAX_CONSECUTIVE_NEW &&
            recentKinds.takeLast(MAX_CONSECUTIVE_NEW).all { it == LearningCardKind.NEW }) {
            return true
        }
        if (recentKinds.size >= MAX_CONSECUTIVE_REVIEW &&
            recentKinds.takeLast(MAX_CONSECUTIVE_REVIEW).all { it == LearningCardKind.REVIEW }) {
            return false
        }
        return draw < reviewProbability.coerceIn(0.0, 1.0)
    }

    /**
     * Positive weight for an eligible review. Historical errors decay as consecutive
     * spaced recognitions build up; lateness contributes 1..3 times up to 48 hours.
     * Cooldown enforcement happens before this function; it cannot make a card eligible.
     */
    fun reviewWeight(errorRate: Double, overdueMillis: Long, consecutiveKnown: Int = 0): Double {
        val error = errorRate.coerceIn(0.0, 1.0)
        val decay = when (consecutiveKnown.coerceAtLeast(0)) {
            0 -> 1.0
            1 -> .65
            2 -> .40
            else -> .25
        }
        val effectiveError = error * decay
        val overdueDays = overdueMillis.coerceAtLeast(0L).toDouble() / DAY_MILLIS
        return (1.0 + 4.0 * effectiveError * effectiveError) * (1.0 + overdueDays.coerceAtMost(2.0))
    }
}
