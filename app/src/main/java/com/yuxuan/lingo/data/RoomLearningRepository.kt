package com.yuxuan.lingo.data

import android.content.Context
import android.util.JsonReader
import androidx.room.Room
import androidx.room.withTransaction
import com.yuxuan.lingo.domain.BackupImportSummary
import com.yuxuan.lingo.domain.CalibrationSession
import com.yuxuan.lingo.domain.AnswerResult
import com.yuxuan.lingo.domain.DailyStudyTime
import com.yuxuan.lingo.domain.LearningRepository
import com.yuxuan.lingo.domain.LearningPolicyMigration
import com.yuxuan.lingo.domain.LearningScheduler
import com.yuxuan.lingo.domain.LearningSnapshot
import com.yuxuan.lingo.domain.PLACEMENT_SAMPLE_TARGET
import com.yuxuan.lingo.domain.ProfileNames
import com.yuxuan.lingo.domain.UserProfile
import com.yuxuan.lingo.domain.Word
import com.yuxuan.lingo.domain.ReviewProgress
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import android.database.sqlite.SQLiteDatabase
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray
import java.util.UUID
import java.security.SecureRandom
import java.util.concurrent.Callable

/** Local-only repository. No account, network connection, or device identifier is required. */
class RoomLearningRepository(
    context: Context,
    private val clock: () -> Long = System::currentTimeMillis,
    private val scheduler: LearningScheduler = LearningScheduler(clock),
    databaseName: String = "lingo-learning.db",
    private val zoneId: ZoneId? = null,
    private val systemZone: () -> ZoneId = ZoneId::systemDefault,
) : LearningRepository, Closeable {
    private val appContext = context.applicationContext
    // Deferred until initialize() runs on Dispatchers.IO; constructing a view model must
    // never read a dictionary or open a database on the main thread.
    private val sourceMetadata by lazy { readSourceMetadata() }
    private val preparedAssets by lazy { readPreparedAssets() }
    private val databaseDelegate = lazy {
        Room.databaseBuilder(appContext, LearningDatabase::class.java, databaseName)
            .addMigrations(LearningDatabase.MIGRATION_1_2, LearningDatabase.MIGRATION_2_3, LearningDatabase.MIGRATION_3_4)
            .apply {
                preparedAssets?.let { prepared ->
                    // Used ONLY when no learner database exists. Room retains all existing
                    // databases and performs the normal non-destructive migrations.
                    createFromInputStream(Callable {
                        WordJsonCodec.checkedStream(
                            appContext.assets.open("prepared_vocabulary.db"), prepared.databaseHash,
                        ).buffered(65_536)
                    })
                }
            }.build()
    }
    private val database by databaseDelegate
    private val dao by lazy { database.learningDao() }
    private val initializationMutex = Mutex()
    @Volatile private var initialized = false
    @Volatile private var vocabulary: List<Word> = emptyList()
    @Volatile private var vocabularyIds: Set<String> = emptySet()
    @Volatile private var supplementalReadings: Map<String, Pair<String, String>> = emptyMap()
    private val cacheLock = Any()
    private var cachedSnapshot: LearningSnapshot? = null
    private var cachedDataVersion: Long = -1L

    override suspend fun snapshot(): LearningSnapshot = withContext(Dispatchers.IO) {
        initialize()
        database.withTransaction { readSnapshotCached() }
    }

    override suspend fun supplementalPronunciations(): Map<String, Pair<String, String>> = withContext(Dispatchers.IO) {
        initialize()
        supplementalReadings
    }

    override suspend fun nextWord(reviewOnly: Boolean): Word? = withContext(Dispatchers.IO) {
        initialize()
        database.withTransaction {
            val snapshot = readSnapshotCached()
            // New adaptive calibration queues grow one probe at a time. Persist a probe chosen
            // here before it reaches the UI so an app restart cannot reroll it.
            val session = snapshot.calibration
            if (!reviewOnly && scheduler.isCalibrationActive(snapshot) && session != null) {
                val probe = scheduler.nextCalibrationWord(snapshot)
                if (probe != null && probe.id != session.nextWordId) {
                    val updatedIds = session.wordIds.take(session.answers.size) + probe.id
                    dao.updateCalibrationWordIds(session.id, JSONArray(updatedIds).toString())
                    invalidateSnapshotCache()
                }
                probe
            } else scheduler.nextWord(snapshot, reviewOnly)
        }
    }

    override suspend fun answer(wordId: String, known: Boolean): AnswerResult = withContext(Dispatchers.IO) {
        initialize()
        // Progress, log and ability move together, including when two UI events arrive concurrently.
        try {
            database.withTransaction {
                val current = readSnapshotCached()
                val result = scheduler.recordAnswer(current, wordId, known)
                dao.saveProgress(ReviewProgressEntity.fromModel(result.progress))
                dao.insertLog(AnswerLogEntity.fromModel(result.log))
                dao.saveProfile(UserProfileEntity.fromModel(result.profile))
                val calibrationMayShrink = current.calibration?.isComplete == false && result.progress.isMastered
                if (calibrationMayShrink) {
                    invalidateSnapshotCache()
                } else {
                    // Match SQLite INSERT OR REPLACE rowid ordering for review_progress.
                    val updatedProgress = current.progress.filterNot { it.wordId == result.progress.wordId } + result.progress
                    storeSnapshotCache(
                        current.copy(
                            progress = updatedProgress,
                            logs = current.logs + result.log,
                            profile = result.profile,
                        ),
                    )
                }
                result
            }
        } catch (error: Throwable) {
            invalidateSnapshotCache()
            throw error
        }
    }

    /** Rolls back the immediately preceding learning answer so a mis-tap can be corrected. */
    override suspend fun undoAnswer(result: AnswerResult): Unit = withContext(Dispatchers.IO) {
        initialize()
        try {
            database.withTransaction {
                val currentProfile = requireNotNull(dao.profile()).toModel()
                // Only the still-current answer can be undone. A stale result (or a second undo)
                // must not rewind the sequence while newer logs/progress remain in the database.
                require(dao.latestLog()?.toModel() == result.log &&
                    currentProfile.copy(name = result.profile.name, dailyGoal = result.profile.dailyGoal) == result.profile &&
                    dao.progress(result.word.id)?.toModel() == result.progress) {
                    "该回答已不是最近一次记录，无法反悔"
                }
                val previousProfile = requireNotNull(result.previousProfile) { "缺少反悔前的学习状态" }
                dao.deleteLog(result.log.sequence)
                val previous = result.previousProgress
                if (previous == null) dao.deleteProgress(result.word.id)
                else dao.saveProgress(ReviewProgressEntity.fromModel(previous))
                // Profile settings can be edited on another tab before returning to undo.
                // Revert the learning result while retaining the latest user-entered settings.
                dao.saveProfile(UserProfileEntity.fromModel(previousProfile.copy(
                    name = currentProfile.name, dailyGoal = currentProfile.dailyGoal,
                )))
            }
        } finally {
            invalidateSnapshotCache()
        }
    }

    override suspend fun answerCalibration(wordId: String, known: Boolean): Unit = withContext(Dispatchers.IO) {
        initialize()
        try {
            database.withTransaction {
                val snapshot = readSnapshot()
                val session = requireNotNull(snapshot.calibration) { "校准尚未开始" }
                require(!session.isComplete && session.nextWordId == wordId) { "该单词不是当前校准题目" }
                dao.insertCalibrationAnswer(CalibrationAnswerEntity(
                    session.id, session.answers.size, wordId, known, clock(),
                ))
                var updated = readSnapshot()
                val active = requireNotNull(updated.calibration)
                if (scheduler.isCalibrationActive(updated) && active.nextWordId == null) {
                    val probe = scheduler.nextCalibrationWord(updated)
                    if (probe != null) {
                        val nextWordIds = active.wordIds + probe.id
                        dao.updateCalibrationWordIds(active.id, JSONArray(nextWordIds).toString())
                        updated = updated.copy(calibration = active.copy(wordIds = nextWordIds))
                    }
                }
                dao.saveProfile(UserProfileEntity.fromModel(updated.profile.copy(
                    level = scheduler.calibratedLevel(updated),
                )))
            }
        } finally {
            invalidateSnapshotCache()
        }
    }

    override suspend fun markLearned(wordId: String): Unit = withContext(Dispatchers.IO) {
        initialize()
        try {
            database.withTransaction {
                require(wordId in vocabularyIds) { "词库中不存在该单词" }
                val excluded = readExcludedWords()
                if (wordId !in excluded) {
                    require(dao.progress(wordId)?.toModel()?.isMistake == true) { "该单词已不在易错本中" }
                    dao.saveMetadata(AppMetadataEntity(EXCLUDED_WORDS, JSONArray((excluded + wordId).sorted()).toString()))
                }
            }
        } finally {
            invalidateSnapshotCache()
        }
    }

    override suspend fun unmarkLearned(wordId: String): Unit = withContext(Dispatchers.IO) {
        initialize()
        try {
            database.withTransaction {
                dao.saveMetadata(AppMetadataEntity(EXCLUDED_WORDS,
                    JSONArray((readExcludedWords() - wordId).sorted()).toString()))
            }
        } finally {
            invalidateSnapshotCache()
        }
    }

    private suspend fun readExcludedWords(): Set<String> {
        val values = JSONArray(dao.metadata(EXCLUDED_WORDS) ?: "[]")
        return (0 until values.length()).mapTo(HashSet()) { values.getString(it) }
    }

    override suspend fun updateProfile(name: String, dailyGoal: Int): Unit = withContext(Dispatchers.IO) {
        initialize()
        try {
            database.withTransaction {
                val profile = requireNotNull(dao.profile()).toModel().copy(
                    name = ProfileNames.normalize(name),
                    dailyGoal = dailyGoal.coerceIn(1, 200),
                )
                dao.saveProfile(UserProfileEntity.fromModel(profile))
            }
        } finally {
            invalidateSnapshotCache()
        }
    }

    override suspend fun exportBackup(): String = withContext(Dispatchers.IO) {
        initialize()
        val snapshot = database.withTransaction { readSnapshotCached() }
        LearningBackupCodec.encode(snapshot, clock())
    }

    override suspend fun importBackup(backupJson: String): BackupImportSummary = withContext(Dispatchers.IO) {
        initialize()
        val backup = LearningBackupCodec.decode(backupJson)
        val validIds = vocabularyIds
        val skippedIds = HashSet<String>()
        val keptProgress = backup.progress.filter { item ->
            if (item.wordId in validIds) {
                true
            } else {
                skippedIds.add(item.wordId)
                false
            }
        }
        val keptLogs = backup.logs.filter { log ->
            if (log.wordId in validIds) {
                true
            } else {
                skippedIds.add(log.wordId)
                false
            }
        }
        val keptExcluded = backup.excludedWordIds.filterTo(HashSet()) { id ->
            if (id in validIds) {
                true
            } else {
                skippedIds.add(id)
                false
            }
        }
        val maxLogSeq = keptLogs.maxOfOrNull { it.sequence } ?: 0L
        val restoredProfile = backup.profile.copy(
            totalAnswers = maxOf(backup.profile.totalAnswers, maxLogSeq),
            createdAt = backup.profile.createdAt.takeIf { it > 0L } ?: clock(),
        )
        try {
            database.withTransaction {
                dao.clearCalibrationAnswers()
                dao.clearCalibrationSessions()
                dao.clearLogs()
                dao.clearProgress()
                dao.clearStudyTimes()
                dao.deleteMetadataByKeyOrPrefix(ACTIVE_CALIBRATION, "$CALIBRATION_TARGET_PREFIX%")

                dao.saveProfile(UserProfileEntity.fromModel(restoredProfile))
                for (batch in keptProgress.chunked(500)) {
                    dao.saveProgressList(batch.map(ReviewProgressEntity::fromModel))
                }
                for (batch in keptLogs.chunked(500)) {
                    dao.insertLogs(batch.map(AnswerLogEntity::fromModel))
                }
                if (backup.studyTimes.isNotEmpty()) {
                    dao.saveStudyTimes(backup.studyTimes.map { DailyStudyTimeEntity(it.date, it.elapsedMillis) })
                }
                dao.saveMetadata(AppMetadataEntity(EXCLUDED_WORDS, JSONArray(keptExcluded.sorted()).toString()))
                dao.saveMetadata(AppMetadataEntity("learningPolicyVersion", LearningPolicyMigration.VERSION))

                val cal = backup.calibration
                if (cal != null) {
                    val keptCalWordIds = cal.wordIds.filter { it in validIds }
                    val keptCalAnswers = cal.answers.filter { it.wordId in validIds }
                    dao.insertCalibration(CalibrationSessionEntity(
                        id = cal.id,
                        startedAt = cal.startedAt,
                        seed = cal.seed,
                        wordIdsJson = JSONArray(keptCalWordIds).toString(),
                        learningStartSequence = cal.learningStartSequence,
                    ))
                    if (keptCalAnswers.isNotEmpty()) {
                        dao.insertCalibrationAnswers(keptCalAnswers.mapIndexed { idx, ans ->
                            CalibrationAnswerEntity(cal.id, idx, ans.wordId, ans.known, ans.answeredAt)
                        })
                    }
                    dao.saveMetadata(AppMetadataEntity(CALIBRATION_TARGET_PREFIX + cal.id, cal.targetSamples.toString()))
                    dao.saveMetadata(AppMetadataEntity(ACTIVE_CALIBRATION, cal.id))
                } else {
                    createInitialCalibration(readSnapshot())
                }
            }
        } finally {
            invalidateSnapshotCache()
        }
        BackupImportSummary(
            restoredProgressCount = keptProgress.size,
            restoredLogCount = keptLogs.size,
            restoredStudyDays = backup.studyTimes.size,
            skippedUnknownWords = skippedIds.size,
        )
    }

    private suspend fun createInitialCalibration(snapshot: LearningSnapshot) {
        val id = UUID.randomUUID().toString()
        val seed = SecureRandom().nextLong()
        // Returning users must not be forced through a first-use flow after an app upgrade.
        // An empty persisted session is a completed marker, preserving the existing estimate.
        val returning = snapshot.profile.totalAnswers > 0L || snapshot.logs.isNotEmpty() ||
            snapshot.progress.any { it.answerCount > 0 }
        val session = if (returning) CalibrationSession(id, clock(), seed, emptyList(), 0L)
            else scheduler.createCalibration(snapshot, id, seed)
        dao.insertCalibration(CalibrationSessionEntity(
            session.id, session.startedAt, session.seed, JSONArray(session.wordIds).toString(),
            session.learningStartSequence,
        ))
        dao.saveMetadata(AppMetadataEntity(CALIBRATION_TARGET_PREFIX + session.id, session.targetSamples.toString()))
        dao.saveMetadata(AppMetadataEntity(ACTIVE_CALIBRATION, session.id))
    }

    /** Adds elapsed foreground study time. Civil-day boundaries can be 23 or 25 hours apart. */
    override suspend fun recordStudyTime(startedAt: Long, durationMillis: Long): Unit = withContext(Dispatchers.IO) {
        if (durationMillis <= 0L) return@withContext
        val end = Math.addExact(startedAt, durationMillis)
        initialize()
        // Follow a system time-zone change while the same repository remains open.
        // Explicit test/import zones stay fixed; saved historical day keys are untouched.
        val studyZone = zoneId ?: systemZone()
        val addedByDate = LinkedHashMap<String, Long>()
        try {
            database.withTransaction {
                var cursor = startedAt
                while (cursor < end) {
                    val date = Instant.ofEpochMilli(cursor).atZone(studyZone).toLocalDate()
                    val nextDay = date.plusDays(1).atStartOfDay(studyZone).toInstant().toEpochMilli()
                    val segmentEnd = minOf(end, nextDay)
                    val elapsed = segmentEnd - cursor
                    val key = date.toString()
                    dao.insertStudyTimeIfAbsent(DailyStudyTimeEntity(key, 0L))
                    dao.addStudyTime(key, elapsed)
                    addedByDate[key] = (addedByDate[key] ?: 0L) + elapsed
                    cursor = segmentEnd
                }
                val version = currentDataVersion()
                synchronized(cacheLock) {
                    val cached = cachedSnapshot
                    if (cached != null && cachedDataVersion == version) {
                        val merged = cached.studyTimes.associateTo(java.util.TreeMap()) { it.date to it.elapsedMillis }
                        addedByDate.forEach { (date, delta) -> merged[date] = (merged[date] ?: 0L) + delta }
                        cachedSnapshot = cached.copy(studyTimes = merged.map { DailyStudyTime(it.key, it.value) })
                    } else {
                        cachedSnapshot = null
                        cachedDataVersion = -1L
                    }
                }
            }
        } catch (error: Throwable) {
            invalidateSnapshotCache()
            throw error
        }
    }

    private suspend fun initialize() {
        if (initialized) return
        initializationMutex.withLock {
            if (initialized) return@withLock
            val manifest = sourceMetadata
            val declaredHash = manifest.vocabularySha256
            val needsImport = !dao.hasWords() || declaredHash.isBlank() ||
                dao.metadata(VOCABULARY_HASH) != declaredHash ||
                dao.metadata("runtimeVocabularyVersion") != RUNTIME_VOCAB_VERSION
            // Upgrades retain the learner DB. Read validated, precompiled payloads
            // instead of decoding and re-encoding the entire source JSON again.
            val preparedImport = if (needsImport) openPreparedUpgrade() else null
            var importedHash = declaredHash
            var binaryBundle: PreparedVocabularyBundle? = null
            try {
                if (needsImport && preparedImport == null) {
                    val source = try { appContext.assets.open("vocabulary.json") }
                        catch (_: FileNotFoundException) { null }
                    if (source == null) {
                        // Release omits the redundant JSON. Validate the binary before
                        // touching learner rows if the optional SQLite import is unavailable.
                        val prepared = requireNotNull(preparedAssets) { "缺少有效词库" }
                        binaryBundle = readPreparedBundle(prepared)
                    } else {
                        val digest = MessageDigest.getInstance("SHA-256")
                        source.use { input ->
                            val buffer = ByteArray(8192)
                            var count = input.read(buffer)
                            while (count != -1) {
                                digest.update(buffer, 0, count)
                                count = input.read(buffer)
                            }
                        }
                        importedHash = digest.digest().joinToString("") { "%02x".format(it) }
                        require(declaredHash.isBlank() || declaredHash == importedHash) { "词库校验失败，请重新安装完整安装包" }
                    }
                }
                val preparedIds = preparedImport?.ids()
                // Android changes WAL configuration on ATTACH; do it before
                // opening the Room transaction, then restore WAL after detaching.
                preparedImport?.attach(database.openHelper.writableDatabase)
                database.withTransaction {
                    if (needsImport) {
                        val activeIds = HashSet<String>()
                        if (preparedImport != null) {
                            preparedImport.mergeInto(database.openHelper.writableDatabase)
                            activeIds.addAll(requireNotNull(preparedIds))
                        } else if (binaryBundle != null) {
                            for (batch in requireNotNull(binaryBundle).words.chunked(100)) {
                                dao.upsertWords(batch.map { WordEntity(it.id, it.difficulty, it.rank, WordJsonCodec.encode(it)) })
                                batch.forEach { activeIds.add(it.id) }
                            }
                        } else {
                            val inflections = readInflectionHeadwords()
                            appContext.assets.open("vocabulary.json").bufferedReader(Charsets.UTF_8).use { reader ->
                                for (batch in WordJsonCodec.readVocabulary(reader).chunked(100)) {
                                    val normalized = batch.map { entity ->
                                        if (entity.id in inflections) {
                                            val decoded = WordJsonCodec.decode(entity.payload).copy(studyHeadword = false)
                                            entity.copy(payload = WordJsonCodec.encode(decoded))
                                        } else entity
                                    }
                                    dao.upsertWords(normalized)
                                    normalized.forEach { activeIds.add(it.id) }
                                }
                            }
                        }
                        // Keep retired parent rows for their historical foreign keys, but never
                        // offer an entry removed from the authoritative packaged dictionary.
                        dao.saveMetadata(AppMetadataEntity(ACTIVE_VOCABULARY_IDS, JSONArray(activeIds.sorted()).toString()))
                        dao.saveMetadata(AppMetadataEntity(VOCABULARY_HASH, importedHash))
                        dao.saveMetadata(AppMetadataEntity("runtimeVocabularyVersion", RUNTIME_VOCAB_VERSION))
                        dao.saveMetadata(AppMetadataEntity(VOCABULARY_VERSION, manifest.schemaVersion))
                    }
                    if (dao.profile() == null) {
                        dao.saveProfile(UserProfileEntity.fromModel(UserProfile(createdAt = clock())))
                    }
                }
            } finally {
                try { preparedImport?.detach(database.openHelper.writableDatabase) }
                finally { preparedImport?.close() }
            }
            if (needsImport) compactVocabularyStorage()
            val loadedBundle = binaryBundle ?: loadVocabularyBundle(importedHash)
            vocabulary = loadedBundle.words
            vocabularyIds = loadedBundle.byId.keys
            supplementalReadings = loadedBundle.supplementalPronunciations
            scheduler.primeIndex(loadedBundle.words, loadedBundle.byId)
            database.withTransaction {
                if (dao.latestLog() != null) restoreMissingProgress()
                migrateLearningPolicy()
                val activeId = dao.metadata(ACTIVE_CALIBRATION)
                val activeRow = activeId?.let { dao.calibration(it) }
                if (activeRow == null) {
                    createInitialCalibration(readSnapshot())
                } else if (activeRow.learningStartSequence > 0L && activeRow.wordIdsJson != "[]") {
                    // v1.2 could start a new diagnostic for an existing learner. Keep old
                    // diagnostic rows for history, but stop that upgrade-only interruption.
                    val snapshot = readSnapshot()
                    if (snapshot.calibration?.isComplete == false) createInitialCalibration(snapshot)
                }
            }
            invalidateSnapshotCache()
            initialized = true
        }
    }

    /** Best-effort reclaim after a one-time payload reduction, outside any transaction. */
    private fun compactVocabularyStorage() {
        runCatching {
            val db = database.openHelper.writableDatabase
            fun pragma(name: String): Long = db.query("PRAGMA $name").use {
                if (it.moveToFirst()) it.getLong(0) else 0L
            }
            val free = pragma("freelist_count")
            val pages = pragma("page_count")
            if (free > 256 && free * 4 > pages) {
                db.execSQL("VACUUM")
                db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { while (it.moveToNext()) { /* drain */ } }
            }
        }.onFailure { android.util.Log.w("LingoStartup", "Deferred optional vocabulary compaction", it) }
    }

    /** Optional accelerated upgrade. A missing/stale/damaged cache uses JSON. */
    private fun openPreparedUpgrade(): PreparedUpgrade? {
        val prepared = preparedAssets ?: return null
        // Reclaim any temporary DB left behind if an earlier upgrade was SIGKILLed mid-copy.
        runCatching {
            appContext.cacheDir.listFiles { _, name ->
                name.startsWith("vocabulary-upgrade-") && name.endsWith(".db")
            }?.forEach { it.delete() }
        }
        var file: File? = null
        var source: SQLiteDatabase? = null
        return try {
            val target = File.createTempFile("vocabulary-upgrade-", ".db", appContext.cacheDir)
            file = target
            WordJsonCodec.checkedStream(appContext.assets.open("prepared_vocabulary.db"), prepared.databaseHash).use { input ->
                target.outputStream().buffered(65_536).use { output -> input.copyTo(output, 65_536) }
            }
            val opened = SQLiteDatabase.openDatabase(target.path, null, SQLiteDatabase.OPEN_READONLY)
            source = opened
            opened.rawQuery("SELECT value FROM app_metadata WHERE `key` = ?", arrayOf(VOCABULARY_HASH)).use {
                require(it.moveToFirst() && it.getString(0) == prepared.sourceHash)
            }
            opened.rawQuery("SELECT COUNT(*) FROM words", null).use {
                require(it.moveToFirst() && it.getInt(0) == prepared.wordCount)
            }
            PreparedUpgrade(opened, target)
        } catch (_: Exception) {
            source?.close()
            file?.delete()
            null
        }
    }

    private class PreparedUpgrade(private val source: SQLiteDatabase, private val file: File) : Closeable {
        private var attached = false

        fun ids(): Set<String> = buildSet {
            source.rawQuery("SELECT id FROM words", null).use { cursor ->
                while (cursor.moveToNext()) add(cursor.getString(0))
            }
        }

        private var restoreWal = false

        fun attach(target: androidx.sqlite.db.SupportSQLiteDatabase) {
            restoreWal = target.isWriteAheadLoggingEnabled
            target.execSQL("ATTACH DATABASE ? AS packaged_vocabulary", arrayOf(file.path))
            attached = true
        }

        fun mergeInto(target: androidx.sqlite.db.SupportSQLiteDatabase) {
            // Update only changed parents, then insert new IDs. REPLACE would delete
            // foreign-key-linked learning history. This syntax also works on API 26.
            target.execSQL("""
                UPDATE words SET
                    difficulty = (SELECT p.difficulty FROM packaged_vocabulary.words p WHERE p.id = words.id),
                    frequencyRank = (SELECT p.frequencyRank FROM packaged_vocabulary.words p WHERE p.id = words.id),
                    payload = (SELECT p.payload FROM packaged_vocabulary.words p WHERE p.id = words.id)
                WHERE EXISTS (SELECT 1 FROM packaged_vocabulary.words p WHERE p.id = words.id
                    AND (p.difficulty != words.difficulty OR p.frequencyRank != words.frequencyRank OR p.payload != words.payload))
            """.trimIndent())
            target.execSQL("""
                INSERT OR IGNORE INTO words (id, difficulty, frequencyRank, payload)
                SELECT id, difficulty, frequencyRank, payload FROM packaged_vocabulary.words
            """.trimIndent())
        }

        fun detach(target: androidx.sqlite.db.SupportSQLiteDatabase) {
            if (attached) {
                target.execSQL("DETACH DATABASE packaged_vocabulary")
                attached = false
                if (restoreWal) target.enableWriteAheadLogging()
            }
        }

        override fun close() { try { source.close() } finally { file.delete() } }
    }

    private suspend fun loadVocabularyBundle(sourceHash: String): PreparedVocabularyBundle {
        val prepared = preparedAssets
        if (prepared != null && prepared.sourceHash == sourceHash && dao.wordCount() >= prepared.wordCount) {
            // Single-pass unified cache (LINGOV06): decodes words, headword flags, index, and
            // supplemental pronunciations together without extra JSON readers or CursorWindows.
            val cached = runCatching { readPreparedBundle(prepared) }.getOrNull()
            if (cached != null) return cached
        }
        // Fallback streaming cursor for custom/recovery databases without binary cache.
        val inflections = runCatching { readInflectionHeadwords() }.getOrDefault(emptySet())
        val activeIds = dao.metadata(ACTIVE_VOCABULARY_IDS)?.let { saved ->
            val ids = JSONArray(saved)
            (0 until ids.length()).mapTo(HashSet()) { ids.getString(it) }
        } ?: try {
            appContext.assets.open("vocabulary.json").bufferedReader(Charsets.UTF_8).use {
                WordJsonCodec.readVocabularyIds(it)
            }
        } catch (_: FileNotFoundException) {
            val ids = HashSet<String>()
            requireNotNull(openPreparedUpgrade()) { "缺少有效词库" }.use { source ->
                ids.addAll(source.ids())
            }
            ids
        }
        val decoded = ArrayList<Word>(activeIds.size)
        val byId = HashMap<String, Word>(activeIds.size * 4 / 3 + 1)
        database.openHelper.readableDatabase.query(
            "SELECT id, payload FROM words ORDER BY difficulty, frequencyRank, id",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(0)
                if (id in activeIds) {
                    val raw = WordJsonCodec.decode(cursor.getString(1))
                    val word = if (id in inflections && raw.studyHeadword) raw.copy(studyHeadword = false) else raw
                    decoded.add(word)
                    byId[word.id] = word
                }
            }
        }
        val supplemental = runCatching {
            appContext.assets.open("related_pronunciations.json").bufferedReader(Charsets.UTF_8).use { reader ->
                RelatedPronunciationCodec.read(reader, byId)
            }
        }.getOrDefault(emptyMap())
        return PreparedVocabularyBundle(decoded, byId, supplemental)
    }

    private fun readInflectionHeadwords(): Set<String> =
        appContext.assets.open("inflection_headwords.json").bufferedReader(Charsets.UTF_8).use { reader ->
            val result = HashSet<String>(1536)
            JsonReader(reader).use { json ->
                json.beginObject()
                while (json.hasNext()) {
                    result.add(json.nextName())
                    json.skipValue()
                }
                json.endObject()
            }
            result
        }

    private fun readPreparedBundle(prepared: PreparedAssets): PreparedVocabularyBundle =
        appContext.assets.open("prepared_vocabulary.bin").use { asset ->
            WordJsonCodec.checkedStream(asset, prepared.binaryHash).use {
                WordJsonCodec.readPreparedBundle(it, prepared.sourceHash, prepared.wordCount)
            }
        }

    /** Logs are durable learning evidence even if an old upgrade lost a derived row.
     * Replay only missing rows, using the same progress policy as live answers. Profile,
     * existing progress, calibration and original logs remain untouched in this transaction. */
    private suspend fun restoreMissingProgress() {
        for ((wordId, rows) in dao.logsWithoutProgress().groupBy { it.wordId }) {
            val word = dao.word(wordId)?.let { WordJsonCodec.decode(it.payload) } ?: continue
            var answerTime = 0L
            val recoveryScheduler = LearningScheduler({ answerTime })
            var restored: ReviewProgress? = null
            for (row in rows) {
                answerTime = row.answeredAt
                val replay = LearningSnapshot(
                    words = listOf(word), progress = listOfNotNull(restored), logs = emptyList(),
                    profile = UserProfile(totalAnswers = row.sequence - 1, createdAt = rows.first().answeredAt),
                )
                // The synthetic profile is never persisted: recovery cannot award ability
                // points again or change the learner's answer sequence.
                restored = recoveryScheduler.recordAnswer(replay, wordId, row.known).progress
            }
            restored?.let { dao.saveProgress(ReviewProgressEntity.fromModel(it)) }
        }
    }

    private suspend fun migrateLearningPolicy() {
        if (dao.metadata("learningPolicyVersion") == LearningPolicyMigration.VERSION) return
        val now = clock()
        for (entity in dao.progress()) {
            val old = entity.toModel()
            val updated = LearningPolicyMigration.migrate(old, now)
            if (updated != old) dao.saveProgress(ReviewProgressEntity.fromModel(updated))
        }
        dao.saveMetadata(AppMetadataEntity("learningPolicyVersion", LearningPolicyMigration.VERSION))
    }

    private data class SourceMetadata(
        val vocabularySha256: String,
        val wordCount: Int,
        val schemaVersion: String,
    )

    /** Stream scalar fields without building a 150 KB JSONObject DOM tree on startup. */
    private fun readSourceMetadata(): SourceMetadata =
        appContext.assets.open("dictionary_sources.json").bufferedReader(Charsets.UTF_8).use { reader ->
            var hash = ""
            var count = 0
            var schemaVersion = "1"
            JsonReader(reader).use { json ->
                json.beginObject()
                while (json.hasNext()) {
                    when (json.nextName()) {
                        "vocabularySha256" -> hash = json.nextString()
                        "wordCount" -> count = json.nextInt()
                        "schemaVersion" -> schemaVersion = json.nextString()
                        else -> json.skipValue()
                    }
                }
                json.endObject()
            }
            SourceMetadata(hash, count, schemaVersion)
        }

    /** Derived files can be omitted or stale without invalidating the source dictionary. */
    private fun readPreparedAssets(): PreparedAssets? = runCatching {
        val source = sourceMetadata
        val prepared = appContext.assets.open("prepared_vocabulary.json").bufferedReader(Charsets.UTF_8)
            .use { JSONObject(it.readText()) }
        val hash = source.vocabularySha256
        require(hash.isNotBlank() && prepared.getString("sourceVocabularySha256") == hash)
        require(prepared.getInt("formatVersion") == 6 && prepared.getInt("roomVersion") == 4)
        require(prepared.getInt("wordCount") == source.wordCount)
        PreparedAssets(hash, prepared.getInt("wordCount"),
            prepared.getString("databaseSha256"), prepared.getString("binarySha256"))
    }.getOrNull()

    private data class PreparedAssets(
        val sourceHash: String, val wordCount: Int, val databaseHash: String, val binaryHash: String,
    )

    private fun currentDataVersion(): Long =
        database.openHelper.readableDatabase.query("PRAGMA data_version").use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else -1L
        }

    private fun invalidateSnapshotCache() {
        synchronized(cacheLock) {
            cachedSnapshot = null
            cachedDataVersion = -1L
        }
    }

    private fun storeSnapshotCache(snapshot: LearningSnapshot) {
        val version = currentDataVersion()
        synchronized(cacheLock) {
            cachedSnapshot = snapshot
            cachedDataVersion = version
        }
    }

    private suspend fun readSnapshotCached(): LearningSnapshot {
        val version = currentDataVersion()
        synchronized(cacheLock) {
            val hit = cachedSnapshot
            if (hit != null && cachedDataVersion == version) return hit
        }
        val fresh = readSnapshot()
        storeSnapshotCache(fresh)
        return fresh
    }

    private suspend fun readSnapshot(): LearningSnapshot {
        val progress = dao.progress().map { it.toModel() }
        val excluded = readExcludedWords()
        return LearningSnapshot(
            words = vocabulary,
            progress = progress,
            logs = dao.logs().map { it.toModel() },
            profile = requireNotNull(dao.profile()).toModel(),
            studyTimes = dao.studyTimes().map { it.toModel() },
            calibration = readCalibration(progress.filter { it.isMastered }.mapTo(HashSet()) { it.wordId }, excluded),
            excludedWordIds = excluded,
        )
    }

    private suspend fun readCalibration(mastered: Set<String>, excluded: Set<String>): CalibrationSession? {
        val id = dao.metadata(ACTIVE_CALIBRATION) ?: return null
        val row = dao.calibration(id) ?: return null
        val ids = JSONArray(row.wordIdsJson)
        val answers = dao.calibrationAnswers(id).map { it.toModel() }
        val targetKey = CALIBRATION_TARGET_PREFIX + id
        val savedTarget = dao.metadata(targetKey)?.toIntOrNull()
            ?.coerceIn(0, PLACEMENT_SAMPLE_TARGET) ?: PLACEMENT_SAMPLE_TARGET
        // Count unique eligible words only up to savedTarget (at most 20) instead of
        // scanning all 28k entries and allocating a full HashSet on every transaction.
        val answeredIds = answers.mapTo(HashSet()) { it.wordId }
        var eligibleCount = answeredIds.size
        if (eligibleCount < savedTarget) {
            for (word in vocabulary) {
                if (word.studyHeadword && word.id !in mastered && word.id !in excluded && word.id !in answeredIds) {
                    if (++eligibleCount >= savedTarget) break
                }
            }
        }
        val target = minOf(savedTarget, eligibleCount)
        // readSnapshot runs in a transaction. Freeze a completed smaller diagnostic so
        // restoring excluded words or expanding the dictionary cannot restart first use.
        if (answers.size >= target && target < savedTarget) {
            dao.saveMetadata(AppMetadataEntity(targetKey, target.toString()))
        }
        return CalibrationSession(
            id = row.id,
            startedAt = row.startedAt,
            seed = row.seed,
            wordIds = (0 until ids.length()).map { ids.getString(it) },
            learningStartSequence = row.learningStartSequence,
            answers = answers,
            // Excluded, mastered and removed entries cannot supply new diagnostic probes.
            // Keep completed answers in the target even if their words later disappear.
            targetSamples = target,
        )
    }

    override fun close() {
        invalidateSnapshotCache()
        vocabulary = emptyList()
        vocabularyIds = emptySet()
        supplementalReadings = emptyMap()
        initialized = false
        if (databaseDelegate.isInitialized()) database.close()
    }

    private companion object {
        const val RUNTIME_VOCAB_VERSION = "6"
        const val EXCLUDED_WORDS = "excludedWordIds"
        const val ACTIVE_CALIBRATION = "activeCalibrationId"
        const val CALIBRATION_TARGET_PREFIX = "calibrationTarget:"
        const val VOCABULARY_HASH = "vocabularySha256"
        const val VOCABULARY_VERSION = "vocabularySchemaVersion"
        const val ACTIVE_VOCABULARY_IDS = "activeVocabularyWordIds"
    }
}
