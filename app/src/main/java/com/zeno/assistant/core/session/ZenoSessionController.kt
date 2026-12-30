package com.zeno.assistant.core.session

import com.zeno.assistant.core.ai.AiRouter
import com.zeno.assistant.core.common.ActionStatus
import com.zeno.assistant.core.common.AiTier
import com.zeno.assistant.core.common.AutomationItem
import com.zeno.assistant.core.common.ChatMessage
import com.zeno.assistant.core.common.DeviceSnapshot
import com.zeno.assistant.core.common.LanguageUtils
import com.zeno.assistant.core.common.MessageRole
import com.zeno.assistant.core.common.PendingConfirmation
import com.zeno.assistant.core.common.ToolCallRequest
import com.zeno.assistant.core.common.ZenoOrbState
import com.zeno.assistant.core.control.ActionOrchestrator
import com.zeno.assistant.core.control.DeviceInspector
import com.zeno.assistant.core.control.OrchestratorOutcome
import com.zeno.assistant.core.database.ZenoDatabase
import com.zeno.assistant.core.datastore.ZenoPreferences
import com.zeno.assistant.core.voice.SttEvent
import com.zeno.assistant.core.voice.SttProvider
import com.zeno.assistant.core.voice.TtsProvider
import com.zeno.assistant.core.voice.TtsSpeechConfig
import com.zeno.assistant.core.voice.WakeWordForegroundService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ZenoSessionController(
    private val preferences: ZenoPreferences,
    private val database: ZenoDatabase,
    private val stt: SttProvider,
    private val tts: TtsProvider,
    private val aiRouter: AiRouter,
    private val orchestrator: ActionOrchestrator,
    private val inspector: DeviceInspector
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _orbState = MutableStateFlow(ZenoOrbState.IDLE)
    val orbState: StateFlow<ZenoOrbState> = _orbState.asStateFlow()

    private val _liveTranscript = MutableStateFlow("")
    val liveTranscript: StateFlow<String> = _liveTranscript.asStateFlow()

    private val _lastResponse = MutableStateFlow("Ready. Tap the orb or type a command.")
    val lastResponse: StateFlow<String> = _lastResponse.asStateFlow()

    private val _lastTier = MutableStateFlow(AiTier.TIER0_RULES)
    val lastTier: StateFlow<AiTier> = _lastTier.asStateFlow()

    private val _deviceSnapshot = MutableStateFlow(inspector.snapshot())
    val deviceSnapshot: StateFlow<DeviceSnapshot> = _deviceSnapshot.asStateFlow()

    val audioLevel: StateFlow<Float> = stt.audioLevel
    val pendingConfirmation: StateFlow<PendingConfirmation?> = orchestrator.pendingConfirmation
    val hasOfflineMalayalamVoice: StateFlow<Boolean> = tts.hasOfflineMalayalamVoice
    val hasBritishVoice: StateFlow<Boolean> = tts.hasBritishVoice
    val availableBritishVoices = tts.availableBritishVoices
    val activeVoiceLabel: StateFlow<String> = tts.activeVoiceLabel

    init {
        scope.launch {
            database.refreshAll()
            refreshDeviceStatus()
        }
    }

    fun refreshDeviceStatus() {
        _deviceSnapshot.value = inspector.snapshot()
        if (_orbState.value == ZenoOrbState.IDLE && !_deviceSnapshot.value.isOnline) {
            _orbState.value = ZenoOrbState.OFFLINE
        } else if (_orbState.value == ZenoOrbState.OFFLINE && _deviceSnapshot.value.isOnline) {
            _orbState.value = ZenoOrbState.IDLE
        }
    }

    fun toggleListening() {
        if (stt.isListening.value || _orbState.value == ZenoOrbState.LISTENING) {
            stt.stopListening()
            setIdleOrOffline()
            return
        }
        startListening()
    }

    fun startListening() {
        tts.stop()
        _liveTranscript.value = ""
        _orbState.value = ZenoOrbState.LISTENING
        scope.launch {
            val settings = preferences.getSnapshot()
            stt.startListening(settings.languageMode.localeTag) { event ->
                when (event) {
                    SttEvent.Ready -> _orbState.value = ZenoOrbState.LISTENING
                    is SttEvent.Partial -> _liveTranscript.value = event.text
                    is SttEvent.Final -> {
                        _liveTranscript.value = event.text
                        submitCommand(event.text, fromVoice = true)
                    }
                    is SttEvent.Error -> {
                        _lastResponse.value = event.message
                        _orbState.value = ZenoOrbState.ERROR
                        scope.launch {
                            delay(1800)
                            if (_orbState.value == ZenoOrbState.ERROR) setIdleOrOffline()
                        }
                    }
                    SttEvent.Stopped -> setIdleOrOffline()
                }
            }
        }
    }

    fun submitCommand(text: String, fromVoice: Boolean = false) {
        val raw = text.trim()
        if (raw.isEmpty()) return

        // Handle "Hey ZENO" alone or as a command prefix (e.g. "Hey ZENO open YouTube")
        if (WakeWordForegroundService.isWakeOnly(raw)) {
            _lastResponse.value = "I'm listening."
            speakIfEnabled("I'm listening.", "en-GB", shouldSpeak = fromVoice, allowFollowUp = true)
            return
        }
        val cleaned = WakeWordForegroundService.stripWakePrefix(raw).ifBlank { raw }

        scope.launch {
            val settings = preferences.getSnapshot()
            val langTag = LanguageUtils.detectLanguageTag(cleaned, settings.languageMode)
            _orbState.value = ZenoOrbState.THINKING

            database.addMessage(
                ChatMessage(
                    role = MessageRole.USER,
                    text = cleaned,
                    aiTier = AiTier.SYSTEM,
                    language = langTag
                )
            )

            // Check if a voice phrase matches an enabled automation first
            val matchedAutomation = database.automations.value.firstOrNull {
                it.enabled && it.triggerType == "VOICE_PHRASE" &&
                    cleaned.equals(it.triggerValue, ignoreCase = true)
            }
            if (matchedAutomation != null) {
                runAutomation(matchedAutomation)
                return@launch
            }

            val relevantMemories = database.searchMemories(cleaned, limit = 6)
            val decision = aiRouter.route(
                input = cleaned,
                history = database.messages.value.takeLast(10),
                memories = relevantMemories
            )
            _lastTier.value = decision.tier
            preferences.incrementTierUsage(decision.tier)

            var replyText = decision.replyText
            var spokenText = decision.replyText
            var toolSummary: String? = null

            if (decision.toolCalls.isNotEmpty()) {
                _orbState.value = ZenoOrbState.EXECUTING
                val outputs = mutableListOf<String>()
                val toolNames = mutableListOf<String>()

                for (call in decision.toolCalls) {
                    toolNames.add(call.toolName)
                    when (val outcome = orchestrator.handleToolRequest(call)) {
                        is OrchestratorOutcome.Completed -> {
                            outputs.add(outcome.message)
                            spokenText = outcome.spokenMessage
                        }
                        is OrchestratorOutcome.AwaitingConfirmation -> {
                            val prompt = outcome.confirmation.spokenPrompt
                            _lastResponse.value = outcome.confirmation.title
                            database.addMessage(
                                ChatMessage(
                                    role = MessageRole.ASSISTANT,
                                    text = "${outcome.confirmation.title}\n${outcome.confirmation.description}",
                                    aiTier = decision.tier,
                                    toolSummary = "Awaiting confirmation · ${call.toolName}",
                                    language = langTag
                                )
                            )
                            speakIfEnabled(prompt, langTag, fromVoice && settings.speakReplies, allowFollowUp = false)
                            return@launch
                        }
                    }
                }
                toolSummary = toolNames.joinToString(", ")
                replyText = listOfNotNull(
                    decision.replyText.takeIf { it.isNotBlank() },
                    outputs.joinToString("\n").takeIf { it.isNotBlank() }
                ).joinToString("\n")
                if (spokenText.isBlank()) spokenText = outputs.firstOrNull().orEmpty()
            }

            if (replyText.isBlank()) replyText = "Done."
            _lastResponse.value = replyText
            refreshDeviceStatus()

            database.addMessage(
                ChatMessage(
                    role = MessageRole.ASSISTANT,
                    text = replyText,
                    aiTier = decision.tier,
                    toolSummary = toolSummary,
                    language = langTag
                )
            )

            speakIfEnabled(
                text = spokenText.ifBlank { replyText },
                localeTag = langTag,
                shouldSpeak = settings.speakReplies && fromVoice,
                allowFollowUp = settings.followUpListening && fromVoice &&
                    (replyText.trimEnd().endsWith("?") || decision.toolCalls.isEmpty())
            )
        }
    }

    fun confirmPendingAction() {
        scope.launch {
            _orbState.value = ZenoOrbState.EXECUTING
            val outcome = orchestrator.confirmPending() ?: return@launch
            if (outcome is OrchestratorOutcome.Completed) {
                _lastResponse.value = outcome.message
                database.addMessage(
                    ChatMessage(
                        role = MessageRole.ASSISTANT,
                        text = outcome.message,
                        aiTier = AiTier.SYSTEM,
                        toolSummary = "Confirmed · ${outcome.status.name}"
                    )
                )
                val settings = preferences.getSnapshot()
                speakIfEnabled(outcome.spokenMessage, settings.languageMode.localeTag, settings.speakReplies, false)
            }
            refreshDeviceStatus()
        }
    }

    fun cancelPendingAction() {
        scope.launch {
            val msg = orchestrator.cancelPending() ?: return@launch
            _lastResponse.value = msg
            database.addMessage(
                ChatMessage(
                    role = MessageRole.ASSISTANT,
                    text = msg,
                    aiTier = AiTier.SYSTEM,
                    toolSummary = "Cancelled by user"
                )
            )
            setIdleOrOffline()
        }
    }

    fun runAutomation(item: AutomationItem) {
        scope.launch {
            _orbState.value = ZenoOrbState.EXECUTING
            val results = mutableListOf<String>()
            var anyFailed = false
            for (step in item.steps) {
                val outcome = orchestrator.handleToolRequest(
                    ToolCallRequest(
                        toolName = step.toolName,
                        args = step.args,
                        originTier = AiTier.TIER0_RULES
                    )
                )
                when (outcome) {
                    is OrchestratorOutcome.Completed -> {
                        results.add("${step.label}: ${outcome.message}")
                        if (outcome.status == ActionStatus.FAILED) anyFailed = true
                    }
                    is OrchestratorOutcome.AwaitingConfirmation -> {
                        results.add("${step.label}: awaiting confirmation")
                    }
                }
            }
            val summary = "Ran ${item.name}:\n${results.joinToString("\n")}"
            _lastResponse.value = summary
            database.updateAutomationRun(item.id, if (anyFailed) "Completed with issues" else "Success")
            database.addMessage(
                ChatMessage(
                    role = MessageRole.ASSISTANT,
                    text = summary,
                    aiTier = AiTier.TIER0_RULES,
                    toolSummary = "Automation · ${item.steps.size} steps"
                )
            )
            refreshDeviceStatus()
            val settings = preferences.getSnapshot()
            speakIfEnabled("Finished ${item.name}.", settings.languageMode.localeTag, settings.speakReplies, false)
        }
    }

    fun previewVoice() {
        scope.launch {
            val settings = preferences.getSnapshot()
            tts.refreshVoices()
            _orbState.value = ZenoOrbState.SPEAKING
            val line = "Good evening. All ZENO systems are online and standing by."
            _lastResponse.value = line
            tts.speak(
                text = line,
                config = TtsSpeechConfig(
                    profile = settings.voiceProfile,
                    pitch = settings.voicePitch,
                    rate = settings.voiceRate,
                    preferredVoiceName = settings.preferredTtsVoiceName,
                    localeTag = "en-GB"
                )
            ) {
                setIdleOrOffline()
            }
        }
    }

    private fun speakIfEnabled(
        text: String,
        localeTag: String,
        shouldSpeak: Boolean,
        allowFollowUp: Boolean
    ) {
        if (!shouldSpeak) {
            setIdleOrOffline()
            return
        }
        scope.launch {
            val settings = preferences.getSnapshot()
            val effectiveLocale = if (LanguageUtils.hasMalayalamScript(text)) "ml-IN" else "en-GB"
            _orbState.value = ZenoOrbState.SPEAKING
            tts.speak(
                text = text,
                config = TtsSpeechConfig(
                    profile = settings.voiceProfile,
                    pitch = settings.voicePitch,
                    rate = settings.voiceRate,
                    preferredVoiceName = settings.preferredTtsVoiceName,
                    localeTag = effectiveLocale
                )
            ) {
                if (allowFollowUp) {
                    startListening()
                } else {
                    setIdleOrOffline()
                }
            }
        }
    }

    private fun setIdleOrOffline() {
        _orbState.value = if (inspector.isOnline()) ZenoOrbState.IDLE else ZenoOrbState.OFFLINE
    }
}
