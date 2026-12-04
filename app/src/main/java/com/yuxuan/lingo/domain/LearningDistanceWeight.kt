package com.yuxuan.lingo.domain

import kotlin.math.abs

/** Nearby new words stay most likely; diagnostic calibration and reviews stay separate. */
internal object LearningDistanceWeight {
    const val MAX_DISTANCE = 2.0

    fun safeLevel(level: Double): Double =
        if (level.isFinite()) level.coerceIn(1.0, 10.0) else LearningScheduler.INITIAL_LEVEL

    fun isNewEligible(level: Double, difficulty: Int): Boolean {
        val distance = abs(difficulty - safeLevel(level))
        return difficulty in 1..10 && distance <= MAX_DISTANCE
    }

    /** Symmetric inverse-square distance weight centered at the current learner level. */
    fun weight(level: Double, difficulty: Int): Double {
        if (!isNewEligible(level, difficulty)) return 0.0
        val distance = abs(difficulty - safeLevel(level))
        return 1.0 / (1.0 + 2.0 * distance * distance)
    }

    /** Callers sort candidates by stable ID before drawing, so storage order cannot reroll. */
    fun drawIndex(weights: List<Double>, draw: Double): Int? {
        if (weights.isEmpty()) return null
        require(draw.isFinite() && draw >= 0.0 && draw < 1.0)
        require(weights.all { it.isFinite() && it >= 0.0 })
        val total = weights.sum()
        if (total == 0.0) return null
        var remaining = draw * total
        for (index in weights.indices) {
            remaining -= weights[index]
            if (remaining < 0.0) return index
        }
        return weights.indexOfLast { it > 0.0 } // Never return a zero-weight tail on rounding.
    }
}
