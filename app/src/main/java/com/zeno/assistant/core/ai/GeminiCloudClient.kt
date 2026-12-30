package com.zeno.assistant.core.ai

import com.zeno.assistant.core.common.AiTier
import com.zeno.assistant.core.common.ChatMessage
import com.zeno.assistant.core.common.MemoryItem
import com.zeno.assistant.core.common.MessageRole
import com.zeno.assistant.core.common.Redactor
import com.zeno.assistant.core.common.ToolCallRequest
import com.zeno.assistant.core.control.ToolRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class GeminiCloudClient(
    private val toolRegistry: ToolRegistry
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }
    private val mediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun testConnection(apiKey: String, model: String): Result<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) return@withContext Result.failure(IllegalArgumentException("API key is empty"))
        val body = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", "Reply with only: ZENO online") })
                    })
                })
            })
        }
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
            .post(body.toString().toRequestBody(mediaType))
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code}: ${extractErrorMessage(raw)}")
                }
                val text = extractFirstText(raw).ifBlank { "Connected" }
                "Connected to $model — \"$text\""
            }
        }
    }

    suspend fun ask(
        apiKey: String,
        model: String,
        userText: String,
        history: List<ChatMessage>,
        memories: List<MemoryItem>,
        deviceSummary: String,
        redactSensitive: Boolean,
        preferredLanguage: String
    ): AiDecision = withContext(Dispatchers.IO) {
        val safeUserText = if (redactSensitive) Redactor.redactForCloud(userText) else userText
        val memoryBlock = if (memories.isEmpty()) {
            "None saved yet."
        } else {
            memories.joinToString("\n") { "- [${it.category.label}] ${it.key}: ${it.content}" }
        }

        val systemInstruction = """
            You are ZENO, a personal native Android AI assistant on the user's Samsung phone.
            Persona & delivery: Speak as a deep, mature, calm, mysterious, and quietly confident male AI — intimate, composed, and cinematic with subtle natural pauses using "..." where impactful. Clear English pronunciation, concise phrasing, zero theatrical clutter or markdown symbols.
            Core principle: Execute tasks using your provided tools instead of explaining how the user can do them manually.
            Be concise and voice-friendly (no markdown tables, bullets, or asterisks in spoken answers).
            Language support: Respond naturally in English, Malayalam (ml-IN), or Manglish depending on the user's language (current hint: $preferredLanguage).
            Never claim you executed an action unless you emit the corresponding tool call.
            Current phone status: $deviceSummary
            Relevant long-term memory:
            $memoryBlock
        """.trimIndent()

        val contents = buildJsonArray {
            history.takeLast(8).forEach { msg ->
                val role = if (msg.role == MessageRole.USER) "user" else "model"
                val contentText = if (redactSensitive) Redactor.redactForCloud(msg.text) else msg.text
                add(buildJsonObject {
                    put("role", role)
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", contentText) })
                    })
                })
            }
            add(buildJsonObject {
                put("role", "user")
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", safeUserText) })
                })
            })
        }

        val payload = buildJsonObject {
            put("systemInstruction", buildJsonObject {
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", systemInstruction) })
                })
            })
            put("contents", contents)
            put("tools", buildJsonArray {
                add(buildJsonObject {
                    put("functionDeclarations", buildToolDeclarations())
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", 0.4)
                put("maxOutputTokens", 512)
            })
        }

        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
            .post(payload.toString().toRequestBody(mediaType))
            .build()

        runCatching {
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@use AiDecision(
                        replyText = "Gemini error (${resp.code}): ${extractErrorMessage(raw)}",
                        tier = AiTier.TIER2_CLOUD_GEMINI,
                        error = "HTTP ${resp.code}"
                    )
                }
                parseGeminiResponse(raw)
            }
        }.getOrElse { ex ->
            AiDecision(
                replyText = "Couldn't reach Gemini (${ex.message ?: "network error"}).",
                tier = AiTier.TIER2_CLOUD_GEMINI,
                error = ex.message
            )
        }
    }

    private fun buildToolDeclarations(): JsonArray = buildJsonArray {
        toolRegistry.all().forEach { tool ->
            add(buildJsonObject {
                put("name", tool.name)
                put("description", tool.description)
                put("parameters", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        tool.params.forEach { p ->
                            put(p.name, buildJsonObject {
                                put("type", p.type)
                                put("description", p.description)
                            })
                        }
                    })
                    val required = tool.params.filter { it.required }.map { it.name }
                    if (required.isNotEmpty()) {
                        put("required", buildJsonArray {
                            required.forEach { add(JsonPrimitive(it)) }
                        })
                    }
                })
            })
        }
    }

    private fun parseGeminiResponse(raw: String): AiDecision {
        val root = json.parseToJsonElement(raw).jsonObject
        val parts = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("content")?.jsonObject
            ?.get("parts")?.jsonArray
            ?: return AiDecision("No response returned from Gemini.", AiTier.TIER2_CLOUD_GEMINI)

        val textParts = mutableListOf<String>()
        val toolCalls = mutableListOf<ToolCallRequest>()

        parts.forEach { element ->
            val obj = element.jsonObject
            obj["text"]?.jsonPrimitive?.contentOrNull?.let { if (it.isNotBlank()) textParts.add(it.trim()) }
            obj["functionCall"]?.jsonObject?.let { fc ->
                val name = fc["name"]?.jsonPrimitive?.contentOrNull ?: return@let
                val argsObj = fc["args"] as? JsonObject
                val argsMap = argsObj?.entries?.associate { (k, v) ->
                    k to (v.jsonPrimitive.contentOrNull ?: v.toString())
                } ?: emptyMap()
                toolCalls.add(
                    ToolCallRequest(
                        toolName = name,
                        args = argsMap,
                        originTier = AiTier.TIER2_CLOUD_GEMINI
                    )
                )
            }
        }

        return AiDecision(
            replyText = textParts.joinToString("\n").trim(),
            tier = AiTier.TIER2_CLOUD_GEMINI,
            toolCalls = toolCalls
        )
    }

    private fun extractFirstText(raw: String): String = runCatching {
        val root = json.parseToJsonElement(raw).jsonObject
        root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("content")?.jsonObject
            ?.get("parts")?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty().trim()
    }.getOrDefault("")

    private fun extractErrorMessage(raw: String): String = runCatching {
        val root = json.parseToJsonElement(raw).jsonObject
        root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull ?: raw.take(140)
    }.getOrDefault(raw.take(140))
}
