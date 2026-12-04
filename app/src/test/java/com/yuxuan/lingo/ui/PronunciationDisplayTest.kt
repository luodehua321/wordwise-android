package com.yuxuan.lingo.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PronunciationDisplayTest {
    @Test fun relatedReadingsFollowAccentAndExplicitlyLabelFallbacks() {
        assertEquals("/kɑr/", PronunciationDisplay.related("/kɑr/", "/kɑː/", PronunciationAccent.US))
        assertEquals("/kɑː/", PronunciationDisplay.related("/kɑr/", "/kɑː/", PronunciationAccent.UK))
        assertEquals("英 /kɑː/", PronunciationDisplay.related("", "/kɑː/", PronunciationAccent.US))
        assertEquals("美 /kɑr/", PronunciationDisplay.related("/kɑr/", "", PronunciationAccent.UK))
        assertEquals("", PronunciationDisplay.related("", "", PronunciationAccent.US))
    }
    @Test fun readHeadwordDoesNotShowThePastTenseAsItsPrimaryReading() {
        assertEquals("/riːd/", PronunciationDisplay.primary("/riːd/, /red/"))
        assertEquals("/ˈɹɛd/", PronunciationDisplay.primary("/ˈɹɛd/"))
    }

    @Test fun windHeadwordSelectsTheCommonNounReadingWithoutAlteringSourceSymbols() {
        assertEquals("/wɪnd/", PronunciationDisplay.primary("/wɪnd/, /waɪnd/"))
        assertEquals("/ˈwaɪnd/", PronunciationDisplay.primary("/ˈwaɪnd/"))
    }

    @Test fun ipaDisplayPreservesOriginalConsonants() {
        assertEquals("/ɹɪˈtɜɹn/", PronunciationDisplay.primary("/ɹɪˈtɜɹn/"))
        assertEquals("/kɑr/", PronunciationDisplay.primary("/kɑr/"))
        assertEquals("/fɪɫ/", PronunciationDisplay.primary("/fɪɫ/"))
    }

    @Test fun ipaDisplayPreservesRhoticVowels() {
        assertEquals("/ˈtiːtʃɚ/", PronunciationDisplay.primary("/ˈtiːtʃɚ/"))
        assertEquals("/ˈwɝd/", PronunciationDisplay.primary("/ˈwɝd/"))
        assertEquals("/ˌsaɪbɚsɪˈkjʊrəti/", PronunciationDisplay.primary("/ˌsaɪbɚsɪˈkjʊrəti/"))
        assertEquals("/kɑː/", PronunciationDisplay.primary("/kɑː/"))
    }

    @Test fun dictionaryAlternativesDisplayOnlyThePrimaryReading() {
        assertEquals("/ˈɹiɫi/", PronunciationDisplay.primary("/ˈɹiɫi/, /ˈɹɪɫi/"))
        assertEquals("/həˈɫoʊ/", PronunciationDisplay.primary(" /həˈɫoʊ/, /hɛˈɫoʊ/ "))
    }
    @Test fun britishVariantsInsideOnePairOfSlashesAlsoDisplayOnlyOneReading() {
        assertEquals("/ðə/", PronunciationDisplay.primary("/ðə, ði/"))
        assertEquals("/ænd/", PronunciationDisplay.primary("/ænd, ənd, ən/"))
    }
    @Test fun singlePronunciationsKeepTheirStressAndVowelSymbols() {
        assertEquals("/ˌkæɹəktəˈɹɪstɪkli/", PronunciationDisplay.primary("/ˌkæɹəktəˈɹɪstɪkli/"))
    }
    @Test fun legacyUnwrappedReadingsAndMissingValuesAreSafe() {
        assertEquals("ɹɛd", PronunciationDisplay.primary("ɹɛd; rɛd"))
        assertEquals("", PronunciationDisplay.primary("  "))
    }
}
