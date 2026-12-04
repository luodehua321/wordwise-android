package com.yuxuan.lingo.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryResetTest {
    @Test fun upgradePreservesHistoryEvenWithoutLegacyResetMarker() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "history-preserved-${UUID.randomUUID()}.db"
        try {
            val before = RoomLearningRepository(context, databaseName = name).use { repository ->
                repository.snapshot()
                repository.updateProfile("测试", 35)
                val word = requireNotNull(repository.nextWord())
                repository.answer(word.id, false)
                repository.recordStudyTime(1_700_000_000_000, 1000)
                repository.snapshot()
            }
            val db = Room.databaseBuilder(context, LearningDatabase::class.java, name).build()
            db.openHelper.writableDatabase.execSQL("DELETE FROM app_metadata WHERE `key` = 'historyResetV2017'")
            db.close()
            RoomLearningRepository(context, databaseName = name).use { repository ->
                val after = repository.snapshot()
                assertEquals(before.profile, after.profile)
                assertEquals(before.progress, after.progress)
                assertEquals(before.logs, after.logs)
                assertEquals(before.studyTimes, after.studyTimes)
                assertEquals(before.calibration, after.calibration)
                assertEquals(before.excludedWordIds, after.excludedWordIds)
            }
        } finally { context.deleteDatabase(name) }
    }
}
