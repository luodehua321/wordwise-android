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
class ContentReviewV28Test {
    @Test fun packagedVocabularyLoadsReviewedExamplesAndTranslations() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "content-v28-${UUID.randomUUID()}.db"
        try {
            RoomLearningRepository(context, databaseName = name).use { repository ->
                val words = repository.snapshot().words.associateBy { it.id }
                val joblessness = words.getValue("joblessness")
                assertEquals(2, joblessness.examples.size)
                assertTrue(joblessness.examples.all { it.en.isNotBlank() && it.zh.isNotBlank() })
                assertTrue(words.getValue("acquit").examples.any { it.en.contains("for lack of evidence") && it.zh.contains("证据不足") })
                assertTrue(words.getValue("treadmill").examples.any { it.en.contains("after half an hour") && it.zh.contains("半小时") })
                assertTrue(words.getValue("niche").meaningZh.contains("利基市场"))
            }
        } finally { context.deleteDatabase(name) }
    }
}
