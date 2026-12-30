package com.zeno.assistant.core.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Samsung One UI & Android 12–16 hardened SpeechRecognizer provider:
 * - Resolves the most reliable RecognitionService (prefers Google Speech Services over Bixby stubs)
 * - Auto-retries once after ERROR_SERVER_DISCONNECTED (code 11) with a fresh binding
 * - Keeps the latest partial transcript and recovers it if Android falsely fires ERROR_NO_MATCH (code 7)
 * - Extends silence timeouts so natural slower speech isn't cut off prematurely
 * - Automatically pauses background WakeWordForegroundService so microphones never collide
 */
class AndroidSpeechRecognizerProvider(private val context: Context) : SttProvider {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var readyFired = false
    private var lastPartialText = ""
    private var retryCount = 0
    private var activeLocaleTag = "en-IN"
    private var activeCallback: ((SttEvent) -> Unit)? = null
    private var watchdogRunnable: Runnable? = null

    private val _isListening = MutableStateFlow(false)
    override val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    override val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    override fun startListening(localeTag: String, onEvent: (SttEvent) -> Unit) {
        mainHandler.post {
            activeLocaleTag = localeTag.ifBlank { "en-IN" }
            activeCallback = onEvent
            retryCount = 0
            startAttempt(useFallbackDefault = false)
        }
    }

    private fun startAttempt(useFallbackDefault: Boolean) {
        val onEvent = activeCallback ?: return

        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _isListening.value = false
            onEvent(SttEvent.Error("Speech recognition service unavailable on this phone.", -1))
            return
        }

        stopInternal(keepCallback = true)
        readyFired = false
        lastPartialText = ""

        // Pause background wake-word mic so SpeechRecognizer gets exclusive microphone access
        WakeWordForegroundService.setAssistantListening(true)

        val preferredComponent = if (!useFallbackDefault) findPreferredRecognizerService() else null
        val sr = runCatching {
            if (preferredComponent != null) {
                SpeechRecognizer.createSpeechRecognizer(context, preferredComponent)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        }.getOrElse {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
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

                // Recover partial speech if Android falsely emits NO_MATCH (7) or SPEECH_TIMEOUT (6)
                if ((error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                    lastPartialText.isNotBlank()
                ) {
                    val recovered = lastPartialText
                    stopInternal(keepCallback = false)
                    onEvent(SttEvent.Final(recovered))
                    return
                }

                // Auto-retry once on ERROR_SERVER_DISCONNECTED (11) or ERROR_CLIENT (5) with a fresh binding
                val isServerDisconnected = error == 11 || error == SpeechRecognizer.ERROR_CLIENT
                if (isServerDisconnected && retryCount < 2) {
                    retryCount++
                    val tryDefault = retryCount >= 2
                    stopInternal(keepCallback = true)
                    mainHandler.postDelayed({ startAttempt(useFallbackDefault = tryDefault) }, 380L)
                    return
                }

                // Language unavailable fallback: retry once with en-US
                val isLangError = error == 12 || error == 13
                if (isLangError && retryCount < 1 && !activeLocaleTag.equals("en-US", ignoreCase = true)) {
                    retryCount++
                    activeLocaleTag = "en-US"
                    stopInternal(keepCallback = true)
                    mainHandler.postDelayed({ startAttempt(useFallbackDefault = false) }, 250L)
                    return
                }

                stopInternal(keepCallback = false)
                onEvent(SttEvent.Error(mapError(error), error))
            }

            override fun onResults(results: Bundle?) {
                cancelWatchdog()
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val best = matches?.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
                    .ifBlank { lastPartialText }

                stopInternal(keepCallback = false)
                if (best.isNotEmpty()) {
                    onEvent(SttEvent.Final(best))
                } else {
                    onEvent(SttEvent.Error("Didn't catch that. Tap the orb or System Mic.", SpeechRecognizer.ERROR_NO_MATCH))
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = matches?.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    lastPartialText = text
                    onEvent(SttEvent.Partial(text))
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeLocaleTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, activeLocaleTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        }

        runCatching {
            _isListening.value = true
            sr.startListening(intent)
            val r = Runnable {
                if (!readyFired && _isListening.value) {
                    if (retryCount < 1) {
                        retryCount++
                        stopInternal(keepCallback = true)
                        startAttempt(useFallbackDefault = true)
                    } else {
                        stopInternal(keepCallback = false)
                        onEvent(SttEvent.Error("Mic timed out. Tap System Mic below.", -3))
                    }
                }
            }
            watchdogRunnable = r
            mainHandler.postDelayed(r, 4500L)
        }.onFailure {
            stopInternal(keepCallback = false)
            onEvent(SttEvent.Error(it.message ?: "Failed to start microphone.", -2))
        }
    }

    /**
     * Samsung devices often ship multiple RecognitionServices; Google Speech Services
     * (com.google.android.tts / googlequicksearchbox) is markedly more reliable than stubs.
     */
    private fun findPreferredRecognizerService(): ComponentName? {
        return runCatching {
            val pm = context.packageManager
            val intent = Intent(RecognitionService.SERVICE_INTERFACE)
            val services = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentServices(intent, 0)
            }
            // Ignore our own empty stub service!
            val candidates = services
                .map { it.serviceInfo }
                .filter { it.packageName != context.packageName }

            val preferredPackages = listOf(
                "com.google.android.tts",
                "com.google.android.googlequicksearchbox",
                "com.google.android.as"
            )
            val picked = preferredPackages.firstNotNullOfOrNull { pkg ->
                candidates.firstOrNull { it.packageName == pkg }
            } ?: candidates.firstOrNull()

            picked?.let { ComponentName(it.packageName, it.name) }
        }.getOrNull()
    }

    override fun stopListening() {
        mainHandler.post {
            stopInternal(keepCallback = false)
        }
    }

    private fun stopInternal(keepCallback: Boolean) {
        cancelWatchdog()
        _isListening.value = false
        _audioLevel.value = 0f
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        if (!keepCallback) {
            activeCallback = null
            WakeWordForegroundService.setAssistantListening(false)
        }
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
        SpeechRecognizer.ERROR_CLIENT -> "Speech client error — tap System Mic to speak."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during speech recognition."
        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap the orb or System Mic."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer busy. Tap to retry."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Speak closer or tap System Mic."
        10 -> "Too many voice requests. Wait a moment and retry."
        11 -> "Speech service disconnected (11). Update 'Speech Services by Google' or tap System Mic."
        12, 13 -> "Selected speech language isn't installed."
        else -> "Speech error ($code). Tap the orb or System Mic."
    }
}
