package com.yuxuan.lingo.data

import com.yuxuan.lingo.domain.AnswerLog
import com.yuxuan.lingo.domain.CalibrationAnswer
import com.yuxuan.lingo.domain.CalibrationSession
import com.yuxuan.lingo.domain.DailyStudyTime
import com.yuxuan.lingo.domain.LearningSnapshot
import com.yuxuan.lingo.domain.ReviewProgress
import com.yuxuan.lingo.domain.UserProfile
import org.junit.Assert.*
import org.junit.Test

class LearningBackupCodecTest {
    @Test fun roundTripPreservesProfileProgressLogsStudyTimesExcludedAndCalibration() {
        val snapshot = LearningSnapshot(
            words = emptyList(),
            progress = listOf(
                ReviewProgress(
                    wordId = "apple",
                    correctCount = 3,
                    incorrectCount = 1,
                    consecutiveKnown = 2,
                    firstSeenAt = 1_700_000_000_000L,
                    lastReviewedAt = 1_700_086_400_000L,
                    lastUnknownAt = 1_700_000_000_000L,
                    knownStreakStartedAt = 1_700_003_600_000L,
                    masteredAt = null,
                    nextReviewAt = 1_700_172_800_000L,
                    lastAnsweredSequence = 2L,
                    retryAfterSequence = 2L,
                ),
                ReviewProgress(
                    wordId = "pear",
                    correctCount = 4,
                    incorrectCount = 0,
                    consecutiveKnown = 4,
                    firstSeenAt = 1_700_000_100_000L,
                    lastReviewedAt = 1_700_200_000_000L,
                    lastUnknownAt = null,
                    knownStreakStartedAt = 1_700_000_100_000L,
                    masteredAt = 1_700_200_000_000L,
                    nextReviewAt = 1_700_804_800_000L,
                    lastAnsweredSequence = 3L,
                    retryAfterSequence = 3L,
                ),
            ),
            logs = listOf(
                AnswerLog(1L, "apple", false, 1_700_000_000_000L),
                AnswerLog(2L, "apple", true, 1_700_086_400_000L),
                AnswerLog(3L, "pear", true, 1_700_200_000_000L),
            ),
            profile = UserProfile(
                name = "语萱 \"Hi\" \\ 🌱",
                dailyGoal = 35,
                level = 5.4321,
                totalAnswers = 3L,
                createdAt = 1_699_999_000_000L,
                resetCalibrationSinceSequence = 0L,
            ),
            studyTimes = listOf(
                DailyStudyTime("2026-10-23", 45_000L),
                DailyStudyTime("2026-10-24", 120_500L),
            ),
            calibration = CalibrationSession(
                id = "cal-123",
                startedAt = 1_699_999_100_000L,
                seed = -98765432101234L,
                wordIds = listOf("book", "water"),
                learningStartSequence = 0L,
                answers = listOf(
                    CalibrationAnswer("book", true, 1_699_999_200_000L),
                    CalibrationAnswer("water", false, 1_699_999_300_000L),
                ),
                targetSamples = 20,
            ),
            excludedWordIds = setOf("apple"),
        )

        val encoded = LearningBackupCodec.encode(snapshot, exportedAt = 1_700_999_000_000L)
        val decoded = LearningBackupCodec.decode(encoded)

        assertEquals(1_700_999_000_000L, decoded.exportedAt)
        assertEquals(snapshot.profile, decoded.profile)
        assertEquals(snapshot.progress, decoded.progress)
        assertEquals(snapshot.logs, decoded.logs)
        assertEquals(snapshot.studyTimes, decoded.studyTimes)
        assertEquals(snapshot.excludedWordIds, decoded.excludedWordIds)
        assertEquals(snapshot.calibration, decoded.calibration)
    }

    @Test fun supportsNullCalibrationAndNormalizesProfileBounds() {
        val snapshot = LearningSnapshot(
            words = emptyList(),
            progress = emptyList(),
            logs = emptyList(),
            profile = UserProfile(name = "   ", dailyGoal = 500, level = 3.0),
            calibration = null,
        )
        val decoded = LearningBackupCodec.decode(LearningBackupCodec.encode(snapshot, 100L))
        assertNull(decoded.calibration)
        assertEquals("学习者", decoded.profile.name)
        assertEquals(200, decoded.profile.dailyGoal)
    }

    @Test fun rejectsMalformedWrongFormatAndCorruptValues() {
        val valid = LearningBackupCodec.encode(
            LearningSnapshot(emptyList(), emptyList(), emptyList(), UserProfile()),
            exportedAt = 1L,
        )
        val badInputs = listOf(
            "",
            "{}",
            "$valid trailing",
            valid.replace("\"wordwise-backup\"", "\"other-app\""),
            valid.replace("\"version\":1", "\"version\":99"),
            valid.replace("\"studyTimes\":[]", "\"studyTimes\":[{\"date\":\"not-a-date\",\"elapsedMillis\":10}]"),
            valid.replace("\"studyTimes\":[]", "\"studyTimes\":[{\"date\":\"2026-10-23\",\"elapsedMillis\":-1}]"),
            valid.replace("\"logs\":[]", "\"logs\":[{\"sequence\":0,\"wordId\":\"apple\",\"known\":true,\"answeredAt\":1}]"),
            valid.replace("\"logs\":[]", "\"logs\":[{\"sequence\":1,\"wordId\":\"apple\",\"known\":true,\"answeredAt\":1},{\"sequence\":1,\"wordId\":\"pear\",\"known\":false,\"answeredAt\":2}]"),
            valid.replace("\"progress\":[]", "\"progress\":[{\"wordId\":\"apple\",\"correctCount\":-1,\"incorrectCount\":0,\"consecutiveKnown\":0}]"),
        )
        for (input in badInputs) {
            assertTrue("Expected decode failure for: $input", runCatching { LearningBackupCodec.decode(input) }.isFailure)
        }
    }
}
