package com.yuxuan.lingo.data

import com.yuxuan.lingo.domain.Collocation
import com.yuxuan.lingo.domain.Example
import com.yuxuan.lingo.domain.Word
import com.yuxuan.lingo.domain.WordForm
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

class WordJsonCodecTest {
    @Test fun unifiedBinaryReaderDecodesWordsHeadwordFlagsAndSupplementalReadingsInOnePass() {
        val strings = listOf(
            "", "apple", "/ˈæpəl/", "n.", "苹果",
            "I eat an apple.", "我吃一个苹果。", "apple pie", "苹果派",
            "apples", "复数", "/ˈæp(ə)l/", "liked", "v.", "喜欢（like 的过去式）",
            "abominate", "/əˈbɒmɪneɪt/",
        )
        val index = strings.withIndex().associate { it.value to it.index }
        val payload = ByteArrayOutputStream().apply {
            DataOutputStream(this).use { out ->
                out.write("LINGOV06".toByteArray(Charsets.US_ASCII))
                fun writeStr(s: String) {
                    val bytes = s.toByteArray(Charsets.UTF_8)
                    out.writeInt(bytes.size)
                    out.write(bytes)
                }
                writeStr("source-sha")
                out.writeInt(2) // word count
                out.writeInt(strings.size)
                strings.forEach(::writeStr)

                // Word 1: apple (studyHeadword = 1)
                listOf("apple", "apple", "/ˈæpəl/", "n.", "苹果").forEach { out.writeInt(index.getValue(it)) }
                out.writeInt(1); out.writeInt(100)
                out.writeInt(1); out.writeInt(index.getValue("I eat an apple.")); out.writeInt(index.getValue("我吃一个苹果。"))
                out.writeInt(1); out.writeInt(index.getValue("apple pie")); out.writeInt(index.getValue("苹果派"))
                out.writeInt(0) // derivatives
                out.writeInt(0) // confusables
                out.writeInt(1); out.writeInt(index.getValue("apples")); out.writeInt(index.getValue("复数"))
                out.writeInt(0) // synonyms
                out.writeInt(index.getValue("/ˈæp(ə)l/"))
                out.writeByte(1)

                // Word 2: liked (studyHeadword = 0)
                listOf("liked", "liked", "", "v.", "喜欢（like 的过去式）").forEach { out.writeInt(index.getValue(it)) }
                out.writeInt(2); out.writeInt(200)
                repeat(6) { out.writeInt(0) }
                out.writeInt(0)
                out.writeByte(0)

                // Supplemental pronunciations: 1 entry (abominate: us="", uk="/əˈbɒmɪneɪt/")
                out.writeInt(1)
                out.writeInt(index.getValue("abominate"))
                out.writeInt(index.getValue(""))
                out.writeInt(index.getValue("/əˈbɒmɪneɪt/"))
            }
        }.toByteArray()

        val hash = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        val bundle = WordJsonCodec.checkedStream(ByteArrayInputStream(payload), hash).use { stream ->
            WordJsonCodec.readPreparedBundle(stream, "source-sha", 2)
        }
        assertEquals(2, bundle.words.size)
        assertEquals(
            Word(
                id = "apple", word = "apple", pronunciationUs = "/ˈæpəl/",
                partOfSpeech = "n.", meaningZh = "苹果", difficulty = 1, rank = 100,
                examples = listOf(Example("I eat an apple.", "我吃一个苹果。")),
                collocations = listOf(Collocation("apple pie", "苹果派")),
                wordForms = listOf(WordForm("apples", "复数")),
                pronunciationUk = "/ˈæp(ə)l/",
                studyHeadword = true,
            ),
            bundle.words[0],
        )
        assertFalse(bundle.words[1].studyHeadword)
        assertEquals(bundle.words, bundle.words.map { bundle.byId.getValue(it.id) })
        assertEquals(mapOf("abominate" to ("" to "/əˈbɒmɪneɪt/")), bundle.supplementalPronunciations)

        // Explicit inflections override parameter remains supported for callers/tests.
        val overridden = WordJsonCodec.readPreparedVocabulary(ByteArrayInputStream(payload), "source-sha", 2, setOf("apple"))
        assertFalse(overridden[0].studyHeadword)
        assertTrue(overridden[1].studyHeadword)

        try {
            WordJsonCodec.checkedStream(ByteArrayInputStream(payload), "0".repeat(64)).use { it.readBytes() }
            fail("Expected checksum mismatch")
        } catch (_: IOException) {
            // Expected.
        }
    }
}
