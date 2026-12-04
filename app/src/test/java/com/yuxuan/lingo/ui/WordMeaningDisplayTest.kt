package com.yuxuan.lingo.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class WordMeaningDisplayTest {
    private fun word(pos: String, meaning: String) = WordUi("id", "word", "", partOfSpeech = pos, meaning = meaning)
    @Test fun showsSavedPartOfSpeechWhenMeaningHasNone() {
        assertEquals("n.", word("n.", "苹果").additionalPartOfSpeech())
        assertEquals("prep. / adv.", word("prep. / adv.", "在……里面").additionalPartOfSpeech())
    }
    @Test fun doesNotDuplicateEmbeddedPartOfSpeechOrShowItWithoutMeaning() {
        assertEquals("", word("n.", "n. 苹果").additionalPartOfSpeech())
        assertEquals("", word("n. / v.", "n. 书\nv. 预订").additionalPartOfSpeech())
        assertEquals("", word("n.", "").additionalPartOfSpeech())
    }
}
