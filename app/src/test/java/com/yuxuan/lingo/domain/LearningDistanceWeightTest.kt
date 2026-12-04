package com.yuxuan.lingo.domain

import org.junit.Assert.*
import org.junit.Test

class LearningDistanceWeightTest {
    @Test fun symmetricInverseSquareWeightsAreCenteredAndSmoothAcrossFractions() {
        val atFive = (3..7).map { LearningDistanceWeight.weight(5.0, it) }
        assertEquals(listOf(1.0 / 9.0, 1.0 / 3.0, 1.0, 1.0 / 3.0, 1.0 / 9.0), atFive)
        assertEquals(atFive[0], atFive[4], 1e-12)
        assertEquals(atFive[1], atFive[3], 1e-12)
        assertTrue(atFive[2] > atFive[1] && atFive[1] > atFive[0])

        val atFiveHalf = (4..7).map { LearningDistanceWeight.weight(5.5, it) }
        assertEquals(listOf(1.0 / 5.5, 1.0 / 1.5, 1.0 / 1.5, 1.0 / 5.5), atFiveHalf)
        assertEquals(0.0, LearningDistanceWeight.weight(5.5, 3), 0.0)

        // Ensure no plateau between x.5 and (x+1).0.
        assertTrue(LearningDistanceWeight.weight(5.8, 6) > LearningDistanceWeight.weight(5.5, 6))
        assertTrue(LearningDistanceWeight.weight(5.8, 5) < LearningDistanceWeight.weight(5.5, 5))
    }

    @Test fun maximumDistanceAndInvalidLevels() {
        for (i in 0..900) {
            val level = 1.0 + i / 100.0
            for (grade in 1..10) if (LearningDistanceWeight.weight(level, grade) > 0)
                assertTrue(kotlin.math.abs(level - grade) <= 2.0)
        }
        assertFalse(LearningDistanceWeight.isNewEligible(5.0001, 3))
        assertFalse(LearningDistanceWeight.isNewEligible(5.0, 0))
        assertEquals(3.0, LearningDistanceWeight.safeLevel(Double.NaN), 0.0)
        assertEquals(1.0, LearningDistanceWeight.safeLevel(-10.0), 0.0)
        assertEquals(10.0, LearningDistanceWeight.safeLevel(100.0), 0.0)
    }

    @Test fun weightedDrawNormalizesAndHandlesEmptyOrZero() {
        assertEquals(0, LearningDistanceWeight.drawIndex(listOf(.1, .4, .4, .1), .099))
        assertEquals(1, LearningDistanceWeight.drawIndex(listOf(.1, .4, .4, .1), .1))
        assertEquals(3, LearningDistanceWeight.drawIndex(listOf(.1, .4, .4, .1), .999))
        assertNull(LearningDistanceWeight.drawIndex(emptyList(), .5))
        assertNull(LearningDistanceWeight.drawIndex(listOf(0.0, 0.0), .5))
    }
}
