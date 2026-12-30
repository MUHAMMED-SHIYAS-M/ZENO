package com.zeno.assistant.core.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Clean Phase 4 slot for openWakeWord (ONNX/TFLite) or Porcupine foreground service.
 */
class WakeWordStub : WakeWordProvider {
    private val _isRunning = MutableStateFlow(false)
    override val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    override val engineName: String = "openWakeWord (Phase 4)"
    override val statusMessage: String =
        "Manual triggers active (Orb, Quick Settings Tile, Assist Intent). Always-on \"Hey ZENO\" FGS ships in Phase 4."

    override fun start(onDetected: () -> Unit) {
        // Phase 4 attaches AudioRecord + ONNX wake-word model in a microphone ForegroundService.
        _isRunning.value = false
    }

    override fun stop() {
        _isRunning.value = false
    }
}
