package com.yuxuan.lingo.data

import com.yuxuan.lingo.domain.Collocation
import com.yuxuan.lingo.domain.Confusable
import com.yuxuan.lingo.domain.Derivative
import com.yuxuan.lingo.domain.Example
import com.yuxuan.lingo.domain.Word
import com.yuxuan.lingo.domain.Synonym
import com.yuxuan.lingo.domain.WordForm
import android.util.JsonReader
import android.util.JsonToken
import java.io.Reader
import java.io.FilterInputStream
import java.io.InputStream
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

internal data class PreparedVocabularyBundle(
    val words: List<Word>,
    val byId: Map<String, Word>,
    val supplementalPronunciations: Map<String, Pair<String, String>>,
)

/** The packaged public-data vocabulary is validated before its atomic first-run import. */
internal object WordJsonCodec {
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    /** Complete build-time unified cache (LINGOV06): words, headword flags, and supplemental IPAs in one pass. */
    fun readPreparedBundle(
        input: InputStream,
        sourceHash: String,
        expectedCount: Int,
        inflections: Set<String>? = null,
    ): PreparedVocabularyBundle {
        val data = VocabularyInput(input)
        val magic = ByteArray(8).also(data::readFully)
        require(magic.contentEquals("LINGOV06".toByteArray(Charsets.US_ASCII))) { "词库缓存版本错误" }
        require(data.rawString() == sourceHash) { "词库缓存来源错误" }
        val count = data.readInt()
        require(count == expectedCount && count in 1..100_000) { "词库缓存数量错误" }
        data.readStringTable()
        val byId = HashMap<String, Word>(count * 4 / 3 + 1)
        val words = ArrayList<Word>(count)
        repeat(count) {
            val id = data.string()
            val wordText = data.string()
            val pronUs = data.string()
            val pos = data.string()
            val meaning = data.string()
            val difficulty = data.readInt()
            val rank = data.readInt()
            val examples = data.items { Example(string(), string()) }
            val collocations = data.items { Collocation(string(), string()) }
            val derivatives = data.items { Derivative(string(), string()) }
            val confusables = data.items { Confusable(string(), string(), string()) }
            val wordForms = data.items { WordForm(string(), string()) }
            val synonyms = data.items { Synonym(string(), string(), string()) }
            val pronUk = data.string()
            val headwordFlag = data.readUnsignedByte()
            require(headwordFlag == 0 || headwordFlag == 1) { "词库缓存词头标记错误" }
            val word = Word(
                id = id, word = wordText, pronunciationUs = pronUs,
                partOfSpeech = pos, meaningZh = meaning,
                difficulty = difficulty, rank = rank,
                examples = examples, collocations = collocations,
                derivatives = derivatives, confusables = confusables,
                wordForms = wordForms, synonyms = synonyms,
                pronunciationUk = pronUk,
                studyHeadword = if (inflections != null) id !in inflections else headwordFlag == 1,
            )
            require(word.id == word.word && word.id.isNotBlank() && byId.put(word.id, word) == null) { "词库缓存单词错误" }
            require(word.difficulty in 1..10 && word.meaningZh.isNotBlank()) { "词库缓存内容错误" }
            words.add(word)
        }
        val suppCount = data.readInt()
        require(suppCount in 0..100_000) { "词库补充音标数量错误" }
        val supplemental: Map<String, Pair<String, String>> = if (suppCount == 0) {
            emptyMap()
        } else {
            HashMap<String, Pair<String, String>>(suppCount * 4 / 3 + 1).also { map ->
                repeat(suppCount) {
                    val spelling = data.string()
                    val us = data.string()
                    val uk = data.string()
                    require(spelling.isNotBlank() && map.put(spelling, us to uk) == null) { "词库补充音标错误" }
                }
            }
        }
        require(data.isEof()) { "词库缓存包含多余数据" }
        return PreparedVocabularyBundle(words, byId, supplemental)
    }

    fun readPreparedVocabulary(
        input: InputStream,
        sourceHash: String,
        expectedCount: Int,
        inflections: Set<String>? = null,
    ): List<Word> = readPreparedBundle(input, sourceHash, expectedCount, inflections).words

    private class VocabularyInput(private val input: InputStream) {
        private val buffer = ByteArray(65_536)
        private var pos = 0
        private var limit = 0
        private var scratch = ByteArray(1024)
        private lateinit var strings: Array<String>

        private fun ensureAvailable(needed: Int) {
            if (limit - pos >= needed) return
            val remaining = limit - pos
            if (remaining > 0) System.arraycopy(buffer, pos, buffer, 0, remaining)
            pos = 0
            limit = remaining
            while (limit < needed) {
                val read = input.read(buffer, limit, buffer.size - limit)
                if (read == -1) throw java.io.EOFException("Unexpected end of vocabulary stream")
                limit += read
            }
        }

        fun isEof(): Boolean {
            if (pos < limit) return false
            return input.read() == -1
        }

        fun readUnsignedByte(): Int {
            ensureAvailable(1)
            return buffer[pos++].toInt() and 0xFF
        }

        fun readInt(): Int {
            ensureAvailable(4)
            val b0 = buffer[pos].toInt() and 0xFF
            val b1 = buffer[pos + 1].toInt() and 0xFF
            val b2 = buffer[pos + 2].toInt() and 0xFF
            val b3 = buffer[pos + 3].toInt() and 0xFF
            pos += 4
            return (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
        }

        fun readFully(target: ByteArray, offset: Int = 0, length: Int = target.size) {
            var out = offset
            var remaining = length
            while (remaining > 0) {
                val available = limit - pos
                if (available > 0) {
                    val chunk = minOf(available, remaining)
                    System.arraycopy(buffer, pos, target, out, chunk)
                    pos += chunk
                    out += chunk
                    remaining -= chunk
                } else if (remaining >= buffer.size) {
                    val read = input.read(target, out, remaining)
                    if (read == -1) throw java.io.EOFException("Unexpected end of vocabulary stream")
                    out += read
                    remaining -= read
                } else {
                    pos = 0
                    val read = input.read(buffer, 0, buffer.size)
                    if (read == -1) throw java.io.EOFException("Unexpected end of vocabulary stream")
                    limit = read
                }
            }
        }

        fun readStringTable() {
            val count = readInt()
            require(count in 1..1_000_000) { "词库字符串表数量错误" }
            strings = Array(count) { rawString() }
        }

        fun string(): String {
            val index = readInt()
            require(index in strings.indices) { "词库字符串引用错误" }
            return strings[index]
        }

        fun rawString(): String {
            val length = readInt()
            require(length in 0..1_048_576) { "词库缓存字符串长度错误" }
            if (length == 0) return ""
            if (pos + length <= limit) {
                val result = String(buffer, pos, length, Charsets.UTF_8)
                pos += length
                return result
            }
            if (scratch.size < length) scratch = ByteArray(length)
            readFully(scratch, 0, length)
            return String(scratch, 0, length, Charsets.UTF_8)
        }

        inline fun <T> items(readItem: VocabularyInput.() -> T): List<T> {
            val count = readInt()
            if (count == 0) return emptyList()
            require(count in 1..10_000) { "词库缓存列表长度错误" }
            val result = ArrayList<T>(count)
            repeat(count) { result.add(readItem()) }
            return result
        }
    }

    /** Validates the exact bytes Room copies as well as the binary cache at EOF. */
    fun checkedStream(input: InputStream, expectedHash: String): InputStream {
        val digest = MessageDigest.getInstance("SHA-256")
        return object : FilterInputStream(DigestInputStream(input, digest)) {
            private var verified = false
            private fun verify() {
                if (verified) return
                val bytes = digest.digest()
                val chars = CharArray(bytes.size * 2)
                for (i in bytes.indices) {
                    val v = bytes[i].toInt() and 0xFF
                    chars[i * 2] = HEX_CHARS[v ushr 4]
                    chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
                }
                if (!String(chars).equals(expectedHash, ignoreCase = false)) throw IOException("预编译词库校验失败")
                verified = true
            }
            override fun read(): Int = super.read().also { if (it == -1) verify() }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
                `in`.read(buffer, offset, length).also { if (it == -1) verify() }
        }
    }

    /** Read only canonical IDs when an older install lacks the active-ID metadata and
     * the optional binary cache is unavailable. Large detail payloads are skipped. */
    fun readVocabularyIds(reader: Reader): Set<String> {
        val json = JsonReader(reader)
        val ids = HashSet<String>()
        json.beginArray()
        while (json.hasNext()) {
            var id: String? = null
            var spelling: String? = null
            json.beginObject()
            while (json.hasNext()) {
                when (json.nextName()) {
                    "id" -> id = json.nextString().trim()
                    "word" -> spelling = json.nextString().trim()
                    else -> json.skipValue()
                }
            }
            json.endObject()
            val canonical = id ?: spelling
            require(!canonical.isNullOrBlank() && canonical == spelling && ids.add(canonical)) { "词库单词 ID 错误" }
        }
        json.endArray()
        require(ids.isNotEmpty() && json.peek() == JsonToken.END_DOCUMENT) { "词库内容错误" }
        return ids
    }

    /** Caller owns the reader. At most one JSON object is materialized at a time. */
    fun readVocabulary(reader: Reader): Sequence<WordEntity> = sequence {
        val json = JsonReader(reader)
        val ids = HashSet<String>()
        json.beginArray()
        while (json.hasNext()) {
            val payload = readValue(json) as JSONObject
            val word = decode(payload)
            require(ids.add(word.id)) { "词库包含重复单词：${word.id}" }
            yield(WordEntity(word.id, word.difficulty, word.rank, encode(word)))
        }
        json.endArray()
        require(ids.isNotEmpty()) { "内置词库为空" }
        require(json.peek() == JsonToken.END_DOCUMENT) { "词库包含多余数据" }
    }

    private fun readValue(reader: JsonReader): Any = when (reader.peek()) {
        JsonToken.BEGIN_OBJECT -> JSONObject().also { value ->
            reader.beginObject()
            while (reader.hasNext()) value.put(reader.nextName(), readValue(reader))
            reader.endObject()
        }
        JsonToken.BEGIN_ARRAY -> JSONArray().also { value ->
            reader.beginArray()
            while (reader.hasNext()) value.put(readValue(reader))
            reader.endArray()
        }
        JsonToken.STRING -> reader.nextString()
        JsonToken.NUMBER -> reader.nextString().let { it.toLongOrNull() ?: it.toDouble() }
        JsonToken.BOOLEAN -> reader.nextBoolean()
        JsonToken.NULL -> {
            reader.nextNull()
            JSONObject.NULL
        }
        else -> error("无效词库 JSON")
    }

    fun decode(payload: String): Word = decode(JSONObject(payload))

    /** Recovery import stores learning fields only; empty optional fields are omitted. */
    fun encode(word: Word): String = JSONObject().apply {
        put("id", word.id)
        put("word", word.word)
        put("pronunciationUs", word.pronunciationUs)
        if (word.pronunciationUk.isNotEmpty()) put("pronunciationUk", word.pronunciationUk)
        if (!word.studyHeadword) put("studyHeadword", false)
        put("partOfSpeech", word.partOfSpeech)
        put("meaningZh", word.meaningZh)
        put("difficulty", word.difficulty)
        put("rank", word.rank)
        fun rows(values: List<JSONObject>) = JSONArray().apply { values.forEach { put(it) } }
        fun row(vararg fields: Pair<String, String>) = JSONObject().apply { fields.forEach { put(it.first, it.second) } }
        if (word.examples.isNotEmpty()) put("examples", rows(word.examples.map { row("en" to it.en, "zh" to it.zh) }))
        if (word.collocations.isNotEmpty()) put("collocations", rows(word.collocations.map { row("en" to it.en, "zh" to it.zh) }))
        if (word.derivatives.isNotEmpty()) put("derivatives", rows(word.derivatives.map { row("word" to it.word, "meaningZh" to it.meaningZh) }))
        if (word.confusables.isNotEmpty()) {
            put("confusables", rows(word.confusables.map {
                row("word" to it.word, "meaningZh" to it.meaningZh, "note" to it.note)
            }))
        }
        if (word.wordForms.isNotEmpty()) put("wordForms", rows(word.wordForms.map { row("word" to it.form, "meaningZh" to it.label) }))
        if (word.synonyms.isNotEmpty()) {
            put("synonyms", rows(word.synonyms.map {
                JSONObject().apply {
                    put("word", it.word)
                    put("meaningZh", it.meaningZh)
                    if (it.senseEn.isNotEmpty()) put("senseEn", it.senseEn)
                }
            }))
        }
    }.toString()

    private fun decode(value: JSONObject): Word {
        val spelling = value.getString("word").trim()
        val id = value.optString("id", spelling).trim()
        val difficulty = value.getInt("difficulty")
        require(spelling.isNotBlank() && id == spelling) { "词库单词 ID 必须与拼写相同" }
        require(difficulty in 1..10) { "$spelling 的难度必须介于 1 与 10" }
        val meaning = value.getString("meaningZh").trim()
        require(meaning.isNotBlank()) { "$spelling 缺少中文释义" }
        return Word(
            id = id,
            word = spelling,
            pronunciationUs = value.getString("pronunciationUs"),
            partOfSpeech = value.getString("partOfSpeech"),
            meaningZh = meaning,
            difficulty = difficulty,
            rank = value.getInt("rank"),
            examples = value.optJSONArray("examples").objects {
                Example(it.getString("en"), it.getString("zh"), it.optString("attribution"), it.optString("sourceUrl"))
            },
            collocations = value.optJSONArray("collocations").objects {
                Collocation(it.getString("en"), it.getString("zh"))
            },
            derivatives = value.optJSONArray("derivatives").objects {
                Derivative(it.getString("word"), it.getString("meaningZh"))
            },
            confusables = value.optJSONArray("confusables").objects {
                Confusable(it.getString("word"), it.getString("meaningZh"), it.getString("note"))
            },
            wordForms = value.optJSONArray("wordForms").objects {
                WordForm(it.getString("word"), it.getString("meaningZh"))
            },
            synonyms = value.optJSONArray("synonyms").objects {
                Synonym(it.getString("word"), it.getString("meaningZh"), it.optString("senseEn"))
            },
            pronunciationUk = value.optString("pronunciationUk", ""),
            studyHeadword = value.optBoolean("studyHeadword", true),
        )
    }

    private fun <T> JSONArray?.objects(transform: (JSONObject) -> T): List<T> =
        if (this == null) emptyList() else List(length()) { transform(getJSONObject(it)) }
}
