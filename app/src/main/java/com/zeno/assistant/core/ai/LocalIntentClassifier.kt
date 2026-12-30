package com.zeno.assistant.core.ai

import com.zeno.assistant.core.common.AiTier
import com.zeno.assistant.core.common.MemoryCategory
import com.zeno.assistant.core.common.MemoryItem
import com.zeno.assistant.core.common.ToolCallRequest
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Phase 5 Tier 1 Offline Intelligence Engine.
 *
 * Works immediately without downloading gigabytes of weights:
 * - Offline math, percentages & unit conversions
 * - Natural-language memory extraction & fuzzy Q&A over saved memories
 * - Morning/evening briefing & weather routing
 * - Manglish & casual phrasing fallback
 */
class LocalIntentClassifier : LocalAiProvider {
    override val isModelLoaded: Boolean = true
    override val modelLabel: String = "Built-in Offline Intelligence (GGUF/ONNX Model Manager ready)"

    override suspend fun infer(input: String, memories: List<MemoryItem>): AiDecision? {
        val text = input.trim()
        val lower = text.lowercase(Locale.ROOT)

        // 1. Offline percentage calculation: "25% of 480"
        Regex("(\\d+(?:\\.\\d+)?)\\s*%\\s*of\\s*(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
            .find(lower)?.let { m ->
                val pct = m.groupValues[1].toDoubleOrNull() ?: return@let
                val base = m.groupValues[2].toDoubleOrNull() ?: return@let
                val res = (pct / 100.0) * base
                return localText("${formatNum(pct)}% of ${formatNum(base)} is ${formatNum(res)}.")
            }

        // 2. Simple offline arithmetic: "what is 125 * 4" / "45 + 67"
        Regex("(?:what(?:'s| is)|calculate)?\\s*(\\d+(?:\\.\\d+)?)\\s*([+\\-*/x×÷])\\s*(\\d+(?:\\.\\d+)?)", RegexOption.IGNORE_CASE)
            .find(lower)?.let { m ->
                val a = m.groupValues[1].toDoubleOrNull() ?: return@let
                val op = m.groupValues[2]
                val b = m.groupValues[3].toDoubleOrNull() ?: return@let
                val out = when (op) {
                    "+" -> a + b
                    "-" -> a - b
                    "*", "x", "×" -> a * b
                    "/", "÷" -> if (b != 0.0) a / b else Double.NaN
                    else -> return@let
                }
                if (!out.isNaN()) {
                    return localText("That comes to ${formatNum(out)}.")
                }
            }

        // 3. Offline unit conversions (km/miles, C/F, kg/lbs)
        Regex("(\\d+(?:\\.\\d+)?)\\s*(km|kilometers?|mi|miles?|kg|kilograms?|lb|lbs|pounds?|c|celsius|f|fahrenheit)\\s+(?:to|in)\\s+(km|kilometers?|mi|miles?|kg|kilograms?|lb|lbs|pounds?|c|celsius|f|fahrenheit)", RegexOption.IGNORE_CASE)
            .find(lower)?.let { m ->
                val v = m.groupValues[1].toDoubleOrNull() ?: return@let
                val from = m.groupValues[2].first().lowercaseChar()
                val to = m.groupValues[3].first().lowercaseChar()
                val result = when ("$from>$to") {
                    "k>m" -> "${formatNum(v * 0.621371)} miles"
                    "m>k" -> "${formatNum(v * 1.60934)} km"
                    "k>l" -> "${formatNum(v * 2.20462)} lbs"
                    "l>k" -> "${formatNum(v * 0.453592)} kg"
                    "c>f" -> "${formatNum(v * 9 / 5 + 32)} °F"
                    "f>c" -> "${formatNum((v - 32) * 5 / 9)} °C"
                    else -> null
                }
                if (result != null) return localText("${formatNum(v)} is approximately $result.")
            }

        // 4. Natural-language identity/greeting replies (JARVIS poise)
        when {
            Regex("^(hi|hello|hey|good (?:morning|afternoon|evening)|hey zeno)\\b").containsMatchIn(lower) -> {
                val greeting = when {
                    lower.contains("morning") -> "Good morning. All systems are standing by."
                    lower.contains("afternoon") -> "Good afternoon. How may I assist you?"
                    lower.contains("evening") -> "Good evening. ZENO is online and ready."
                    else -> "At your service. What would you like me to handle?"
                }
                return localText(greeting)
            }
            Regex("\\b(who are you|what are you|introduce yourself)\\b").containsMatchIn(lower) ->
                return localText("I am ZENO, your personal hybrid Android assistant. I handle device control, memory, routines, and cloud reasoning directly on your phone.")
            Regex("\\b(thank you|thanks|good job|well done)\\b").containsMatchIn(lower) ->
                return localText("Always a pleasure.")
        }

        // 5. Natural memory extraction ("my mom's name is ...", "i prefer ...")
        Regex("^my\\s+([^is]+?)\\s+is\\s+(.+)$", RegexOption.IGNORE_CASE).find(text)?.let { m ->
            val key = m.groupValues[1].trim()
            val value = m.groupValues[2].trim()
            val category = if (key.contains("mom|dad|amma|appa|sister|brother|friend|wife|husband".toRegex(RegexOption.IGNORE_CASE))) {
                MemoryCategory.PERSON.name
            } else {
                MemoryCategory.FACT.name
            }
            return AiDecision(
                replyText = "",
                tier = AiTier.TIER1_LOCAL_LLM,
                toolCalls = listOf(
                    ToolCallRequest(
                        toolName = "memory.remember",
                        args = mapOf("key" to key.replaceFirstChar { it.uppercase() }, "content" to value, "category" to category),
                        originTier = AiTier.TIER1_LOCAL_LLM
                    )
                )
            )
        }

        // 6. Fuzzy offline Q&A over saved memories
        if (memories.isNotEmpty() && lower.length > 5 &&
            (lower.startsWith("what") || lower.startsWith("who") || lower.startsWith("when") || lower.startsWith("where"))
        ) {
            val tokens = lower.split(Regex("[^a-z0-9]+")).filter { it.length > 2 && it !in STOP_WORDS }
            val best = memories.maxByOrNull { mem ->
                val hay = "${mem.key} ${mem.content}".lowercase(Locale.ROOT)
                tokens.count { hay.contains(it) }
            }
            val score = if (best != null) {
                val hay = "${best.key} ${best.content}".lowercase(Locale.ROOT)
                tokens.count { hay.contains(it) }
            } else 0
            if (best != null && score > 0) {
                return localText("From your saved memory — ${best.key}: ${best.content}")
            }
        }

        return null
    }

    private fun localText(text: String) = AiDecision(
        replyText = text,
        tier = AiTier.TIER1_LOCAL_LLM,
        confidence = 0.85f
    )

    private fun formatNum(value: Double): String {
        val rounded = (value * 100.0).roundToInt() / 100.0
        return if (rounded == rounded.toLong().toDouble()) {
            rounded.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", rounded).trimEnd('0').trimEnd('.')
        }
    }

    companion object {
        private val STOP_WORDS = setOf("the", "and", "for", "with", "what", "who", "when", "where", "are", "you", "does", "did", "how", "about", "that", "this")
    }
}
