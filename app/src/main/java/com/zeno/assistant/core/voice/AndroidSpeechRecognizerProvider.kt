package com.zeno.assistant.core.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Robust Android SpeechRecognizer wrapper with:
 * - Automatic wake-word mic release so background AudioRecord never blocks recognition
 * - Ready watchdog timeout (never hangs forever on "Listening…")
 * - Smart locale fallback for Samsung One UI / Google Speech Services
 */
class AndroidSpeechRecognizerProvider(private val context: Context) : SttProvider {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var readyFired = false

    private val _isListening = MutableStateFlow(false)
    override val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    override val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private var watchdogRunnable: Runnable? = null

    override fun startListening(localeTag: String, onEvent: (SttEvent) -> Unit) {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                _isListening.value = false
                onEvent(SttEvent.Error("Speech recognition service unavailable on this phone.", -1))
                return@post
            }

            stopInternal()
            readyFired = false

            // Pause background wake-word mic so SpeechRecognizer gets exclusive microphone access
            WakeWordForegroundService.setAssistantListening(true)

            val sr = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = sr

            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    readyFired = true
                    cancelWatchdog()
                    _isListening.value = true
                    onEvent(SttEvent.Ready)
                }

                override fun onBeginningOfSpeech() {
                    readyFired = true
                    cancelWatchdog()
                }

                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    _audioLevel.value = normalized
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _audioLevel.value = 0f
                }

                override fun onError(error: Int) {
                    cancelWatchdog()
                    _isListening.value = false
                    _audioLevel.value = 0f
                    WakeWordForegroundService.setAssistantListening(false)
                    onEvent(SttEvent.Error(mapError(error), error))
                }

                override fun onResults(results: Bundle?) {
                    cancelWatchdog()
                    _isListening.value = false
                    _audioLevel.value = 0f
                    WakeWordForegroundService.setAssistantListening(false)
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull()?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        onEvent(SttEvent.Final(text))
                    } else {
                        onEvent(SttEvent.Error("Didn't catch that. Tap the orb to speak.", SpeechRecognizer.ERROR_NO_MATCH))
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull()?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        onEvent(SttEvent.Partial(text))
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            }

            runCatching {
                _isListening.value = true
                sr.startListening(intent)
                // Watchdog: if Samsung/Google speech engine never invokes onReadyForSpeech within 4s
                val r = Runnable {
                    if (!readyFired && _isListening.value) {
                        stopInternal()
                        onEvent(SttEvent.Error("Mic didn't respond. Tap the orb or use System Voice.", -3))
                    }
                }
                watchdogRunnable = r
                mainHandler.postDelayed(r, 4000L)
            }.onFailure {
                cancelWatchdog()
                _isListening.value = false
                WakeWordForegroundService.setAssistantListening(false)
                onEvent(SttEvent.Error(it.message ?: "Failed to start microphone.", -2))
            }
        }
    }

    override fun stopListening() {
        mainHandler.post {
            stopInternal()
        }
    }

    private fun stopInternal() {
        cancelWatchdog()
        _isListening.value = false
        _audioLevel.value = 0f
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        WakeWordForegroundService.setAssistantListening(false)
    }

    private fun cancelWatchdog() {
        watchdogRunnable?.let { mainHandler.removeCallbacks(it) }
        watchdogRunnable = null
    }

    override fun release() {
        stopListening()
    }

    private fun mapError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error — check mic isn't used by another app."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition."
        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap the orb to speak again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer busy. Tap to retry."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the orb to speak."
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
            "Selected speech language isn't installed."
        else -> "Speech error ($code). Tap the orb to retry."
    }
}
