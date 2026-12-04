package com.yuxuan.lingo.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AmericanLearnerIpaDataTest {
    @Test fun compactDictionaryLoadsLearnerIpaAndKeepsRelatedFallbackDistinct() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "ipa-${UUID.randomUUID()}.db"
        try {
            RoomLearningRepository(context, databaseName = name).use { repository ->
                val words = repository.snapshot().words.associateBy { it.id }
                assertEquals("/ˈmɪrəkəl/", words.getValue("miracle").pronunciationUs)
                assertEquals("/bʌt/", words.getValue("but").pronunciationUs.split(", ").first())
                assertEquals("/ˈtiːtʃər/", words.getValue("teacher").pronunciationUs.split(", ").first())
                assertEquals("/ðə/", words.getValue("the").pronunciationUs.split(", ").first())
                val related = context.assets.open("related_pronunciations.json").bufferedReader().use {
                    RelatedPronunciationCodec.read(it, words)
                }
                val unattested = requireNotNull(related["abominate"])
                assertEquals("", unattested.first)
                assertTrue(unattested.second.isNotBlank())
            }
        } finally { context.deleteDatabase(name) }
    }
}
