package com.zeno.assistant.core.voice

import android.content.Context
import kotlinx.coroutines.flow.StateFlow

/**
 * Live WakeWordProvider backed by WakeWordForegroundService (VAD gate + phrase verification).
 * Supports future drop-in openWakeWord ONNX model files stored via LocalModelManager.
 */
class AndroidWakeWordProvider(private val context: Context) : WakeWordProvider {
    override val isRunning: StateFlow<Boolean> = WakeWordForegroundService.isRunning
    override val engineName: String = "ZENO VAD + Phrase Engine (openWakeWord-ready)"
    override val statusMessage: String
        get() = "Status: ${WakeWordForegroundService.statusText.value} · Trigger phrases: \"Hey ZENO\", \"Hi ZENO\", \"ZENO\""

    override fun start(onDetected: () -> Unit) {
        WakeWordForegroundService.start(context)
    }

    override fun stop() {
        WakeWordForegroundService.stop(context)
    }
}
