package com.zeno.assistant.core.control

import android.content.Intent
import android.speech.RecognitionService

/**
 * Minimal RecognitionService declaration required by Android's voice-interaction-service metadata.
 */
class ZenoRecognitionServiceStub : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) = Unit
    override fun onCancel(listener: Callback?) = Unit
    override fun onStopListening(listener: Callback?) = Unit
}
