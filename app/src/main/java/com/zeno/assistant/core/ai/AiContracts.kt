package com.zeno.assistant.core.ai

import com.zeno.assistant.core.common.AiTier
import com.zeno.assistant.core.common.ChatMessage
import com.zeno.assistant.core.common.MemoryItem
import com.zeno.assistant.core.common.ToolCallRequest

data class AiDecision(
    val replyText: String,
    val tier: AiTier,
    val toolCalls: List<ToolCallRequest> = emptyList(),
    val confidence: Float = 1f,
    val error: String? = null
)

interface LocalAiProvider {
    val isModelLoaded: Boolean
    val modelLabel: String
    suspend fun infer(input: String, memories: List<MemoryItem>): AiDecision?
}
