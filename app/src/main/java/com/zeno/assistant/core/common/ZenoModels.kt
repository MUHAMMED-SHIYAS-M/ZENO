package com.zeno.assistant.core.common

import kotlinx.serialization.Serializable

enum class ZenoOrbState {
    IDLE,
    LISTENING,
    THINKING,
    EXECUTING,
    SPEAKING,
    OFFLINE,
    ERROR
}

enum class AiTier(val label: String, val shortLabel: String) {
    TIER0_RULES("Local Rules", "T0 LOCAL"),
    TIER1_LOCAL_LLM("Local LLM", "T1 LOCAL"),
    TIER2_CLOUD_GEMINI("Gemini Cloud", "T2 GEMINI"),
    SYSTEM("System", "SYS")
}

enum class AiRoutingMode(val label: String, val description: String) {
    HYBRID("Hybrid", "Tier 0 rules offline, Gemini cloud for reasoning"),
    LOCAL_ONLY("Local Only", "Never send prompts to cloud AI"),
    CLOUD_ONLY("Cloud First", "Prefer Gemini API with offline fallback")
}

enum class ActivationMode(val label: String) {
    BOTH("Voice + Manual"),
    VOICE_ONLY("Voice Only"),
    MANUAL_ONLY("Manual Only")
}

enum class PowerProfile(val label: String, val description: String) {
    BALANCED("Balanced", "Wake word active while screen is on or charging"),
    ALWAYS_ON("Always-On", "Screen-off listening (higher battery usage)"),
    MANUAL("Manual", "Zero idle microphone drain")
}

enum class LanguageMode(val label: String, val localeTag: String) {
    AUTO("Auto (EN/ML)", "en-IN"),
    EN_IN("English (IN)", "en-IN"),
    ML_IN("Malayalam (IN)", "ml-IN")
}

enum class VoiceProfile(
    val label: String,
    val description: String,
    val defaultPitch: Float,
    val defaultRate: Float
) {
    JARVIS(
        label = "Shadow (Deep Male)",
        description = "Deep, mature, mysterious male · calm, slow cinematic delivery with pauses",
        defaultPitch = 0.72f,
        defaultRate = 0.84f
    ),
    NATURAL(
        label = "Natural",
        description = "Balanced neutral pitch and conversational speed",
        defaultPitch = 1.0f,
        defaultRate = 1.0f
    ),
    CUSTOM(
        label = "Custom",
        description = "Tune pitch, pace, and locked male voice manually",
        defaultPitch = 0.75f,
        defaultRate = 0.86f
    )
}

data class VoiceOption(
    val name: String,
    val displayLabel: String,
    val localeTag: String,
    val isOffline: Boolean,
    val isLikelyMale: Boolean,
    val qualityScore: Int
)

enum class MemoryCategory(val label: String) {
    PREFERENCE("Preference"),
    PERSON("Person"),
    PROJECT("Project"),
    FACT("Fact"),
    DATE("Date"),
    ROUTINE("Routine")
}

enum class MessageRole {
    USER,
    ASSISTANT,
    TOOL
}

enum class ToolRiskLevel(val label: String) {
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High"),
    CRITICAL("Critical")
}

enum class ActionStatus {
    SUCCESS,
    CANCELLED,
    FAILED,
    BLOCKED,
    PENDING_CONFIRMATION
}

data class MemoryItem(
    val id: Long = 0,
    val category: MemoryCategory,
    val key: String,
    val content: String,
    val language: String = "en-IN",
    val pinned: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

data class ChatMessage(
    val id: Long = 0,
    val role: MessageRole,
    val text: String,
    val aiTier: AiTier = AiTier.SYSTEM,
    val toolSummary: String? = null,
    val language: String = "en-IN",
    val timestamp: Long = System.currentTimeMillis()
)

data class ActivityLogItem(
    val id: Long = 0,
    val actionName: String,
    val riskLevel: ToolRiskLevel,
    val status: ActionStatus,
    val summary: String,
    val aiTier: AiTier,
    val latencyMs: Long,
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
data class AutomationStep(
    val toolName: String,
    val args: Map<String, String> = emptyMap(),
    val label: String = toolName
)

data class AutomationItem(
    val id: Long = 0,
    val name: String,
    val description: String,
    val enabled: Boolean = true,
    val triggerType: String, // VOICE_PHRASE, SCHEDULE, MANUAL
    val triggerValue: String,
    val steps: List<AutomationStep>,
    val lastRunAt: Long? = null,
    val lastStatus: String? = null
)

data class ToolCallRequest(
    val toolName: String,
    val args: Map<String, String> = emptyMap(),
    val originTier: AiTier = AiTier.TIER0_RULES
)

data class PendingConfirmation(
    val id: String,
    val toolName: String,
    val args: Map<String, String>,
    val riskLevel: ToolRiskLevel,
    val title: String,
    val description: String,
    val spokenPrompt: String,
    val originTier: AiTier
)

data class DeviceSnapshot(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val networkLabel: String,
    val isOnline: Boolean,
    val mediaVolumePercent: Int,
    val brightnessPercent: Int,
    val freeStorageGb: Double,
    val totalStorageGb: Double,
    val torchOn: Boolean
)
