package com.yuxuan.lingo

import android.app.Application
import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yuxuan.lingo.domain.*
import com.yuxuan.lingo.feedback.FeedbackPreferences
import com.yuxuan.lingo.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

@RunWith(AndroidJUnit4::class)
class TemporalAndMistakeRegressionTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val zone = ZoneId.of("Asia/Shanghai")
    private val word = Word("apple", "apple", "/ˈæpəl/", "n.", "苹果", 1, 1)
    private fun timestamp(hour: Int, minute: Int, second: Int): Long =
        LocalDateTime.of(2026, 10, 25, hour, minute, second).atZone(zone).toInstant().toEpochMilli()

    @Test fun dueCountAndMistakeLabelRefreshWhileReadingWithoutAnAnswerOrDatabasePolling() {
        val now = AtomicLong(timestamp(12, 0, 0))
        val last = now.get() - LearningScheduler.REVIEW_DELAY + 1_000L
        val repository = SnapshotRepository(now, last)
        withModel(repository, now) { model ->
            ready(model)
            assertEquals(0, model.state.value.dueCount)
            assertEquals("待巩固 · 间隔未到", model.state.value.mistakes.single().nextReviewLabel)
            val currentWord = model.state.value.currentWord
            val reads = repository.snapshotCalls
            instrumentation.runOnMainSync { model.setStudyForeground(true); now.addAndGet(1_000) }
            await { !model.state.value.isWorking && model.state.value.dueCount == 1 }
            assertEquals("待巩固 · 优先复习", model.state.value.mistakes.single().nextReviewLabel)
            assertEquals(currentWord, model.state.value.currentWord)
            assertEquals("The timer must not query storage every second", reads, repository.snapshotCalls)
            assertEquals(1, repository.nextCalls)
            assertEquals(1, repository.value.logs.size)
        }
    }

    @Test fun crossingMidnightRefreshesTodayAndWeekWithoutReplacingTheQuestion() {
        val now = AtomicLong(timestamp(23, 59, 59))
        val repository = SnapshotRepository(now, now.get() - 60_000L)
        withModel(repository, now) { model ->
            ready(model)
            assertEquals(1, model.state.value.stats.todayReviewed)
            assertEquals(1, model.state.value.stats.week.last().reviewed)
            val currentWord = model.state.value.currentWord
            instrumentation.runOnMainSync { model.setStudyForeground(true); now.addAndGet(2_000) }
            await { !model.state.value.isWorking && model.state.value.stats.todayReviewed == 0 }
            assertEquals(0, model.state.value.stats.week.last().reviewed)
            assertEquals(1, model.state.value.stats.week[5].reviewed)
            assertEquals(1, model.state.value.stats.totalReviewed)
            assertEquals(1, model.state.value.stats.streakDays)
            assertEquals(currentWord, model.state.value.currentWord)
            assertEquals(1, repository.nextCalls)
        }
    }

    @Test fun movingClockBackRecomputesEligibilityInsteadOfKeepingADueBadge() {
        val now = AtomicLong(timestamp(12, 0, 0))
        val repository = SnapshotRepository(now, now.get() - LearningScheduler.REVIEW_DELAY)
        withModel(repository, now) { model ->
            ready(model)
            assertEquals(1, model.state.value.dueCount)
            instrumentation.runOnMainSync { model.setStudyForeground(true); now.addAndGet(-1_000L) }
            await { !model.state.value.isWorking && model.state.value.dueCount == 0 }
            assertEquals("待巩固 · 间隔未到", model.state.value.mistakes.single().nextReviewLabel)
        }
    }

    @Test fun emptyReviewSessionResumesWhenItsFirstWordBecomesDue() {
        val now = AtomicLong(timestamp(12, 0, 0))
        val repository = SnapshotRepository(now, now.get() - LearningScheduler.REVIEW_DELAY + 2_000L)
        withModel(repository, now) { model ->
            ready(model)
            instrumentation.runOnMainSync { model.dispatch(AppAction.ReviewMistakes) }
            await { !model.state.value.isWorking && model.state.value.sessionComplete }
            assertNull(model.state.value.currentWord)
            val reads = repository.snapshotCalls
            instrumentation.runOnMainSync { model.setStudyForeground(true); now.addAndGet(2_000L) }
            await { !model.state.value.isWorking && model.state.value.currentWord != null }
            assertTrue(model.state.value.reviewMode)
            assertFalse(model.state.value.sessionComplete)
            assertEquals(1, model.state.value.dueCount)
            assertEquals(reads, repository.snapshotCalls)
        }
    }

    @Test fun returningFromBackgroundResumesAnEmptyDueSession() {
        val now = AtomicLong(timestamp(12, 0, 0))
        val repository = SnapshotRepository(now, now.get() - LearningScheduler.REVIEW_DELAY + 2_000L)
        withModel(repository, now) { model ->
            ready(model)
            instrumentation.runOnMainSync { model.dispatch(AppAction.ReviewMistakes) }
            await { !model.state.value.isWorking && model.state.value.sessionComplete }
            instrumentation.runOnMainSync { now.addAndGet(2_000L); model.refreshStats() }
            await { !model.state.value.isWorking && model.state.value.currentWord != null }
            assertTrue(model.state.value.reviewMode)
            assertFalse(model.state.value.sessionComplete)
        }
    }

    @Test fun mistakeFiltersIncludeWordsRecognisedMoreThanOnceAndShowTheirReviewStatus() {
        compose.setContent {
            LingoApp(AppUiState(isLoading = false, selectedTab = AppTab.MISTAKES,
                mistakes = listOf(
                    WordProgressUi(WordUi("apple", "apple", "难度 1 / 10"), 0, 5, 0),
                    WordProgressUi(WordUi("pear", "pear", "难度 1 / 10"), 2, 99, 2, "待巩固 · 间隔未到"),
                ))) { }
        }
        compose.onNodeWithText("尚未认识").performClick()
        compose.onNodeWithText("apple").assertIsDisplayed()
        compose.onNodeWithText("pear").assertDoesNotExist()
        compose.onNodeWithText("认识过").performClick()
        compose.onNodeWithText("pear").assertIsDisplayed()
        compose.onNodeWithText("待巩固 · 间隔未到").assertIsDisplayed()
        compose.onNodeWithText("认识率").assertIsDisplayed()
        compose.onNodeWithText("apple").assertDoesNotExist()
    }

    @Test fun learnedWordRemainsAccessibleAndCanBeRestoredAfterLeavingItsDetail() {
        val remembered = WordUi("pear", "pear", "难度 1 / 10", meaning = "梨")
        val state = mutableStateOf(AppUiState(isLoading = false, selectedTab = AppTab.MISTAKES,
            excludedWordIds = setOf("pear"), excludedWords = listOf(remembered)))
        var restored: String? = null
        compose.setContent {
            LingoApp(state.value) { action ->
                when (action) {
                    is AppAction.OpenWord -> state.value = state.value.copy(selectedWord = action.word)
                    is AppAction.UnmarkLearned -> {
                        restored = action.wordId
                        state.value = state.value.copy(excludedWordIds = emptySet(), excludedWords = emptyList(),
                            mistakes = listOf(WordProgressUi(remembered, 0, 1, 0)))
                    }
                    AppAction.DismissWord -> state.value = state.value.copy(selectedWord = null)
                    else -> Unit
                }
            }
        }
        compose.onNodeWithTag("learned-filter").performScrollTo().performClick()
        compose.onNodeWithText("pear").assertIsDisplayed().performClick()
        compose.onNodeWithText("撤销已学会").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals("pear", restored)
            assertTrue(state.value.excludedWordIds.isEmpty())
            assertTrue(state.value.excludedWords.isEmpty())
        }
    }

    private fun withModel(repository: SnapshotRepository, clock: AtomicLong, block: (MainViewModel) -> Unit) {
        val application = instrumentation.targetContext.applicationContext as Application
        val preferences = "temporal-test-${UUID.randomUUID()}"
        val models = ViewModelStore()
        lateinit var model: MainViewModel
        instrumentation.runOnMainSync {
            model = MainViewModel(application, repository, FeedbackPreferences(application, preferences), clock::get, { zone })
            models.put("subject", model)
        }
        try { block(model) } finally {
            instrumentation.runOnMainSync { models.clear() }
            application.deleteSharedPreferences(preferences)
        }
    }
    private fun ready(model: MainViewModel) = await {
        !model.state.value.isLoading && !model.state.value.isWorking && model.state.value.currentWord != null
    }
    private fun await(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 5_000
        while (!condition() && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(10)
        assertTrue("The time-sensitive state did not refresh", condition())
    }
    private inner class SnapshotRepository(private val clock: AtomicLong, answeredAt: Long) : LearningRepository {
        @Volatile var snapshotCalls = 0
        @Volatile var nextCalls = 0
        val value = LearningSnapshot(words = listOf(word),
            progress = listOf(ReviewProgress("apple", incorrectCount = 1, lastReviewedAt = answeredAt)),
            logs = listOf(AnswerLog(1, "apple", false, answeredAt)),
            profile = UserProfile(totalAnswers = 1, createdAt = clock.get()),
            calibration = CalibrationSession("complete", 0L, 1L, emptyList(), 0L))
        override suspend fun snapshot(): LearningSnapshot { snapshotCalls++; return value }
        override suspend fun nextWord(reviewOnly: Boolean): Word? {
            nextCalls++
            return if (reviewOnly) LearningScheduler(clock::get).nextWord(value, true) else word
        }
        override suspend fun answer(wordId: String, known: Boolean): AnswerResult = error("No answer expected")
        override suspend fun undoAnswer(result: AnswerResult) = error("No undo expected")
        override suspend fun answerCalibration(wordId: String, known: Boolean) = error("No calibration expected")
        override suspend fun updateProfile(name: String, dailyGoal: Int) = Unit
        override suspend fun recordStudyTime(startedAt: Long, durationMillis: Long) = Unit
        override suspend fun markLearned(wordId: String) = Unit
        override suspend fun unmarkLearned(wordId: String) = Unit
    }
}
