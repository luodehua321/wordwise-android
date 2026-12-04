package com.yuxuan.lingo.ui

/** Show the saved part of speech only when the explanation does not already contain it. */
private val embeddedPartOfSpeech = Regex("(?im)^\\s*(?:n|v|vt|vi|a|adj|adv|pron|prep|conj|interj|int|num|art|aux|det)\\.")

internal fun WordUi.additionalPartOfSpeech(): String {
    if (meaning.isBlank() || partOfSpeech.isBlank()) return ""
    return if (embeddedPartOfSpeech.containsMatchIn(meaning)) "" else partOfSpeech.trim()
}
