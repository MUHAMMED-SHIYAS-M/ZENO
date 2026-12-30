package com.zeno.assistant.core.control

import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import com.zeno.assistant.ZenoAssistantActivity

/**
 * Allows ZENO to be selected as the phone's default Digital Assistant
 * (replacing Bixby on Samsung side button / corner swipe / lock screen).
 */
class ZenoVoiceInteractionService : VoiceInteractionService()

class ZenoVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession =
        ZenoVoiceInteractionSession(this)
}

private class ZenoVoiceInteractionSession(
    private val service: VoiceInteractionSessionService
) : VoiceInteractionSession(service) {

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val launch = Intent(service, ZenoAssistantActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(ZenoAssistantActivity.EXTRA_AUTO_LISTEN, true)
        }
        runCatching { service.startActivity(launch) }
        hide()
    }
}
