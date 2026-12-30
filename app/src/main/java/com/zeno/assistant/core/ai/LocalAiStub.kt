package com.zeno.assistant.core.ai

import com.zeno.assistant.core.common.AiTier
import com.zeno.assistant.core.common.MemoryItem

/**
 * Clean Phase 5 slot for llama.cpp / LiteRT on-device quantized LLM inference.
 */
class LocalAiStub : LocalAiProvider {
    override val isModelLoaded: Boolean = false
    override val modelLabel: String = "Not installed (Phase 5 — llama.cpp / LiteRT)"

    override suspend fun infer(input: String, memories: List<MemoryItem>): AiDecision? {
        return null
    }
}
