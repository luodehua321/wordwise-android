package com.yuxuan.lingo.speech

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.widget.Toast
import com.yuxuan.lingo.ui.PronunciationAccent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.Closeable
import java.util.Locale

enum class SpeechStatus {
    UNKNOWN,
    READY_BOTH,
    READY_US_ONLY,
    READY_UK_ONLY,
    READY_GENERIC,
    MISSING_VOICE,
    ENGINE_UNAVAILABLE,
}

/** Lazily creates the system engine; playback never needs a network voice. */
class WordSpeech(private val context: Context) : Closeable {
    private val handler = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var ready = false
    private var closed = false
    private var pending: Pair<String, PronunciationAccent>? = null
    private var generation = 0
    private var initGeneration = 0
    private var pendingSettingsRefresh = false
    private var retriedAfterError = false
    private val voiceNotices = VoiceNoticeTracker()
    private val mutableStatus = MutableStateFlow(SpeechStatus.UNKNOWN)
    val status: StateFlow<SpeechStatus> = mutableStatus.asStateFlow()

    fun speak(word: String, accent: PronunciationAccent) {
        if (closed || word.isBlank()) return
        retriedAfterError = false
        pending = word.trim() to accent
        if (ready) {
            playPending()
        } else {
            ensureInitialized()
        }
    }

    /** Probe availability without speaking so Settings can display current voice status. */
    fun probe() {
        if (closed) return
        if (ready) {
            engine?.let { updateStatus(it) }
        } else {
            ensureInitialized()
        }
    }

    /** Mark that the user opened system TTS settings so returning can re-probe voices. */
    fun markSettingsOpened() {
        pendingSettingsRefresh = true
    }

    /** Rebuilds the engine on resume when unavailable, or after returning from system TTS settings. */
    fun refreshIfUnavailable() {
        if (closed) return
        val returnedFromSettings = pendingSettingsRefresh
        pendingSettingsRefresh = false
        if (shouldRefreshSpeechOnResume(mutableStatus.value, returnedFromSettings)) {
            resetEngine()
            voiceNotices.clear()
            ensureInitialized()
        }
    }

    private fun ensureInitialized() {
        if (closed || engine != null) return
        val token = ++initGeneration
        try {
            var created: TextToSpeech? = null
            created = TextToSpeech(context.applicationContext) { status ->
                handler.post {
                    if (closed || token != initGeneration || engine !== created) return@post
                    val tts = created ?: return@post
                    if (status == TextToSpeech.SUCCESS) {
                        ready = true
                        tts.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build(),
                        )
                        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) = Unit
                            override fun onDone(utteranceId: String?) = Unit
                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                handleUtteranceError(utteranceId)
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                handleUtteranceError(utteranceId)
                            }
                        })
                        updateStatus(tts)
                        playPending()
                    } else {
                        val hadPending = pending != null
                        pending = null
                        resetEngine()
                        mutableStatus.value = SpeechStatus.ENGINE_UNAVAILABLE
                        if (hadPending) {
                            message("语音引擎不可用，请在系统文字转语音设置中启用语音引擎")
                        }
                    }
                }
            }
            engine = created
        } catch (_: Exception) {
            pending = null
            resetEngine()
            mutableStatus.value = SpeechStatus.ENGINE_UNAVAILABLE
            message("语音引擎不可用，请在系统文字转语音设置中启用语音引擎")
        }
    }

    private fun handleUtteranceError(utteranceId: String?) {
        handler.post {
            if (!closed && utteranceId == generation.toString()) {
                message("发音播放失败，请检查系统语音设置")
            }
        }
    }

    private fun playPending() {
        val (word, accent) = pending ?: return
        pending = null
        val tts = engine ?: return
        val preferred = if (accent == PronunciationAccent.US) "US" else "GB"
        val voices = runCatching { tts.voices.orEmpty() }.getOrDefault(emptySet())
        val voice = selectOfflineVoice(voices, preferred)
        var selectedLocale: Locale? = null
        if (voice != null) {
            if (tts.setVoice(voice) == TextToSpeech.SUCCESS) {
                selectedLocale = voice.locale
            } else {
                selectedLocale = selectOfflineLocale(tts, voices, preferred)
                if (selectedLocale == null || tts.setLanguage(selectedLocale) < TextToSpeech.LANG_AVAILABLE) {
                    if (retryFreshEngine(word, accent)) return
                    message("无法使用所选语音，请检查系统语音设置")
                    return
                }
            }
        } else {
            selectedLocale = selectOfflineLocale(tts, voices, preferred)
            if (selectedLocale == null || tts.setLanguage(selectedLocale) < TextToSpeech.LANG_AVAILABLE) {
                mutableStatus.value = SpeechStatus.MISSING_VOICE
                if (voiceNotices.shouldNotify("$preferred:missing")) {
                    message("未检测到离线英语语音，可在「我的 → 设置 → 系统语音设置」中下载或启用")
                }
                return
            }
        }

        updateStatus(tts)
        if (!selectedLocale.country.equals(preferred, true)) {
            val actual = selectedLocale.getDisplayName(Locale.SIMPLIFIED_CHINESE)
                .ifBlank { selectedLocale.displayName }
            if (voiceNotices.shouldNotify("$preferred:${selectedLocale.toLanguageTag()}")) {
                message("所选口音的离线语音不可用，暂使用${actual}语音")
            }
        } else {
            voiceNotices.clear()
        }

        generation++
        if (tts.speak(word, TextToSpeech.QUEUE_FLUSH, null, generation.toString()) == TextToSpeech.ERROR) {
            if (retryFreshEngine(word, accent)) return
            message("发音播放失败，请检查系统语音设置")
        }
    }

    private fun retryFreshEngine(word: String, accent: PronunciationAccent): Boolean {
        if (retriedAfterError || closed) return false
        retriedAfterError = true
        resetEngine()
        pending = word to accent
        ensureInitialized()
        return true
    }

    private fun updateStatus(tts: TextToSpeech) {
        val voices = runCatching { tts.voices.orEmpty() }.getOrDefault(emptySet())
        val usVoice = selectOfflineVoice(voices, "US")?.locale?.country.equals("US", true) ||
            (voices.none { it.locale.language.equals("en", true) } &&
                runCatching { tts.isLanguageAvailable(Locale.US) >= TextToSpeech.LANG_COUNTRY_AVAILABLE }.getOrDefault(false))
        val ukVoice = selectOfflineVoice(voices, "GB")?.locale?.country.equals("GB", true) ||
            (voices.none { it.locale.language.equals("en", true) } &&
                runCatching { tts.isLanguageAvailable(Locale.UK) >= TextToSpeech.LANG_COUNTRY_AVAILABLE }.getOrDefault(false))
        val anyEnglish = usVoice || ukVoice ||
            selectOfflineVoice(voices, "US") != null ||
            selectOfflineLocale(tts, voices, "US") != null
        mutableStatus.value = when {
            usVoice && ukVoice -> SpeechStatus.READY_BOTH
            usVoice -> SpeechStatus.READY_US_ONLY
            ukVoice -> SpeechStatus.READY_UK_ONLY
            anyEnglish -> SpeechStatus.READY_GENERIC
            else -> SpeechStatus.MISSING_VOICE
        }
    }

    fun stop() {
        pending = null
        generation++
        runCatching { engine?.stop() }
    }

    private fun resetEngine() {
        initGeneration++
        ready = false
        val old = engine
        engine = null
        if (old != null) {
            runCatching { old.stop() }
            runCatching { old.shutdown() }
        }
    }

    private fun message(text: String) = Toast.makeText(context.applicationContext, text, Toast.LENGTH_LONG).show()

    override fun close() {
        closed = true
        pending = null
        resetEngine()
    }

    companion object {
        fun openSystemTtsSettings(context: Context) {
            val candidates = listOf(
                Intent("com.android.settings.TTS_SETTINGS"),
                Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA),
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
            )
            for (intent in candidates) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(intent)
                    return
                } catch (_: ActivityNotFoundException) {
                    // Try the next settings screen.
                } catch (_: SecurityException) {
                    // Try the next settings screen.
                }
            }
            Toast.makeText(context.applicationContext, "请手动前往手机「设置 → 系统/辅助功能 → 文字转语音」", Toast.LENGTH_LONG).show()
        }
    }
}

internal fun selectOfflineVoice(voices: Collection<Voice>, preferred: String): Voice? =
    voices.filter {
        it.locale.language.equals("en", ignoreCase = true) && !it.isNetworkConnectionRequired &&
            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
    }.sortedWith(compareBy<Voice>(
        { if (it.locale.country.equals(preferred, true)) 0 else 1 },
        { -it.quality }, { it.latency }, { it.name },
    )).firstOrNull()

/**
 * Fallback for OEM TTS engines (e.g. Xiaomi/Huawei/OPPO) that return an empty or
 * zh-only voices list while still supporting offline English via setLanguage/isLanguageAvailable.
 */
internal fun selectOfflineLocale(tts: TextToSpeech, voices: Collection<Voice>, preferred: String): Locale? {
    // If the engine explicitly lists English voices and all of them are network-only or uninstalled,
    // respect that offline voice absence instead of forcing a potentially missing/network locale.
    val listedEnglish = voices.filter { it.locale.language.equals("en", ignoreCase = true) }
    if (listedEnglish.isNotEmpty() && listedEnglish.all {
            it.isNetworkConnectionRequired || TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in it.features.orEmpty()
        }) {
        return null
    }
    val orderedLocales = if (preferred.equals("US", true)) {
        listOf(Locale.US, Locale.UK, Locale.ENGLISH)
    } else {
        listOf(Locale.UK, Locale.US, Locale.ENGLISH)
    }
    return orderedLocales.firstOrNull { locale ->
        runCatching { tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false)
    }
}

/** Decide whether returning to foreground should tear down and rebuild the TTS engine. */
internal fun shouldRefreshSpeechOnResume(status: SpeechStatus, returnedFromSettings: Boolean): Boolean =
    when {
        returnedFromSettings -> status != SpeechStatus.UNKNOWN
        status == SpeechStatus.MISSING_VOICE || status == SpeechStatus.ENGINE_UNAVAILABLE -> true
        else -> false
    }

/** Show one notice for a continuous fallback or missing-voice condition. */
internal class VoiceNoticeTracker {
    private var last: String? = null
    fun shouldNotify(condition: String): Boolean {
        if (last == condition) return false
        last = condition
        return true
    }
    fun clear() { last = null }
}
