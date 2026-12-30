package com.zeno.assistant.core.voice

import com.zeno.assistant.core.common.VoiceOption
import com.zeno.assistant.core.common.VoiceProfile
import kotlinx.coroutines.flow.StateFlow

data class TtsSpeechConfig(
    val profile: VoiceProfile = VoiceProfile.JARVIS,
    val pitch: Float = VoiceProfile.JARVIS.defaultPitch,
    val rate: Float = VoiceProfile.JARVIS.defaultRate,
    val preferredVoiceName: String = "",
    val localeTag: String = "en-GB"
)

sealed interface SttEvent {
    data object Ready : SttEvent
    data class Partial(val text: String) : SttEvent
    data class Final(val text: String) : SttEvent
    data class Error(val message: String, val code: Int) : SttEvent
    data object Stopped : SttEvent
}

interface SttProvider {
    val isListening: StateFlow<Boolean>
    val audioLevel: StateFlow<Float>
    fun startListening(localeTag: String, onEvent: (SttEvent) -> Unit)
    fun stopListening()
    fun release()
}

interface TtsProvider {
    val isSpeaking: StateFlow<Boolean>
    val hasOfflineMalayalamVoice: StateFlow<Boolean>
    val hasBritishVoice: StateFlow<Boolean>
    val availableBritishVoices: StateFlow<List<VoiceOption>>
    val activeVoiceLabel: StateFlow<String>
    fun speak(text: String, config: TtsSpeechConfig = TtsSpeechConfig(), onDone: () -> Unit = {})
    fun refreshVoices()
    fun stop()
    fun release()
}

interface WakeWordProvider {
    val isRunning: StateFlow<Boolean>
    val engineName: String
    val statusMessage: String
    fun start(onDetected: () -> Unit)
    fun stop()
}
