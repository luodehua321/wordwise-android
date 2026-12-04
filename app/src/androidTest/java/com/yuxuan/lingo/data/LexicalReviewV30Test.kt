package com.yuxuan.lingo.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LexicalReviewV30Test {
    @Test fun compiledDictionaryContainsReviewedPosAndSenses() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "lexical-v30-${UUID.randomUUID()}.db"
        try {
            RoomLearningRepository(context, databaseName = name).use { repository ->
                val words = repository.snapshot().words.associateBy { it.id }
                assertTrue(words.getValue("steal").partOfSpeech.contains("n."))
                assertTrue(words.getValue("source").meaningZh.contains("寻找货源"))
                assertEquals("adv.", words.getValue("irregardless").partOfSpeech)
                assertTrue(words.getValue("retrieved").meaningZh.contains("retrieve 的过去式"))
                assertTrue(words.getValue("suss").examples.any { it.en.contains("sussed out") && it.zh.contains("弄清") })
                assertEquals("/əˈproʊpriət/", words.getValue("appropriate").pronunciationUs.split(", ").first())
            }
        } finally { context.deleteDatabase(name) }
    }
}
