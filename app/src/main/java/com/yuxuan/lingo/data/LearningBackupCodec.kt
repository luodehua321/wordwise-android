package com.yuxuan.lingo.data

import com.yuxuan.lingo.domain.AnswerLog
import com.yuxuan.lingo.domain.CalibrationAnswer
import com.yuxuan.lingo.domain.CalibrationSession
import com.yuxuan.lingo.domain.DailyStudyTime
import com.yuxuan.lingo.domain.LearningScheduler
import com.yuxuan.lingo.domain.LearningSnapshot
import com.yuxuan.lingo.domain.PLACEMENT_SAMPLE_TARGET
import com.yuxuan.lingo.domain.ProfileNames
import com.yuxuan.lingo.domain.ReviewProgress
import com.yuxuan.lingo.domain.UserProfile
import java.time.LocalDate

data class LearningBackup(
    val exportedAt: Long,
    val profile: UserProfile,
    val progress: List<ReviewProgress>,
    val logs: List<AnswerLog>,
    val studyTimes: List<DailyStudyTime>,
    val excludedWordIds: Set<String>,
    val calibration: CalibrationSession?,
)

/** Pure-Kotlin RFC 8259 JSON codec for offline learner backups (no Android or external deps). */
internal object LearningBackupCodec {
    const val FORMAT = "wordwise-backup"
    const val VERSION = 1
    private const val MAX_INPUT_CHARS = 50 * 1024 * 1024

    fun encode(snapshot: LearningSnapshot, exportedAt: Long): String {
        val out = StringBuilder(4096)
        out.append('{')
        field(out, "format", FORMAT, first = true)
        field(out, "version", VERSION)
        field(out, "exportedAt", exportedAt)
        out.append(",\"profile\":{")
        val p = snapshot.profile
        field(out, "name", p.name, first = true)
        field(out, "dailyGoal", p.dailyGoal)
        field(out, "level", if (p.level.isFinite()) p.level.coerceIn(1.0, 10.0) else LearningScheduler.INITIAL_LEVEL)
        field(out, "totalAnswers", p.totalAnswers)
        field(out, "createdAt", p.createdAt)
        field(out, "resetCalibrationSinceSequence", p.resetCalibrationSinceSequence)
        out.append('}')

        out.append(",\"progress\":[")
        snapshot.progress.forEachIndexed { i, item ->
            if (i > 0) out.append(',')
            out.append('{')
            field(out, "wordId", item.wordId, first = true)
            field(out, "correctCount", item.correctCount)
            field(out, "incorrectCount", item.incorrectCount)
            field(out, "consecutiveKnown", item.consecutiveKnown)
            nullableLongField(out, "firstSeenAt", item.firstSeenAt)
            nullableLongField(out, "lastReviewedAt", item.lastReviewedAt)
            nullableLongField(out, "lastUnknownAt", item.lastUnknownAt)
            nullableLongField(out, "knownStreakStartedAt", item.knownStreakStartedAt)
            nullableLongField(out, "masteredAt", item.masteredAt)
            field(out, "nextReviewAt", item.nextReviewAt)
            field(out, "lastAnsweredSequence", item.lastAnsweredSequence)
            field(out, "retryAfterSequence", item.retryAfterSequence)
            out.append('}')
        }
        out.append(']')

        out.append(",\"logs\":[")
        snapshot.logs.forEachIndexed { i, log ->
            if (i > 0) out.append(',')
            out.append('{')
            field(out, "sequence", log.sequence, first = true)
            field(out, "wordId", log.wordId)
            field(out, "known", log.known)
            field(out, "answeredAt", log.answeredAt)
            out.append('}')
        }
        out.append(']')

        out.append(",\"studyTimes\":[")
        snapshot.studyTimes.forEachIndexed { i, day ->
            if (i > 0) out.append(',')
            out.append('{')
            field(out, "date", day.date, first = true)
            field(out, "elapsedMillis", day.elapsedMillis)
            out.append('}')
        }
        out.append(']')

        out.append(",\"excludedWordIds\":[")
        snapshot.excludedWordIds.sorted().forEachIndexed { i, id ->
            if (i > 0) out.append(',')
            appendQuoted(out, id)
        }
        out.append(']')

        out.append(",\"calibration\":")
        val cal = snapshot.calibration
        if (cal == null) {
            out.append("null")
        } else {
            out.append('{')
            field(out, "id", cal.id, first = true)
            field(out, "startedAt", cal.startedAt)
            field(out, "seed", cal.seed)
            out.append(",\"wordIds\":[")
            cal.wordIds.forEachIndexed { i, id ->
                if (i > 0) out.append(',')
                appendQuoted(out, id)
            }
            out.append(']')
            field(out, "learningStartSequence", cal.learningStartSequence)
            field(out, "targetSamples", cal.targetSamples)
            out.append(",\"answers\":[")
            cal.answers.forEachIndexed { i, ans ->
                if (i > 0) out.append(',')
                out.append('{')
                field(out, "wordId", ans.wordId, first = true)
                field(out, "known", ans.known)
                field(out, "answeredAt", ans.answeredAt)
                out.append('}')
            }
            out.append("]}")
        }
        out.append('}')
        return out.toString()
    }

    fun decode(raw: String): LearningBackup {
        require(raw.isNotBlank() && raw.length <= MAX_INPUT_CHARS) { "备份文件内容为空或过大" }
        val root = JsonParser(raw).parseRootObject()
        require(root.reqString("format") == FORMAT) { "不是有效的知词备份文件" }
        val version = root.reqInt("version")
        require(version == VERSION) { "不支持的备份版本：$version" }
        val exportedAt = root.optLong("exportedAt", 0L)

        val profileObj = root.reqObject("profile")
        val rawLevel = profileObj.reqDouble("level")
        require(rawLevel.isFinite()) { "备份中的学习水平无效" }
        val totalAnswers = profileObj.reqLong("totalAnswers")
        require(totalAnswers >= 0L) { "备份中的作答总数无效" }
        val profile = UserProfile(
            name = ProfileNames.normalize(profileObj.optString("name", "学习者")),
            dailyGoal = profileObj.optInt("dailyGoal", 20).coerceIn(1, 200),
            level = rawLevel.coerceIn(1.0, 10.0),
            totalAnswers = totalAnswers,
            createdAt = profileObj.optLong("createdAt", 0L).coerceAtLeast(0L),
            resetCalibrationSinceSequence = profileObj.optLong("resetCalibrationSinceSequence", 0L).coerceAtLeast(0L),
        )

        val progressIds = HashSet<String>()
        val progress = root.reqArray("progress").map { entry ->
            val obj = entry.asObject("progress 条目")
            val wordId = obj.reqString("wordId").trim()
            require(wordId.isNotBlank() && progressIds.add(wordId)) { "备份中的学习进度包含重复或空词条" }
            val correctCount = obj.reqInt("correctCount")
            val incorrectCount = obj.reqInt("incorrectCount")
            val consecutiveKnown = obj.reqInt("consecutiveKnown")
            require(correctCount >= 0 && incorrectCount >= 0 && consecutiveKnown >= 0) { "备份中的计数无效" }
            ReviewProgress(
                wordId = wordId,
                correctCount = correctCount,
                incorrectCount = incorrectCount,
                consecutiveKnown = consecutiveKnown,
                firstSeenAt = obj.optNullableLong("firstSeenAt"),
                lastReviewedAt = obj.optNullableLong("lastReviewedAt"),
                lastUnknownAt = obj.optNullableLong("lastUnknownAt"),
                knownStreakStartedAt = obj.optNullableLong("knownStreakStartedAt"),
                masteredAt = obj.optNullableLong("masteredAt"),
                nextReviewAt = obj.optLong("nextReviewAt", 0L).coerceAtLeast(0L),
                lastAnsweredSequence = obj.optLong("lastAnsweredSequence", 0L).coerceAtLeast(0L),
                retryAfterSequence = obj.optLong("retryAfterSequence", 0L).coerceAtLeast(0L),
            )
        }

        val sequences = HashSet<Long>()
        val logs = root.reqArray("logs").map { entry ->
            val obj = entry.asObject("logs 条目")
            val sequence = obj.reqLong("sequence")
            val wordId = obj.reqString("wordId").trim()
            require(sequence > 0L && sequences.add(sequence) && wordId.isNotBlank()) { "备份中的答题记录无效" }
            AnswerLog(
                sequence = sequence,
                wordId = wordId,
                known = obj.reqBoolean("known"),
                answeredAt = obj.reqLong("answeredAt"),
            )
        }.sortedBy { it.sequence }

        val dates = HashSet<String>()
        val studyTimes = root.reqArray("studyTimes").map { entry ->
            val obj = entry.asObject("studyTimes 条目")
            val date = obj.reqString("date").trim()
            runCatching { LocalDate.parse(date) }.getOrElse { throw IllegalArgumentException("备份中的学习日期无效：$date") }
            require(dates.add(date)) { "备份中的学习日期重复：$date" }
            val elapsed = obj.reqLong("elapsedMillis")
            require(elapsed >= 0L) { "备份中的学习用时无效" }
            DailyStudyTime(date, elapsed)
        }.sortedBy { it.date }

        val excludedWordIds = root.reqArray("excludedWordIds").mapTo(LinkedHashSet()) { item ->
            val id = item.asString("excludedWordIds 条目").trim()
            require(id.isNotBlank()) { "备份中的已学会列表包含空词条" }
            id
        }

        val calibrationValue = root["calibration"]
        val calibration = if (calibrationValue == null) null else {
            val obj = calibrationValue.asObject("calibration")
            val id = obj.reqString("id").trim()
            require(id.isNotBlank()) { "备份中的校准记录缺少标识" }
            val wordIds = obj.reqArray("wordIds").map { item ->
                item.asString("calibration.wordIds 条目").trim().also { require(it.isNotBlank()) { "校准词条不能为空" } }
            }
            val answers = obj.reqArray("answers").map { item ->
                val ansObj = item.asObject("calibration.answers 条目")
                val wordId = ansObj.reqString("wordId").trim()
                require(wordId.isNotBlank()) { "校准回答词条不能为空" }
                CalibrationAnswer(wordId, ansObj.reqBoolean("known"), ansObj.reqLong("answeredAt"))
            }
            CalibrationSession(
                id = id,
                startedAt = obj.reqLong("startedAt"),
                seed = obj.reqLong("seed"),
                wordIds = wordIds,
                learningStartSequence = obj.optLong("learningStartSequence", 0L).coerceAtLeast(0L),
                answers = answers,
                targetSamples = obj.optInt("targetSamples", PLACEMENT_SAMPLE_TARGET).coerceIn(0, PLACEMENT_SAMPLE_TARGET),
            )
        }

        return LearningBackup(exportedAt, profile, progress, logs, studyTimes, excludedWordIds, calibration)
    }

    private fun field(out: StringBuilder, key: String, value: String, first: Boolean = false) {
        if (!first) out.append(',')
        appendQuoted(out, key)
        out.append(':')
        appendQuoted(out, value)
    }

    private fun field(out: StringBuilder, key: String, value: Int, first: Boolean = false) {
        if (!first) out.append(',')
        appendQuoted(out, key)
        out.append(':').append(value)
    }

    private fun field(out: StringBuilder, key: String, value: Long, first: Boolean = false) {
        if (!first) out.append(',')
        appendQuoted(out, key)
        out.append(':').append(value)
    }

    private fun field(out: StringBuilder, key: String, value: Double, first: Boolean = false) {
        if (!first) out.append(',')
        appendQuoted(out, key)
        out.append(':').append(value)
    }

    private fun field(out: StringBuilder, key: String, value: Boolean, first: Boolean = false) {
        if (!first) out.append(',')
        appendQuoted(out, key)
        out.append(':').append(value)
    }

    private fun nullableLongField(out: StringBuilder, key: String, value: Long?) {
        out.append(',')
        appendQuoted(out, key)
        out.append(':').append(value?.toString() ?: "null")
    }

    private fun appendQuoted(out: StringBuilder, text: String) {
        out.append('"')
        for (ch in text) {
            when (ch) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (ch.code < 0x20) {
                    out.append("\\u")
                    out.append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    out.append(ch)
                }
            }
        }
        out.append('"')
    }

    private class JsonParser(private val text: String) {
        private var pos = 0

        fun parseRootObject(): Map<String, Any?> {
            skipWhitespace()
            val obj = parseObject()
            skipWhitespace()
            require(pos == text.length) { "备份文件包含多余内容" }
            return obj
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            require(pos < text.length) { "备份文件不完整" }
            return when (text[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> { consume("true"); true }
                'f' -> { consume("false"); false }
                'n' -> { consume("null"); null }
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("备份 JSON 格式错误")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            skipWhitespace()
            val map = LinkedHashMap<String, Any?>()
            if (peek() == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                map[key] = parseValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("备份 JSON 对象格式错误")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            skipWhitespace()
            val list = ArrayList<Any?>()
            if (peek() == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("备份 JSON 数组格式错误")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        require(pos < text.length) { "备份 JSON 转义不完整" }
                        when (val esc = text[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                require(pos + 4 <= text.length) { "备份 JSON Unicode 转义不完整" }
                                val code = text.substring(pos, pos + 4).toIntOrNull(16)
                                    ?: throw IllegalArgumentException("备份 JSON Unicode 转义无效")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("备份 JSON 转义无效：\\$esc")
                        }
                    }
                    else -> {
                        require(ch.code >= 0x20) { "备份 JSON 字符串包含非法控制字符" }
                        sb.append(ch)
                    }
                }
            }
            throw IllegalArgumentException("备份 JSON 字符串未闭合")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek() == '-') pos++
            require(pos < text.length && text[pos] in '0'..'9') { "备份 JSON 数字无效" }
            if (text[pos] == '0') {
                pos++
            } else {
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            var floating = false
            if (peek() == '.') {
                floating = true
                pos++
                require(pos < text.length && text[pos] in '0'..'9') { "备份 JSON 小数无效" }
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            if (peek() == 'e' || peek() == 'E') {
                floating = true
                pos++
                if (peek() == '+' || peek() == '-') pos++
                require(pos < text.length && text[pos] in '0'..'9') { "备份 JSON 指数无效" }
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            val token = text.substring(start, pos)
            return if (floating) {
                token.toDoubleOrNull() ?: throw IllegalArgumentException("备份 JSON 浮点数无效：$token")
            } else {
                token.toLongOrNull() ?: token.toDoubleOrNull() ?: throw IllegalArgumentException("备份 JSON 数字无效：$token")
            }
        }

        private fun consume(expected: String) {
            require(text.regionMatches(pos, expected, 0, expected.length)) { "备份 JSON 关键字无效" }
            pos += expected.length
        }

        private fun expect(ch: Char) {
            require(pos < text.length && text[pos] == ch) { "备份 JSON 缺少期望字符：$ch" }
            pos++
        }

        private fun peek(): Char? = if (pos < text.length) text[pos] else null

        private fun skipWhitespace() {
            while (pos < text.length) {
                when (text[pos]) {
                    ' ', '\t', '\r', '\n' -> pos++
                    else -> return
                }
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun Any?.asObject(label: String): Map<String, Any?> =
        this as? Map<String, Any?> ?: throw IllegalArgumentException("备份字段类型错误：$label")

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.reqObject(key: String): Map<String, Any?> =
        this[key].asObject(key)

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.reqArray(key: String): List<Any?> =
        this[key] as? List<Any?> ?: throw IllegalArgumentException("备份字段类型错误：$key")

    private fun Any?.asString(label: String): String =
        this as? String ?: throw IllegalArgumentException("备份字段类型错误：$label")

    private fun Map<String, Any?>.reqString(key: String): String = this[key].asString(key)

    private fun Map<String, Any?>.optString(key: String, default: String): String =
        when (val v = this[key]) {
            null -> default
            is String -> v
            else -> throw IllegalArgumentException("备份字段类型错误：$key")
        }

    private fun Map<String, Any?>.reqBoolean(key: String): Boolean =
        this[key] as? Boolean ?: throw IllegalArgumentException("备份字段类型错误：$key")

    private fun Map<String, Any?>.reqInt(key: String): Int {
        val n = this[key] as? Number ?: throw IllegalArgumentException("备份字段类型错误：$key")
        val longVal = n.toLong()
        require(longVal in Int.MIN_VALUE..Int.MAX_VALUE && n.toDouble() == longVal.toDouble()) { "备份字段整数无效：$key" }
        return longVal.toInt()
    }

    private fun Map<String, Any?>.optInt(key: String, default: Int): Int =
        if (this[key] == null) default else reqInt(key)

    private fun Map<String, Any?>.reqLong(key: String): Long {
        val n = this[key] as? Number ?: throw IllegalArgumentException("备份字段类型错误：$key")
        return if (n is Long) n else {
            val longVal = n.toLong()
            require(n.toDouble() == longVal.toDouble()) { "备份字段整数无效：$key" }
            longVal
        }
    }

    private fun Map<String, Any?>.optLong(key: String, default: Long): Long =
        if (this[key] == null) default else reqLong(key)

    private fun Map<String, Any?>.optNullableLong(key: String): Long? =
        if (this[key] == null) null else reqLong(key)

    private fun Map<String, Any?>.reqDouble(key: String): Double {
        val n = this[key] as? Number ?: throw IllegalArgumentException("备份字段类型错误：$key")
        return n.toDouble()
    }
}
