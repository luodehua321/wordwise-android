package com.yuxuan.lingo.domain

import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/** Pure scheduling logic. The supplied clock/zone make day boundaries reproducible in tests. */
class LearningScheduler(
    private val clock: () -> Long = System::currentTimeMillis,
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) {
    private data class WordIndex(val source: List<Word>, val byId: Map<String, Word>)
    private data class ReviewCandidate(
        val word: Word,
        val errorRate: Double,
        val eligibleAt: Long,
        val consecutiveKnown: Int = 0,
    )
    @Volatile private var cachedIndex: WordIndex? = null

    internal fun primeIndex(words: List<Word>, byId: Map<String, Word>) {
        cachedIndex = WordIndex(words, byId)
    }

    internal fun indexedWords(snapshot: LearningSnapshot): Map<String, Word> {
        val cached = cachedIndex
        if (cached?.source === snapshot.words) return cached.byId
        return snapshot.words.associateBy { it.id }.also { cachedIndex = WordIndex(snapshot.words, it) }
    }

    /** A persisted diagnostic queue is independent of the review queue and learning counters. */
    fun placementStatus(snapshot: LearningSnapshot, includeConfidence: Boolean = true): PlacementStatus {
        val session = snapshot.calibration
        val samples = calibrationSamples(snapshot)
        val maximum = calibrationTarget(snapshot)
        val calibrating = isCalibrationActive(snapshot)
        val needsPosterior = includeConfidence || (calibrating && samples.isNotEmpty())
        val evidence = if (needsPosterior) abilitySamples(snapshot) else emptyList()
        val estimate = if (needsPosterior) estimateAbility(evidence, snapshot.profile.level) else null
        return PlacementStatus(
            isCalibrating = calibrating,
            sampleCount = session?.answers?.size ?: 0,
            maxSamples = maximum,
            minSamples = maximum,
            confidenceLabel = when {
                snapshot.words.isEmpty() -> "词库为空"
                !calibrating && samples.isEmpty() -> "持续更新"
                calibrating && samples.isEmpty() -> "待校准"
                calibrating -> "自适应校准中"
                else -> "随学习持续更新"
            },
            estimatedLevel = if (calibrating && samples.isNotEmpty() && estimate != null) estimate.level else snapshot.profile.level,
            levelLabel = LearningLevel.describe(snapshot.profile.level).label,
            confidence = if (evidence.isEmpty() || estimate == null) 0.0 else (1.0 - estimate.deviation / 3.0).coerceIn(0.0, .95),
        )
    }

    /** Randomized, persisted probes with evidence-gated difficulty increases. */
    fun createCalibration(snapshot: LearningSnapshot, id: String, seed: Long): CalibrationSession {
        val random = kotlin.random.Random(seed)
        val previous = snapshot.calibration?.wordIds?.toSet().orEmpty()
        val start = calibrationStartWord(snapshot, previous, random)
        return CalibrationSession(
            id = id,
            startedAt = clock(),
            seed = seed,
            wordIds = listOfNotNull(start?.id),
            learningStartSequence = snapshot.profile.totalAnswers,
            targetSamples = calibrationTarget(snapshot.copy(calibration = null)),
        )
    }

    fun calibratedLevel(snapshot: LearningSnapshot): Double =
        estimateAbility(calibrationSamples(snapshot).map { it.copy(weight = INITIAL_CALIBRATION_WEIGHT) }, snapshot.profile.level).level

    /** Returns the queued probe, or chooses the next adaptive probe after an answer. */
    fun nextCalibrationWord(snapshot: LearningSnapshot): Word? {
        val session = snapshot.calibration ?: return null
        if (!isCalibrationActive(snapshot)) return null
        val answeredIds = session.answers.mapTo(HashSet()) { it.wordId }
        val available = calibrationWords(snapshot).filterNot { it.id in answeredIds }
        // Restored fixed queues must obey the same bounds as newly selected probes.
        // The repository persists a replacement before exposing it to the UI.
        calibrationCandidates(snapshot, session, available).find { it.id == session.nextWordId }?.let { return it }
        return chooseCalibrationProbe(snapshot, session)
    }

    /** Cards that can actually enter this mode's review stream now, rather than all cards
     * whose timestamp has passed. Calibration probes return only to normal learning. */
    fun dueReviewCount(snapshot: LearningSnapshot, reviewOnly: Boolean = false): Int {
        if (!reviewOnly && isCalibrationActive(snapshot)) return 0
        val now = clock()
        val wordsById = indexedWords(snapshot)
        val progress = snapshot.progress.associateBy { it.wordId }
        val reviews = progress.values.count {
            it.wordId in wordsById && it.wordId !in snapshot.excludedWordIds && isReviewReady(it, now) &&
                (!reviewOnly || it.isMistake)
        }
        return reviews + if (reviewOnly) 0 else dueCalibrationAnswers(snapshot, progress, now).size
    }

    fun nextWord(snapshot: LearningSnapshot, reviewOnly: Boolean = false): Word? {
        if (!reviewOnly && isCalibrationActive(snapshot)) {
            return nextCalibrationWord(snapshot)
        }
        val now = clock()
        val wordsById = indexedWords(snapshot)
        val uniqueWords = if (wordsById.size == snapshot.words.size) snapshot.words else snapshot.words.distinctBy { it.id }
        val progress = snapshot.progress.associateBy { it.wordId }
        val diagnosticAnswers = if (reviewOnly) emptyMap() else dueCalibrationAnswers(snapshot, progress, now).associateBy { it.wordId }
        val protectedIds = if (reviewOnly) emptySet() else snapshot.calibration?.answers.orEmpty().mapTo(HashSet()) { it.wordId }

        val reviewCandidates = ArrayList<ReviewCandidate>()
        val unseenByGrade = if (reviewOnly) null else java.util.TreeMap<Int, MutableList<Word>>()
        val level = snapshot.profile.level

        for (word in uniqueWords) {
            val id = word.id
            if (id in snapshot.excludedWordIds) continue
            val state = progress[id]
            if (state != null) {
                if (isReviewReady(state, now) && (!reviewOnly || state.isMistake)) {
                    reviewCandidates.add(ReviewCandidate(word, 1.0 - state.accuracy, reviewEligibleAt(state), state.consecutiveKnown))
                }
                continue
            }
            if (reviewOnly) continue
            val diagnostic = diagnosticAnswers[id]
            if (diagnostic != null) {
                reviewCandidates.add(ReviewCandidate(word, if (diagnostic.known) 0.0 else 1.0, diagnostic.answeredAt + CALIBRATION_RETURN_DELAY))
                continue
            }
            if (word.studyHeadword && id !in protectedIds && LearningDistanceWeight.isNewEligible(level, word.difficulty)) {
                unseenByGrade!!.getOrPut(word.difficulty) { ArrayList() }.add(word)
            }
        }

        val baseSeed = (snapshot.calibration?.seed ?: snapshot.profile.createdAt) xor
            (snapshot.profile.totalAnswers * 6364136223846793005L)
        val random = kotlin.random.Random(baseSeed)
        if (reviewOnly) return weightedReview(reviewCandidates, random.nextDouble(), now)

        val typeDraw = random.nextDouble()
        val review = weightedReview(reviewCandidates, random.nextDouble(), now)
        val newWord = chooseNewWord(snapshot, unseenByGrade!!)
        // Stable per answer sequence; use the available pool when the other is empty.
        if (newWord == null) return review
        if (review == null) return newWord
        val ordered = orderedLogs(snapshot)
        val historyContext = buildLogHistoryContext(snapshot, ordered)
        val recentIndependent = independentLearningLogs(snapshot, ordered, historyContext).takeLast(20).mapNotNull { log ->
            wordsById[log.wordId]?.let {
                LearningAbilityUpdater.expectedRecognition(level, it.difficulty.toDouble()) to log.known
            }
        }
        val maxOverdue = reviewCandidates.maxOfOrNull { maxOf(0L, now - it.eligibleAt) } ?: 0L
        val probability = LearningStreamPolicy.reviewProbability(reviewCandidates.size, maxOverdue, recentIndependent)
        val recentKinds = recentCardKinds(snapshot, ordered, historyContext)
        val reviewSlot = LearningStreamPolicy.chooseReview(probability, recentKinds, typeDraw)
        return if (reviewSlot) review else newWord
    }

    private fun weightedReview(candidates: List<ReviewCandidate>, drawUnit: Double, now: Long): Word? {
        if (candidates.isEmpty()) return null
        val ranked = candidates.sortedBy { it.word.id }
        val weights = ranked.map {
            LearningStreamPolicy.reviewWeight(it.errorRate, now - it.eligibleAt, it.consecutiveKnown)
        }
        return LearningDistanceWeight.drawIndex(weights, drawUnit)?.let { ranked[it].word }
    }

    private fun chooseNewWord(snapshot: LearningSnapshot, groups: java.util.SortedMap<Int, MutableList<Word>>): Word? {
        if (groups.isEmpty()) return null
        val grades = groups.keys.toList()
        val weights = grades.map { LearningDistanceWeight.weight(snapshot.profile.level, it) }
        // Use an independent stream from the new/review draw to avoid conditioning the grade distribution.
        val sequence = snapshot.profile.totalAnswers
        val seed = (snapshot.calibration?.seed ?: snapshot.profile.createdAt) xor
            (sequence * 6364136223846793005L) xor -7046029254386353131L
        val random = kotlin.random.Random(seed)
        val effectiveWeights = if (weights.any { it > 0.0 }) weights else List(grades.size) { 1.0 }
        val grade = grades[requireNotNull(LearningDistanceWeight.drawIndex(effectiveWeights, random.nextDouble()))]
        val candidates = groups.getValue(grade).sortedWith(compareBy<Word>({ it.rank }, { it.id }))
        if (candidates.size == 1) return candidates[0]
        // Mildly prefer more frequent words within the band without turning the stream into a fixed list.
        val wordWeights = List(candidates.size) { index ->
            1.0 - 0.5 * index / (candidates.size - 1).toDouble()
        }
        val chosen = LearningDistanceWeight.drawIndex(wordWeights, random.nextDouble()) ?: 0
        return candidates[chosen]
    }

    fun recordAnswer(snapshot: LearningSnapshot, wordId: String, known: Boolean): AnswerResult {
        val words = indexedWords(snapshot)
        val word = requireNotNull(words[wordId]) { "词库中不存在该单词：$wordId" }
        val existing = snapshot.progress.find { it.wordId == wordId }
        val old = existing ?: ReviewProgress(wordId)
        val now = clock()
        val sequence = snapshot.profile.totalAnswers + 1
        val spacedRecognition = known && (old.answerCount == 0 || now >= reviewEligibleAt(old))
        val streak = when {
            !known -> 0
            spacedRecognition -> old.consecutiveKnown + 1
            else -> old.consecutiveKnown
        }
        val streakStart = when {
            !known -> null
            spacedRecognition -> old.knownStreakStartedAt ?: now
            else -> old.knownStreakStartedAt
        }
        // A consolidation milestone requires spaced, consecutive recognition, not
        // two lifetime button presses. Forgetting reopens the learning cycle.
        val mastered = known && (old.isMastered || (spacedRecognition &&
            streak >= MASTERY_STREAK && streakStart != null && now - streakStart >= MASTERY_MIN_SPAN))
        val interval = if (known) knownReviewInterval(streak) else REVIEW_DELAY
        val nextReview = if (known && !spacedRecognition) reviewEligibleAt(old) else now + interval
        val updatedProgress = old.copy(
            correctCount = old.correctCount + if (known) 1 else 0,
            incorrectCount = old.incorrectCount + if (known) 0 else 1,
            consecutiveKnown = streak,
            firstSeenAt = old.firstSeenAt ?: now,
            lastReviewedAt = now,
            lastUnknownAt = if (known) old.lastUnknownAt else now,
            knownStreakStartedAt = streakStart,
            masteredAt = if (mastered) old.masteredAt ?: now else null,
            nextReviewAt = nextReview,
            lastAnsweredSequence = sequence,
            retryAfterSequence = sequence,
        )
        val log = AnswerLog(sequence, wordId, known, now)
        val independentAnswer = old.answerCount == 0 && snapshot.calibration?.wordIds?.contains(wordId) != true &&
            snapshot.logs.none { it.wordId == wordId }
        val updatedProfile = snapshot.profile.copy(
            // Both first-encounter outcomes use the same bounded recognition model.
            // Reviews are repeated evidence about one word, so never add ability points.
            level = if (independentAnswer) {
                val history = independentLearningLogs(snapshot).takeLast(20).map {
                    RecognitionEvidence(words.getValue(it.wordId).difficulty.toDouble(), it.known)
                }
                LearningAbilityUpdater.nextLevel(snapshot.profile.level, word.difficulty, known, history)
            } else snapshot.profile.level,
            totalAnswers = sequence,
            createdAt = snapshot.profile.createdAt.takeIf { it != 0L } ?: now,
        )
        return AnswerResult(
            word = word,
            progress = updatedProgress,
            profile = updatedProfile,
            log = log,
            previousProgress = existing,
            previousProfile = snapshot.profile,
        )
    }

    private fun dueCalibrationAnswers(
        snapshot: LearningSnapshot,
        progress: Map<String, ReviewProgress>,
        now: Long,
    ): List<CalibrationAnswer> {
        val wordsById = indexedWords(snapshot)
        return snapshot.calibration?.answers.orEmpty().filter {
            it.wordId in wordsById && it.wordId !in snapshot.excludedWordIds &&
                now - it.answeredAt >= CALIBRATION_RETURN_DELAY &&
                (progress[it.wordId]?.answerCount ?: 0) == 0
        }.distinctBy { it.wordId }
    }

    internal fun calibrationTarget(snapshot: LearningSnapshot): Int {
        val answeredIds = snapshot.calibration?.answers.orEmpty().mapTo(HashSet()) { it.wordId }
        val remaining = calibrationWords(snapshot).count { it.id !in answeredIds }
        return minOf(PLACEMENT_SAMPLE_TARGET, snapshot.calibration?.targetSamples ?: PLACEMENT_SAMPLE_TARGET,
            answeredIds.size + remaining).coerceAtLeast(0)
    }

    internal fun isCalibrationActive(snapshot: LearningSnapshot): Boolean =
        snapshot.calibration?.let { !it.isComplete && it.answers.size < calibrationTarget(snapshot) }
            ?: (calibrationTarget(snapshot) > 0)

    private fun calibrationWords(snapshot: LearningSnapshot): List<Word> {
        val retired = snapshot.progress.filter { it.isMastered }.mapTo(HashSet()) { it.wordId }
        return snapshot.words.filterNot { !it.studyHeadword || it.id in snapshot.excludedWordIds || it.id in retired }.distinctBy { it.id }
    }

    fun reviewEligibleAt(state: ReviewProgress): Long {
        // Early recognition is logged without postponing an already assigned review.
        if (state.nextReviewAt > 0L) return state.nextReviewAt
        val last = state.lastReviewedAt ?: return state.nextReviewAt
        val lastWasKnown = state.correctCount > 0 && (state.consecutiveKnown > 0 ||
            state.lastUnknownAt == null || state.lastUnknownAt < last)
        val interval = if (lastWasKnown) knownReviewInterval(state.consecutiveKnown.coerceAtLeast(1)) else REVIEW_DELAY
        return last + interval
    }

    private fun isReviewReady(state: ReviewProgress, now: Long): Boolean {
        if (state.answerCount == 0) return false
        return now >= reviewEligibleAt(state)
    }

    private fun orderedLogs(snapshot: LearningSnapshot): List<AnswerLog> {
        val logs = snapshot.logs
        for (i in 1 until logs.size) {
            if (logs[i].sequence < logs[i - 1].sequence) return logs.sortedBy { it.sequence }
        }
        return logs
    }

    private fun firstEncounterLogs(snapshot: LearningSnapshot, orderedLogs: List<AnswerLog>): List<AnswerLog> {
        val seen = HashSet<String>()
        val start = snapshot.calibration?.learningStartSequence ?: snapshot.profile.resetCalibrationSinceSequence
        return orderedLogs.filter { log -> seen.add(log.wordId) && log.sequence > start }
    }

    private data class LogHistoryContext(
        val diagnosticIds: Set<String>,
        val missingHistory: Set<String>,
    )

    private fun buildLogHistoryContext(
        snapshot: LearningSnapshot,
        orderedLogs: List<AnswerLog>,
    ): LogHistoryContext {
        val diagnosticIds = snapshot.calibration?.wordIds.orEmpty().toSet()
        val loggedCounts = orderedLogs.groupingBy { it.wordId }.eachCount()
        // Imported progress can predate the retained logs. Treat that word as a review
        // instead of mistaking the first surviving review for independent evidence.
        val missingHistory = snapshot.progress.filter {
            it.answerCount > (loggedCounts[it.wordId] ?: 0)
        }.mapTo(HashSet()) { it.wordId }
        return LogHistoryContext(diagnosticIds, missingHistory)
    }

    private fun independentLearningLogs(
        snapshot: LearningSnapshot,
        orderedLogs: List<AnswerLog> = orderedLogs(snapshot),
        context: LogHistoryContext = buildLogHistoryContext(snapshot, orderedLogs),
    ): List<AnswerLog> {
        val words = indexedWords(snapshot)
        return firstEncounterLogs(snapshot, orderedLogs).filter {
            it.wordId !in context.diagnosticIds && it.wordId !in context.missingHistory && it.wordId in words
        }
    }

    private fun recentCardKinds(
        snapshot: LearningSnapshot,
        orderedLogs: List<AnswerLog>,
        context: LogHistoryContext = buildLogHistoryContext(snapshot, orderedLogs),
    ): List<LearningCardKind> {
        if (orderedLogs.isEmpty()) return emptyList()
        val seen = HashSet<String>()
        val start = snapshot.calibration?.learningStartSequence ?: snapshot.profile.resetCalibrationSinceSequence
        val limit = maxOf(LearningStreamPolicy.MAX_CONSECUTIVE_NEW, LearningStreamPolicy.MAX_CONSECUTIVE_REVIEW)
        val tail = ArrayDeque<LearningCardKind>(limit + 1)
        for (log in orderedLogs) {
            val isNew = seen.add(log.wordId) && log.sequence > start &&
                log.wordId !in context.diagnosticIds && log.wordId !in context.missingHistory
            if (tail.size == limit) tail.removeFirst()
            tail.addLast(if (isNew) LearningCardKind.NEW else LearningCardKind.REVIEW)
        }
        return tail.toList()
    }

    /** Select within each band so rich content in easier bands cannot hide the harder bands.
     * Sparse/custom dictionaries deliberately fall back instead of ending calibration early. */
    private fun representativeWords(snapshot: LearningSnapshot, excluded: Set<String> = emptySet()): List<Word> {
        val words = calibrationWords(snapshot)
        val assigned = words.filter { it.id in excluded }
        val family = assigned.flatMapTo(HashSet()) { relatedSpellings(it) }
        // Reverse links find the base of an assigned inflection, and then its siblings.
        if (family.isNotEmpty()) {
            val parents = words.filter { word -> relatedSpellings(word).any { it in family } }
            parents.forEach { family.addAll(relatedSpellings(it)) }
        }
        val inflections = words.flatMapTo(HashSet()) { word ->
            word.wordForms.map { it.form.lowercase(java.util.Locale.ROOT) }.filter { it != word.word }
        }
        return words.filter { it.id !in excluded }.groupBy { it.difficulty }.values.flatMap { band ->
            val unrelated = band.filter { word -> relatedSpellings(word).none { it in family } }.ifEmpty { band }
            val content = unrelated.filter {
                it.word !in FUNCTION_WORDS && it.word.matches(HEADWORD) && CONTENT_POS.containsMatchIn(it.partOfSpeech)
            }.ifEmpty { unrelated }
            val explained = content.filter { word ->
                CHINESE.containsMatchIn(word.meaningZh) && word.examples.any { it.en.isNotBlank() }
            }.ifEmpty { content }
            val bilingual = explained.filter { word ->
                word.examples.any { it.en.isNotBlank() && CHINESE.containsMatchIn(it.zh) }
            }.ifEmpty { explained }
            bilingual.filter { it.word !in inflections }.ifEmpty { bilingual }
        }
    }

    private fun relatedSpellings(word: Word): List<String> =
        (listOf(word.word) + word.wordForms.map { it.form } + word.derivatives.map { it.word })
            .map { it.lowercase(java.util.Locale.ROOT) }

    private fun chooseRepresentative(words: List<Word>, random: kotlin.random.Random): Word? {
        if (words.isEmpty()) return null
        // Favor the more common part of a frequency band, with a broad randomized pool.
        val ranked = words.sortedWith(compareBy<Word> { it.rank }.thenBy { it.id })
        val size = maxOf(24, ceil(ranked.size * .6).toInt()).coerceAtMost(ranked.size)
        return ranked[random.nextInt(size)]
    }

    private fun calibrationStartWord(snapshot: LearningSnapshot, previous: Set<String>, random: kotlin.random.Random): Word? {
        val pool = representativeWords(snapshot, previous).ifEmpty { representativeWords(snapshot) }
        if (pool.isEmpty()) return null
        val band = pool.filter { it.difficulty == INITIAL_LEVEL.toInt() }.ifEmpty {
            val bestDistance = pool.minOf { abs(it.difficulty - INITIAL_LEVEL) }
            pool.filter { abs(it.difficulty - INITIAL_LEVEL) <= bestDistance + .01 }
        }
        return chooseRepresentative(band, random)
    }

    private fun chooseCalibrationProbe(snapshot: LearningSnapshot, session: CalibrationSession): Word? {
        val used = session.answers.mapTo(HashSet()) { it.wordId }
        val pool = representativeWords(snapshot, used)
        if (pool.isEmpty()) return null
        val samples = calibrationSamples(snapshot)
        val estimate = estimateAbility(samples, INITIAL_LEVEL)
        val answered = session.answers.size
        val seed = session.seed xor ((answered + 1L) * 6364136223846793005L)
        val random = kotlin.random.Random(seed)
        val reachable = calibrationCandidates(snapshot, session, pool)
        // Coverage remains inside the same evidence-gated bounds as adaptive probes.
        val coverage = answered >= 6 && answered % 4 == 2
        val target = if (coverage) {
            val counts = samples.groupingBy { it.difficulty.toInt() }.eachCount()
            val bands = reachable.map { it.difficulty }.distinct().sorted()
            val least = bands.minOf { counts[it] ?: 0 }
            val underSampled = bands.filter { (counts[it] ?: 0) == least }
            underSampled[random.nextInt(underSampled.size)].toDouble()
        } else {
            val comfort = estimate.level + if (answered < 6) 0.0 else CALIBRATION_COMFORT_STRETCH
            (comfort + random.nextDouble(-CALIBRATION_COMFORT_JITTER, CALIBRATION_COMFORT_JITTER))
                .coerceIn(1.0, 10.0)
        }
        val bestDistance = reachable.minOf { abs(it.difficulty - target) }
        val band = reachable.filter { abs(it.difficulty - target) <= bestDistance + .01 }
        return chooseRepresentative(band, random)
    }

    private fun calibrationCandidates(
        snapshot: LearningSnapshot,
        session: CalibrationSession,
        pool: List<Word>,
    ): List<Word> {
        if (pool.isEmpty()) return emptyList()
        val samples = calibrationSamples(snapshot)
        val last = session.answers.lastOrNull()
        val previous = indexedWords(snapshot)[last?.wordId]?.difficulty ?: INITIAL_LEVEL.toInt()
        if (samples.isEmpty()) {
            val distance = pool.minOf { abs(it.difficulty - INITIAL_LEVEL) }
            return pool.filter { abs(it.difficulty - INITIAL_LEVEL) == distance }
        }
        val estimate = estimateAbility(samples, INITIAL_LEVEL)
        // Two distinct known words at a band (or harder) are needed to unlock the next
        // band. A high posterior from easy answers alone is not enough to unlock 10.
        val confirmed = (1..10).lastOrNull { band ->
            samples.count { it.known && it.difficulty >= band } >= 2
        } ?: 1
        val topCap = when {
            samples.size >= 12 && confirmed >= 9 && estimate.level >= 8.5 -> 10
            samples.size >= 8 && confirmed >= 8 -> 9
            else -> 8
        }
        var ceiling = minOf(topCap, maxOf(INITIAL_LEVEL.toInt(), confirmed + 1), previous + 1)
        if (samples.size < 6) ceiling = minOf(ceiling, 5)
        // An unknown answer immediately eases the next probe; coverage cannot raise it.
        if (last != null && !last.known) ceiling = minOf(ceiling, (previous - 1).coerceAtLeast(1))
        val lower = maxOf(1, previous - if (samples.size < 4) 1 else 2)
        val bounded = pool.filter { it.difficulty in lower..ceiling }
        if (bounded.isNotEmpty()) return bounded
        // A sparse dictionary may not contain any bounded probe. Exhaust the closest
        // easier band first; never choose a random remote band because it has more words.
        val easier = pool.filter { it.difficulty <= ceiling }
        val closest = if (easier.isNotEmpty()) easier.maxOf { it.difficulty } else pool.minOf { it.difficulty }
        return pool.filter { it.difficulty == closest }
    }

    private fun calibrationSamples(snapshot: LearningSnapshot): List<AbilitySample> {
        if (snapshot.calibration?.answers.isNullOrEmpty()) return emptyList()
        val words = indexedWords(snapshot)
        return snapshot.calibration?.answers.orEmpty().distinctBy { it.wordId }.mapNotNull { answer ->
            words[answer.wordId]?.let { AbilitySample(it.difficulty.toDouble(), answer.known) }
        }
    }

    private fun abilitySamples(snapshot: LearningSnapshot): List<AbilitySample> {
        if (snapshot.logs.isEmpty() && snapshot.calibration?.answers.isNullOrEmpty()) return emptyList()
        val words = indexedWords(snapshot)
        val encounters = independentLearningLogs(snapshot)
        val recent = encounters.takeLast(LEARNING_EVIDENCE_WINDOW)
        // A diagnostic answer is one observation, not three independent observations.
        // Its influence decays as independent new-word evidence accumulates.
        val calibrationWeight = (INITIAL_CALIBRATION_WEIGHT * exp(-encounters.size / CALIBRATION_DECAY_SCALE))
            .coerceAtLeast(.25)
        val baseline = calibrationSamples(snapshot).map { it.copy(weight = calibrationWeight) }
        return baseline + recent.mapIndexedNotNull { index, log ->
            words[log.wordId]?.let {
                AbilitySample(it.difficulty.toDouble(), log.known,
                    exp((index - recent.lastIndex) / LEARNING_RECENCY_SCALE))
            }
        }
    }

    /** A weak prior and a Rasch likelihood estimate the initial learning band.
     * The posterior also describes uncertainty; routine learning updates level online.
     * "level" means a band with about 70% expected first-encounter recognition. */
    private fun estimateAbility(samples: List<AbilitySample>, fallback: Double): AbilityEstimate {
        if (samples.isEmpty()) return AbilityEstimate(fallback.coerceIn(1.0, 10.0), 3.0)
        val levels = (0..72).map { 1.0 + it / 8.0 }
        val weights = levels.map { level ->
            var likelihood = -.5 * ((level - INITIAL_LEVEL) / 3.5).pow(2)
            samples.forEach { sample ->
                val probability = (1.0 / (1.0 + exp(-1.25 * (level - sample.difficulty) - .84729786)))
                    .coerceIn(.000001, .999999)
                likelihood += sample.weight * ln(if (sample.known) probability else 1.0 - probability)
            }
            likelihood
        }
        val maximum = weights.max()
        val posterior = weights.map { exp(it - maximum) }
        val normalization = posterior.sum()
        val level = levels.indices.sumOf { levels[it] * posterior[it] } / normalization
        val variance = levels.indices.sumOf { (levels[it] - level).pow(2) * posterior[it] } / normalization
        return AbilityEstimate(level.coerceIn(1.0, 10.0), sqrt(variance))
    }

    fun abilityDescription(snapshot: LearningSnapshot): String {
        val samples = abilitySamples(snapshot)
        if (samples.isEmpty()) return "样本不足，暂不能判断词汇水平。"
        return java.lang.String.format(java.util.Locale.ROOT,
            "当前参考 %d 个独立词的自报认识结果。正式学习仅根据独立新词的首次回答调整水平，认识和不认识使用同一模型，单题最多变化 %.2f 级；复习不改变能力等级。首次校准单独估计起点，不受该单题上限约束。难度尚未经实测标定，仅用于安排学习；不是词汇量或考试等级。",
            samples.size, LearningAbilityUpdater.MAX_STEP)
    }

    private data class AbilitySample(val difficulty: Double, val known: Boolean, val weight: Double = 1.0)
    private data class AbilityEstimate(val level: Double, val deviation: Double)

    companion object {
        const val MASTERY_STREAK = 3
        const val MASTERY_MIN_SPAN = 24 * 60 * 60_000L

        /** Fixed initial steps, then long-term maintenance; failures restart at five minutes. */
        internal fun knownReviewInterval(streak: Int): Long = when (streak.coerceAtLeast(1)) {
            1 -> KNOWN_REVIEW_DELAY
            2 -> 24 * 60 * 60_000L
            3 -> 3 * 24 * 60 * 60_000L
            4 -> 7 * 24 * 60 * 60_000L
            5 -> 14 * 24 * 60 * 60_000L
            6 -> 30 * 24 * 60 * 60_000L
            7 -> 60 * 24 * 60 * 60_000L
            else -> 90 * 24 * 60 * 60_000L
        }
        const val KNOWN_REVIEW_DELAY = 60 * 60_000L
        const val CALIBRATION_RETURN_DELAY = 24 * 60 * 60_000L
        const val INITIAL_LEVEL = 3.0
        const val REVIEW_DELAY = 5 * 60_000L
        private const val CALIBRATION_COMFORT_STRETCH = .3
        private const val CALIBRATION_COMFORT_JITTER = .4
        const val MIN_PLACEMENT_SAMPLES = 20
        const val MAX_PLACEMENT_SAMPLES = 20
        private val CONTENT_POS = Regex("(^|[\\s,;/])(?:n|v|vt|vi|adj|adv)(?:\\.|$|[\\s,;/])", RegexOption.IGNORE_CASE)
        private val HEADWORD = Regex("[a-z]{3,18}")
        private val CHINESE = Regex("[\\u3400-\\u9fff]")
        private val FUNCTION_WORDS = setOf(
            "the", "and", "for", "with", "from", "that", "this", "those", "these", "there", "their",
            "have", "has", "had", "are", "was", "were", "been", "being", "shall", "will", "would",
            "could", "should", "does", "did", "can", "may", "must", "not", "but", "into", "onto",
            "you", "your", "they", "them", "its", "our", "ours", "who", "which", "what", "when", "where",
            "all", "any", "some", "each", "every", "both", "either", "neither", "none", "another", "other",
            "many", "much", "more", "most", "few", "less", "least", "her", "hers", "his", "him", "she",
        )
        private const val INITIAL_CALIBRATION_WEIGHT = 1.0
        // This window describes the accumulated evidence and uncertainty. Published
        // routine-learning levels are updated directly in recordAnswer, once per new word.
        private const val LEARNING_EVIDENCE_WINDOW = 200
        private const val LEARNING_RECENCY_SCALE = 96.0
        private const val CALIBRATION_DECAY_SCALE = 120.0
    }
}
