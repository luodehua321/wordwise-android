package com.yuxuan.lingo.domain

import java.time.LocalDate

/** Today's unfinished day does not break yesterday's ongoing streak. */
internal object StudyStreak {
    fun days(studiedDates: Set<LocalDate>, today: LocalDate): Int {
        var cursor = if (today in studiedDates) today else today.minusDays(1)
        var count = 0
        while (cursor in studiedDates) {
            count++
            cursor = cursor.minusDays(1)
        }
        return count
    }
}
