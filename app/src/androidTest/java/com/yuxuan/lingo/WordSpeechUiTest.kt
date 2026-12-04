package com.yuxuan.lingo

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yuxuan.lingo.ui.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WordSpeechUiTest {
    @get:Rule val compose = createComposeRule()
    private val word = WordUi("apple", "apple", "1级", americanIpa = "/ˈæpəl/")

    @Test fun cardSpeaksSelectedAccentEvenWhenIpaIsMissing() {
        val spoken = mutableListOf<Pair<String, PronunciationAccent>>()
        compose.setContent {
            LingoApp(AppUiState(isLoading = false, currentWord = word.copy(americanIpa = ""),
                feedback = FeedbackUi(pronunciationAccent = PronunciationAccent.UK)),
                onSpeak = { text, accent -> spoken.add(text to accent) }, onAction = {})
        }
        compose.runOnIdle { assertEquals(listOf("apple" to PronunciationAccent.UK), spoken) }
        compose.onNodeWithTag("speak-apple").assertDoesNotExist()
        compose.onNodeWithTag("wordCard").performClick()
        compose.runOnIdle { assertEquals(listOf("apple" to PronunciationAccent.UK, "apple" to PronunciationAccent.UK), spoken) }
    }

    @Test fun newStudyWordsPlayOnceWithoutRepeatingOnRecompositionOrNavigation() {
        val state = mutableStateOf(AppUiState(isLoading = false, currentWord = word))
        val spoken = mutableListOf<Pair<String, PronunciationAccent>>()
        compose.setContent {
            LingoApp(state.value, onSpeak = { text, accent -> spoken.add(text to accent) }, onAction = {})
        }
        compose.runOnIdle { assertEquals(listOf("apple" to PronunciationAccent.US), spoken) }
        compose.runOnIdle { state.value = state.value.copy(answerIsKnown = true) }
        compose.runOnIdle { state.value = state.value.copy(selectedTab = AppTab.PROFILE) }
        compose.runOnIdle { state.value = state.value.copy(selectedTab = AppTab.LEARN) }
        compose.runOnIdle { assertEquals(1, spoken.size) }
        compose.runOnIdle {
            state.value = state.value.copy(currentWord = word.copy(wordId = "book", word = "book"),
                answerIsKnown = null, sessionPosition = 2,
                feedback = FeedbackUi(pronunciationAccent = PronunciationAccent.UK))
        }
        compose.runOnIdle { assertEquals(listOf("apple" to PronunciationAccent.US, "book" to PronunciationAccent.UK), spoken) }
        compose.onNodeWithTag("wordCard").performClick()
        compose.runOnIdle { assertEquals(3, spoken.size) }
    }

    @Test fun hiddenStudyWordWaitsUntilStudyScreenIsVisible() {
        val state = mutableStateOf(AppUiState(isLoading = false, selectedTab = AppTab.PROFILE, currentWord = word))
        val spoken = mutableListOf<String>()
        compose.setContent { LingoApp(state.value, onSpeak = { text, _ -> spoken.add(text) }, onAction = {}) }
        compose.runOnIdle { assertEquals(emptyList<String>(), spoken); state.value = state.value.copy(selectedTab = AppTab.LEARN) }
        compose.runOnIdle { assertEquals(listOf("apple"), spoken) }
    }

    @Test fun detailSpeaksWord() {
        var spoken = ""
        compose.setContent {
            LingoApp(AppUiState(isLoading = false, selectedWord = word),
                onSpeak = { text, _ -> spoken = text }, onAction = {})
        }
        compose.onNodeWithTag("speak-apple").performClick()
        compose.runOnIdle { assertEquals("apple", spoken) }
    }

    @Test fun mistakeSpeakDoesNotOpenDetails() {
        var spoken = ""
        var actions = 0
        compose.setContent {
            LingoApp(AppUiState(isLoading = false, selectedTab = AppTab.MISTAKES,
                mistakes = listOf(WordProgressUi(word, 0, 1, 0))),
                onSpeak = { text, _ -> spoken = text }, onAction = { actions++ })
        }
        compose.onNodeWithTag("speak-apple").performClick()
        compose.runOnIdle { assertEquals("apple", spoken); assertEquals(0, actions) }
    }
}
