package com.zeno.assistant.core.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.zeno.assistant.core.common.LanguageUtils
import com.zeno.assistant.core.common.VoiceOption
import com.zeno.assistant.core.common.VoiceProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

/**
 * Android TTS provider tuned with a JARVIS-inspired British English male voice selector.
 *
 * Automatically ranks installed en-GB voices (preferring male, high-quality, offline voices),
 * applies calm cinematic pitch/rate tuning, and cleanly switches to ml-IN whenever a response
 * contains Malayalam script.
 */
class AndroidTtsProvider(context: Context) : TtsProvider {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var ready = false
    private var tts: TextToSpeech? = null
    private val callbacks = mutableMapOf<String, () -> Unit>()
    private var rawVoices: List<Voice> = emptyList()

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _hasOfflineMalayalamVoice = MutableStateFlow(false)
    override val hasOfflineMalayalamVoice: StateFlow<Boolean> = _hasOfflineMalayalamVoice.asStateFlow()

    private val _hasBritishVoice = MutableStateFlow(false)
    override val hasBritishVoice: StateFlow<Boolean> = _hasBritishVoice.asStateFlow()

    private val _availableBritishVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
    override val availableBritishVoices: StateFlow<List<VoiceOption>> = _availableBritishVoices.asStateFlow()

    private val _activeVoiceLabel = MutableStateFlow("Initialising voice engine…")
    override val activeVoiceLabel: StateFlow<String> = _activeVoiceLabel.asStateFlow()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                refreshVoices()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                        val cb = utteranceId?.let { callbacks.remove(it) }
                        if (cb != null) mainHandler.post(cb)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                        val cb = utteranceId?.let { callbacks.remove(it) }
                        if (cb != null) mainHandler.post(cb)
                    }

                    override fun onStop(utteranceId: String?, interrupted: Boolean) {
                        _isSpeaking.value = false
                        utteranceId?.let { callbacks.remove(it) }
                    }
                })
            } else {
                _activeVoiceLabel.value = "TTS engine unavailable"
            }
        }
    }

    override fun refreshVoices() {
        val voices = runCatching { tts?.voices?.toList().orEmpty() }.getOrDefault(emptyList())
        rawVoices = voices

        _hasOfflineMalayalamVoice.value = voices.any { voice ->
            voice.locale.language.equals("ml", ignoreCase = true) && !voice.isNetworkConnectionRequired
        }

        val britishRanked = voices
            .filter { isBritishLocale(it.locale) }
            .sortedByDescending { scoreBritishMaleVoice(it) }

        _hasBritishVoice.value = britishRanked.isNotEmpty()
        _availableBritishVoices.value = britishRanked.mapIndexed { idx, v ->
            val likelyMale = isLikelyMaleVoice(v)
            val offline = !v.isNetworkConnectionRequired
            val tag = buildString {
                if (likelyMale) append("Male") else append("Voice")
                if (offline) append(" · Offline") else append(" · Online")
                if (v.quality >= Voice.QUALITY_HIGH) append(" · HD")
            }
            VoiceOption(
                name = v.name,
                displayLabel = "${friendlyVoiceName(v.name, idx + 1)} ($tag)",
                localeTag = v.locale.toLanguageTag(),
                isOffline = offline,
                isLikelyMale = likelyMale,
                qualityScore = scoreBritishMaleVoice(v)
            )
        }

        val best = britishRanked.firstOrNull()
        _activeVoiceLabel.value = if (best != null) {
            val idx = britishRanked.indexOf(best) + 1
            val offlineSuffix = if (!best.isNetworkConnectionRequired) "Offline" else "Online"
            val gender = if (isLikelyMaleVoice(best)) "Male" else "Voice"
            "en-GB · ${friendlyVoiceName(best.name, idx)} ($gender, $offlineSuffix)"
        } else {
            "No en-GB voice pack installed — using system default with JARVIS tuning"
        }
    }

    override fun speak(text: String, config: TtsSpeechConfig, onDone: () -> Unit) {
        if (!ready || text.isBlank()) {
            onDone()
            return
        }

        val delivered = formatForDelivery(text, config.profile)
        val speakMalayalam = LanguageUtils.hasMalayalamScript(delivered) ||
            config.localeTag.startsWith("ml", ignoreCase = true)

        mainHandler.post {
            val engine = tts ?: run {
                onDone()
                return@post
            }

            if (speakMalayalam) {
                val mlResult = engine.setLanguage(Locale.forLanguageTag("ml-IN"))
                if (mlResult == TextToSpeech.LANG_MISSING_DATA || mlResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    applyEnglishVoice(engine, config)
                } else {
                    engine.setPitch(config.pitch.coerceIn(0.85f, 1.15f))
                    engine.setSpeechRate(config.rate.coerceIn(0.85f, 1.1f))
                }
            } else {
                applyEnglishVoice(engine, config)
            }

            val id = UUID.randomUUID().toString()
            callbacks[id] = onDone
            engine.speak(delivered, TextToSpeech.QUEUE_FLUSH, null, id)
        }
    }

    private fun applyEnglishVoice(engine: TextToSpeech, config: TtsSpeechConfig) {
        if (rawVoices.isEmpty()) refreshVoices()

        val selected: Voice? = if (config.profile == VoiceProfile.JARVIS || config.profile == VoiceProfile.CUSTOM) {
            val explicit = config.preferredVoiceName
                .takeIf { it.isNotBlank() }
                ?.let { wanted -> rawVoices.firstOrNull { it.name == wanted } }

            explicit ?: rawVoices
                .filter { isBritishLocale(it.locale) }
                .maxByOrNull { scoreBritishMaleVoice(it) }
                ?: rawVoices
                    .filter { it.locale.language.equals("en", ignoreCase = true) && isLikelyMaleVoice(it) }
                    .maxByOrNull { it.quality }
        } else {
            config.preferredVoiceName
                .takeIf { it.isNotBlank() }
                ?.let { wanted -> rawVoices.firstOrNull { it.name == wanted } }
        }

        if (selected != null) {
            engine.voice = selected
            _activeVoiceLabel.value = "${selected.locale.toLanguageTag()} · ${friendlyVoiceName(selected.name, 1)}"
        } else {
            val targetLocale = if (config.profile == VoiceProfile.JARVIS) Locale.UK else Locale.forLanguageTag(config.localeTag)
            val result = engine.setLanguage(targetLocale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.forLanguageTag("en-IN"))
            }
        }

        // Apply calm, deep, natural JARVIS pitch & pacing
        engine.setPitch(config.pitch.coerceIn(0.65f, 1.25f))
        engine.setSpeechRate(config.rate.coerceIn(0.75f, 1.25f))
    }

    /**
     * Shapes text slightly for calm, intelligent, slightly cinematic spoken delivery.
     */
    private fun formatForDelivery(raw: String, profile: VoiceProfile): String {
        var clean = raw
            .replace(Regex("[*#`_]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(550)

        if (profile == VoiceProfile.JARVIS) {
            // Subtle breathing pause after salutations / acknowledgements
            clean = clean
                .replace(Regex("^(Good (?:morning|afternoon|evening))\\.?\\s+"), "$1... ")
                .replace(Regex("^(Done|Understood|Certainly|Confirmed)\\.?\\s+"), "$1. ")
        }
        return clean
    }

    private fun isBritishLocale(locale: Locale): Boolean =
        locale.language.equals("en", ignoreCase = true) &&
            (locale.country.equals("GB", ignoreCase = true) || locale.country.equals("UK", ignoreCase = true))

    /**
     * Heuristic ranking for known Google & Samsung British English male TTS voices.
     */
    private fun scoreBritishMaleVoice(voice: Voice): Int {
        var score = 0
        val name = voice.name.lowercase(Locale.ROOT)
        val features = voice.features?.map { it.lowercase(Locale.ROOT) }.orEmpty()

        if (isBritishLocale(voice.locale)) score += 100
        if (isLikelyMaleVoice(voice)) score += 60
        if (isLikelyFemaleVoice(voice)) score -= 45

        // Well-known natural British male Google TTS voice codes
        when {
            name.contains("en-gb-x-gbd") -> score += 35 // Classic deep UK male
            name.contains("en-gb-x-rjs") -> score += 30 // Crisp UK male
            name.contains("en-gb-x-gbb") -> score += 28 // Calm UK male
            name.contains("en-gb-x-fis") -> score += 20
        }

        if (!voice.isNetworkConnectionRequired) score += 25 // Fast + offline
        if (features.any { it.contains("neural") || it.contains("wavenet") }) score += 20

        score += when {
            voice.quality >= Voice.QUALITY_VERY_HIGH -> 30
            voice.quality >= Voice.QUALITY_HIGH -> 20
            voice.quality >= Voice.QUALITY_NORMAL -> 10
            else -> 0
        }
        return score
    }

    private fun isLikelyMaleVoice(voice: Voice): Boolean {
        val name = voice.name.lowercase(Locale.ROOT)
        val maleHints = listOf(
            "male", "man", "gbd", "rjs", "gbb", "en-gb-x-gbd", "en-gb-x-rjs",
            "daniel", "arthur", "oliver", "george", "harry", "james", "charlie",
            "c03", "c04", "m00", "m01", "b00", "d00"
        )
        return maleHints.any { name.contains(it) } && !name.contains("female")
    }

    private fun isLikelyFemaleVoice(voice: Voice): Boolean {
        val name = voice.name.lowercase(Locale.ROOT)
        val femaleHints = listOf(
            "female", "woman", "gba", "gbc", "gbg", "sfg",
            "serena", "kate", "amy", "emma", "libby", "sonia", "martha", "f00", "f01"
        )
        return femaleHints.any { name.contains(it) }
    }

    private fun friendlyVoiceName(rawName: String, index: Int): String {
        val lower = rawName.lowercase(Locale.ROOT)
        return when {
            lower.contains("gbd") -> "British Male I (Deep)"
            lower.contains("rjs") -> "British Male II (Crisp)"
            lower.contains("gbb") -> "British Male III (Calm)"
            lower.contains("gba") -> "British A"
            lower.contains("gbc") -> "British C"
            lower.contains("gbg") -> "British G"
            lower.contains("fis") -> "British Studio"
            lower.contains("samsung") -> "Samsung UK #$index"
            else -> rawName
                .replace("en-gb-x-", "UK ")
                .replace("-local", "")
                .replace("-network", "")
                .uppercase(Locale.ROOT)
                .take(18)
        }
    }

    override fun stop() {
        mainHandler.post {
            callbacks.clear()
            tts?.stop()
            _isSpeaking.value = false
        }
    }

    override fun release() {
        stop()
        tts?.shutdown()
        tts = null
    }
}
