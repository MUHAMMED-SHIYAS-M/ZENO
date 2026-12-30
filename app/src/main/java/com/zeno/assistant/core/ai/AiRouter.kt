package com.zeno.assistant.core.ai

import com.zeno.assistant.core.common.AiRoutingMode
import com.zeno.assistant.core.common.AiTier
import com.zeno.assistant.core.common.ChatMessage
import com.zeno.assistant.core.common.LanguageUtils
import com.zeno.assistant.core.common.MemoryItem
import com.zeno.assistant.core.control.DeviceInspector
import com.zeno.assistant.core.datastore.ZenoPreferences

class AiRouter(
    private val tier0: Tier0RuleEngine,
    private val localAi: LocalAiProvider,
    private val geminiClient: GeminiCloudClient,
    private val preferences: ZenoPreferences,
    private val inspector: DeviceInspector
) {
    suspend fun route(
        input: String,
        history: List<ChatMessage>,
        memories: List<MemoryItem>
    ): AiDecision {
        val settings = preferences.getSnapshot()
        val isOnline = inspector.isOnline()
        val apiKey = if (settings.hasGeminiKey) preferences.getGeminiApiKey() else ""

        // 1. In HYBRID or LOCAL_ONLY mode, run ultra-fast deterministic Tier 0 first
        if (settings.aiRoutingMode != AiRoutingMode.CLOUD_ONLY) {
            tier0.match(input)?.let { return it }
        }

        // 2. Try Cloud AI (Gemini) if allowed, online, and configured
        if (settings.aiRoutingMode != AiRoutingMode.LOCAL_ONLY && isOnline && apiKey.isNotBlank()) {
            val snap = inspector.snapshot()
            val summary = "Battery ${snap.batteryPercent}% (${if (snap.isCharging) "charging" else "discharging"}), " +
                "${snap.networkLabel}, vol ${snap.mediaVolumePercent}%, brightness ${snap.brightnessPercent}%, torch ${if (snap.torchOn) "on" else "off"}"
            val langTag = LanguageUtils.detectLanguageTag(input, settings.languageMode)
            val cloudResult = geminiClient.ask(
                apiKey = apiKey,
                model = settings.geminiModel,
                userText = input,
                history = history,
                memories = memories,
                deviceSummary = summary,
                redactSensitive = settings.privacyRedactCloud,
                preferredLanguage = langTag
            )
            if (cloudResult.error == null) return cloudResult

            // Graceful fallback to Tier 0 or Local LLM if Gemini failed
            tier0.match(input)?.let { return it }
            localAi.infer(input, memories)?.let { return it }
            return cloudResult
        }

        // 3. Offline / Local-only fallback: Tier 0 -> Tier 1 local LLM -> helpful hint
        tier0.match(input)?.let { return it }
        localAi.infer(input, memories)?.let { return it }

        val reason = when {
            settings.aiRoutingMode == AiRoutingMode.LOCAL_ONLY ->
                "Local-only mode is active. I can handle fast offline commands right now (apps, torch, volume, alarms, calls, memory). Full on-device LLM arrives in Phase 5."
            !isOnline ->
                "You're offline. I handled what I can locally — try commands like \"torch on\", \"open YouTube\", \"volume 50%\", or \"battery status\"."
            apiKey.isBlank() ->
                "Add your Gemini API key in Settings → Hybrid AI to unlock full conversational reasoning and natural Malayalam/English tool calling. Offline commands still work right now!"
            else ->
                "I couldn't match that offline command. Try rephrasing or check Settings."
        }
        return AiDecision(replyText = reason, tier = AiTier.TIER0_RULES)
    }
}
