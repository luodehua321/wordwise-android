package com.yuxuan.lingo.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ContentReviewV31Test {
    @Test fun packagedDictionaryIncludesBilingualSentencesAndCorrectedMeanings() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "content-v31-${UUID.randomUUID()}.db"
        try {
            RoomLearningRepository(context, databaseName = name).use { repository ->
                val words = repository.snapshot().words.associateBy { it.id }
                assertEquals(2, words.getValue("parolee").examples.size)
                assertTrue(words.getValue("parolee").examples.all { it.en.isNotBlank() && it.zh.isNotBlank() })
                assertTrue(words.getValue("inability").examples.any { it.en.contains("attend the meeting") && it.zh.contains("无法出席") })
                assertTrue(words.getValue("leash").examples.any { it.en.contains("short leash") && it.zh.contains("牵引绳") })
                assertTrue(words.getValue("immerse").examples.any { it.en == "He immersed himself in his studies." })
                assertEquals("adj. 穿制服的", words.getValue("uniformed").meaningZh)
            }
        } finally { context.deleteDatabase(name) }
    }
}
