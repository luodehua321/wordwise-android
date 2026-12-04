package com.yuxuan.lingo.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VocabularyAuditV29Test {
    @Test fun compiledVocabularyContainsReviewedFormsMeaningsAndReadings() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "audit-v29-${UUID.randomUUID()}.db"
        try {
            RoomLearningRepository(context, databaseName = name).use { repository ->
                val words = repository.snapshot().words.associateBy { it.id }
                assertTrue(words.getValue("her").wordForms.none { it.form == "hering" })
                assertTrue(words.getValue("be").wordForms.any { it.form == "were" })
                assertTrue(words.getValue("get").wordForms.any { it.form == "gotten" })
                assertTrue(words.getValue("lie").wordForms.any { it.form == "lied" && it.label.contains("说谎") })
                assertTrue(words.getValue("discuss").confusables.any { it.word == "discus" && it.note.contains("重音") })
                assertEquals("/wen/", words.getValue("when").pronunciationUs.split(", ").first())
                assertTrue(words.getValue("husband").examples.any { it.zh.contains("前夫") })
            }
        } finally { context.deleteDatabase(name) }
    }
}
