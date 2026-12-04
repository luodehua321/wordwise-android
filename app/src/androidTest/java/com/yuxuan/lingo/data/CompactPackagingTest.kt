package com.yuxuan.lingo.data

import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CompactPackagingTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun compactPackageKeepsRuntimeAndAttributionAssetsWithoutSourceJson() {
        val assets = instrumentation.targetContext.assets
        if (InstrumentationRegistry.getArguments().getString("compactAssets") == "true") {
            assertFalse(assets.list("").orEmpty().contains("vocabulary.json"))
        }
        for (name in listOf("prepared_vocabulary.db", "prepared_vocabulary.bin", "prepared_vocabulary.json",
            "vocabulary_credits.dat", "dictionary_sources.json", "dictionary_licenses.txt", "tatoeba_attribution.tsv",
            "english_examples_attribution.tsv", "related_pronunciations.json")) {
            assets.open(name).use { assertTrue("Missing $name", it.read() >= 0) }
        }
    }

    @Test fun damagedBinaryIsRejectedBeforeItCanSupplyAWord() {
        val assets = instrumentation.targetContext.assets
        val source = assets.open("dictionary_sources.json").bufferedReader().use { JSONObject(it.readText()) }
        val hash = source.getString("vocabularySha256")
        val count = source.getInt("wordCount")
        val bytes = assets.open("prepared_vocabulary.bin").use { it.readBytes() }
        fun rejected(value: ByteArray) {
            assertTrue(runCatching {
                WordJsonCodec.readPreparedVocabulary(value.inputStream(), hash, count)
            }.isFailure)
        }
        rejected(bytes.copyOf(40)) // Truncated header.
        val badFormat = bytes.copyOf().also { it[7] = '4'.code.toByte() }
        rejected(badFormat)
        val invalidReference = bytes.copyOf()
        val cursor = java.nio.ByteBuffer.wrap(invalidReference)
        cursor.position(8)
        cursor.position(cursor.position() + 4 + cursor.getInt(cursor.position()))
        cursor.int // Word count.
        val strings = cursor.int
        repeat(strings) {
            val length = cursor.int
            cursor.position(cursor.position() + length)
        }
        cursor.putInt(Int.MAX_VALUE)
        rejected(invalidReference)
        rejected(bytes + byteArrayOf(1)) // Trailing bytes are not silently ignored.
    }

    @Test fun binaryRecoveryRoundTripPreservesEveryWordAndDetail() {
        val assets = instrumentation.targetContext.assets
        val source = assets.open("dictionary_sources.json").bufferedReader().use { JSONObject(it.readText()) }
        val prepared = assets.open("prepared_vocabulary.json").bufferedReader().use { JSONObject(it.readText()) }
        val words = assets.open("prepared_vocabulary.bin").use { input ->
            WordJsonCodec.checkedStream(input, prepared.getString("binarySha256")).buffered(65_536).use {
                WordJsonCodec.readPreparedVocabulary(it, source.getString("vocabularySha256"), source.getInt("wordCount"))
            }
        }
        assertEquals(source.getInt("wordCount"), words.size)
        assertTrue(words.size >= 28_000)
        for (word in words) {
            assertEquals("Recovery lost details for ${word.id}", word, WordJsonCodec.decode(WordJsonCodec.encode(word)))
        }
    }
}
