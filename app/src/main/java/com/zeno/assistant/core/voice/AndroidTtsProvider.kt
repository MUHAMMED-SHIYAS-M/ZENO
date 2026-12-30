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
 * Android TTS provider tuned for a deep, mature, mysterious, close-mic cinematic male voice.
 *
 * - Locks a single consistent deep male voice across every utterance (prefers British/deep US male).
 * - Applies low resonant pitch (0.72f default) and measured slightly slow pacing (0.84f default).
 * - Shapes punctuation for subtle dramatic pauses without theatrical exaggeration.
 * - Automatically switches to ml-IN whenever a response contains Malayalam script.
 */
class AndroidTtsProvider(context: Context) : TtsProvider {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var ready = false
    private var tts: TextToSpeech? = null
    private val callbacks = mutableMapOf<String, () -> Unit>()
    private var rawVoices: List<Voice> = emptyList()
    private var lockedEnglishVoiceName: String? = null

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

        val englishRanked = voices
            .filter { it.locale.language.equals("en", ignoreCase = true) }
            .sortedByDescending { scoreDeepMaleVoice(it) }

        val britishExists = englishRanked.any { isBritishLocale(it.locale) }
        _hasBritishVoice.value = britishExists

        _availableBritishVoices.value = englishRanked.take(12).mapIndexed { idx, v ->
            val likelyMale = isLikelyMaleVoice(v)
            val offline = !v.isNetworkConnectionRequired
            val region = v.locale.country.uppercase(Locale.ROOT).ifBlank { "EN" }
            val tag = buildString {
                append(region)
                if (likelyMale) append(" · Male") else append(" · Voice")
                if (offline) append(" · Offline") else append(" · Online")
                if (v.quality >= Voice.QUALITY_HIGH) append(" · HD")
            }
            VoiceOption(
                name = v.name,
                displayLabel = "${friendlyVoiceName(v.name, idx + 1)} ($tag)",
                localeTag = v.locale.toLanguageTag(),
                isOffline = offline,
                isLikelyMale = likelyMale,
                qualityScore = scoreDeepMaleVoice(v)
            )
        }

        // Lock the single highest-ranked deep male voice for consistency across every response
        val best = englishRanked.firstOrNull()
        lockedEnglishVoiceName = best?.name
        _activeVoiceLabel.value = if (best != null) {
            val offlineSuffix = if (!best.isNetworkConnectionRequired) "Offline" else "Online"
            val gender = if (isLikelyMaleVoice(best)) "Deep Male" else "Voice"
            "${best.locale.toLanguageTag()} · ${friendlyVoiceName(best.name, 1)} ($gender, $offlineSuffix)"
        } else {
            "System default voice with deep cinematic tuning"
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
                    applyLockedMaleVoice(engine, config)
                } else {
                    engine.setPitch(config.pitch.coerceIn(0.80f, 1.15f))
                    engine.setSpeechRate(config.rate.coerceIn(0.80f, 1.1f))
                }
            } else {
                applyLockedMaleVoice(engine, config)
            }

            val id = UUID.randomUUID().toString()
            callbacks[id] = onDone
            engine.speak(delivered, TextToSpeech.QUEUE_FLUSH, null, id)
        }
    }

    private fun applyLockedMaleVoice(engine: TextToSpeech, config: TtsSpeechConfig) {
        if (rawVoices.isEmpty()) refreshVoices()

        // Always keep one consistent voice across all utterances
        val chosenName = config.preferredVoiceName.takeIf { it.isNotBlank() } ?: lockedEnglishVoiceName
        val selected: Voice? = chosenName?.let { wanted ->
            rawVoices.firstOrNull { it.name == wanted }
        } ?: rawVoices
            .filter { it.locale.language.equals("en", ignoreCase = true) }
            .maxByOrNull { scoreDeepMaleVoice(it) }

        if (selected != null) {
            lockedEnglishVoiceName = selected.name
            engine.voice = selected
            _activeVoiceLabel.value = "${selected.locale.toLanguageTag()} · ${friendlyVoiceName(selected.name, 1)} (Locked)"
        } else {
            val result = engine.setLanguage(Locale.UK)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.setLanguage(Locale.US)
            }
        }

        // Deep, mature, calm, slightly slow cinematic delivery
        engine.setPitch(config.pitch.coerceIn(0.60f, 1.25f))
        engine.setSpeechRate(config.rate.coerceIn(0.70f, 1.25f))
    }

    /**
     * Shapes text for calm, mysterious, close-mic delivery with deliberate dramatic pauses.
     */
    private fun formatForDelivery(raw: String, profile: VoiceProfile): String {
        var clean = raw
            .replace(Regex("[*#`_]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(550)

        if (profile == VoiceProfile.JARVIS) {
            clean = clean
                .replace(Regex("—"), "... ")
                .replace(Regex(";\\s*"), "... ")
                .replace(Regex("^(Good (?:morning|afternoon|evening))\\.?\\s+"), "$1... ")
                .replace(Regex("^(Understood|Done|Certainly|Confirmed|At your service)\\.?\\s+"), "$1... ")
                .replace(Regex("\\.\\s+"), "... ")
        }
        return clean
    }

    private fun isBritishLocale(locale: Locale): Boolean =
        locale.language.equals("en", ignoreCase = true) &&
            (locale.country.equals("GB", ignoreCase = true) || locale.country.equals("UK", ignoreCase = true))

    /**
     * Prioritizes deep, mature, resonant male English voices (UK first, then deep US/AU male).
     */
    private fun scoreDeepMaleVoice(voice: Voice): Int {
        var score = 0
        val name = voice.name.lowercase(Locale.ROOT)
        val features = voice.features?.map { it.lowercase(Locale.ROOT) }.orEmpty()

        if (isLikelyMaleVoice(voice)) score += 90
        if (isLikelyFemaleVoice(voice)) score -= 80

        if (isBritishLocale(voice.locale)) score += 55
        else if (voice.locale.country.equals("US", ignoreCase = true)) score += 45
        else if (voice.locale.country.equals("AU", ignoreCase = true)) score += 35

        // Known deepest mature Google TTS male voices
        when {
            name.contains("en-gb-x-gbd") -> score += 45 // Deepest British male
            name.contains("en-us-x-tpd") -> score += 42 // Deep calm US male
            name.contains("en-us-x-iol") -> score += 40 // Mature resonant male
            name.contains("en-gb-x-rjs") -> score += 36 // Crisp confident UK male
            name.contains("en-gb-x-gbb") -> score += 34 // Calm UK male
            name.contains("en-us-x-iom") -> score += 32 // Warm deep male
            name.contains("en-us-x-iob") -> score += 28
            name.contains("en-gb-x-fis") -> score += 22
        }

        if (!voice.isNetworkConnectionRequired) score += 25
        if (features.any { it.contains("neural") || it.contains("wavenet") }) score += 22

        score += when {
            voice.quality >= Voice.QUALITY_VERY_HIGH -> 30
            voice.quality >= Voice.QUALITY_HIGH -> 22
            voice.quality >= Voice.QUALITY_NORMAL -> 10
            else -> 0
        }
        return score
    }

    private fun isLikelyMaleVoice(voice: Voice): Boolean {
        val name = voice.name.lowercase(Locale.ROOT)
        val maleHints = listOf(
            "male", "man", "gbd", "rjs", "gbb", "tpd", "iol", "iom", "iob", "sfg-m",
            "daniel", "arthur", "oliver", "george", "harry", "james", "charlie", "marcus",
            "c03", "c04", "m00", "m01", "b00", "d00"
        )
        return maleHints.any { name.contains(it) } && !name.contains("female")
    }

    private fun isLikelyFemaleVoice(voice: Voice): Boolean {
        val name = voice.name.lowercase(Locale.ROOT)
        val femaleHints = listOf(
            "female", "woman", "gba", "gbc", "gbg", "tpc", "tpf", "iog", "sfg",
            "serena", "kate", "amy", "emma", "libby", "sonia", "martha", "f00", "f01"
        )
        return femaleHints.any { name.contains(it) }
    }

    private fun friendlyVoiceName(rawName: String, index: Int): String {
        val lower = rawName.lowercase(Locale.ROOT)
        return when {
            lower.contains("gbd") -> "Shadow UK Male I"
            lower.contains("tpd") -> "Deep Baritone US"
            lower.contains("iol") -> "Mature Male US"
            lower.contains("rjs") -> "Crisp UK Male II"
            lower.contains("gbb") -> "Calm UK Male III"
            lower.contains("iom") -> "Warm Male US"
            lower.contains("gba") -> "British A"
            lower.contains("gbc") -> "British C"
            lower.contains("gbg") -> "British G"
            else -> rawName
                .replace(Regex("en-[a-z]{2}-x-"), "")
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
