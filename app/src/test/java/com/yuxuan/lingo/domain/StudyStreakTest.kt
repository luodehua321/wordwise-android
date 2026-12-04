package com.yuxuan.lingo.domain

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class StudyStreakTest {
    private val today = LocalDate.of(2026, 10, 27)

    @Test fun yesterdayStreakRemainsUntilTodayEnds() {
        assertEquals(2, StudyStreak.days(setOf(today.minusDays(1), today.minusDays(2)), today))
    }

    @Test fun studyingTodayExtendsTheStreak() {
        assertEquals(3, StudyStreak.days(setOf(today, today.minusDays(1), today.minusDays(2)), today))
    }

    @Test fun aMissedFullDayBreaksTheStreak() {
        assertEquals(0, StudyStreak.days(setOf(today.minusDays(2)), today))
        assertEquals(1, StudyStreak.days(setOf(today, today.minusDays(2)), today))
    }

    @Test fun emptyAndFutureDatesDoNotCreateAStreak() {
        assertEquals(0, StudyStreak.days(emptySet(), today))
        assertEquals(0, StudyStreak.days(setOf(today.plusDays(1)), today))
    }
}
