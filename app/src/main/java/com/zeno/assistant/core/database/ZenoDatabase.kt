package com.zeno.assistant.core.database

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.zeno.assistant.core.common.ActionStatus
import com.zeno.assistant.core.common.ActivityLogItem
import com.zeno.assistant.core.common.AiTier
import com.zeno.assistant.core.common.AutomationItem
import com.zeno.assistant.core.common.AutomationStep
import com.zeno.assistant.core.common.ChatMessage
import com.zeno.assistant.core.common.MemoryCategory
import com.zeno.assistant.core.common.MemoryItem
import com.zeno.assistant.core.common.MessageRole
import com.zeno.assistant.core.common.ToolRiskLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class ZenoDatabase(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _memories = MutableStateFlow<List<MemoryItem>>(emptyList())
    val memories: StateFlow<List<MemoryItem>> = _memories.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _activityLogs = MutableStateFlow<List<ActivityLogItem>>(emptyList())
    val activityLogs: StateFlow<List<ActivityLogItem>> = _activityLogs.asStateFlow()

    private val _automations = MutableStateFlow<List<AutomationItem>>(emptyList())
    val automations: StateFlow<List<AutomationItem>> = _automations.asStateFlow()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE memories (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                category TEXT NOT NULL,
                key_name TEXT NOT NULL,
                content TEXT NOT NULL,
                language TEXT NOT NULL DEFAULT 'en-IN',
                pinned INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                role TEXT NOT NULL,
                text TEXT NOT NULL,
                ai_tier TEXT NOT NULL,
                tool_summary TEXT,
                language TEXT NOT NULL DEFAULT 'en-IN',
                timestamp INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE activity_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                action_name TEXT NOT NULL,
                risk_level TEXT NOT NULL,
                status TEXT NOT NULL,
                summary TEXT NOT NULL,
                ai_tier TEXT NOT NULL,
                latency_ms INTEGER NOT NULL,
                timestamp INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE automations (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                description TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1,
                trigger_type TEXT NOT NULL,
                trigger_value TEXT NOT NULL,
                steps_json TEXT NOT NULL,
                last_run_at INTEGER,
                last_status TEXT
            )
            """.trimIndent()
        )
        seedStarterData(db)
    }

    private fun seedStarterData(db: SQLiteDatabase) {
        val now = System.currentTimeMillis()
        // Seed sample memory entries so the Memory screen feels alive right away
        insertMemoryRaw(
            db,
            MemoryCategory.PROJECT,
            "Current Project",
            "Building ZENO — personal hybrid AI Android assistant for Samsung One UI.",
            pinned = true,
            updatedAt = now
        )
        insertMemoryRaw(
            db,
            MemoryCategory.PREFERENCE,
            "Languages",
            "Prefers English (India), Malayalam, and Manglish command support.",
            pinned = true,
            updatedAt = now
        )

        // Seed starter multi-step automations
        val starterAutomations = listOf(
            AutomationItem(
                name = "Morning Briefing",
                description = "Check battery, storage, and connectivity status.",
                enabled = true,
                triggerType = "VOICE_PHRASE",
                triggerValue = "Good morning ZENO",
                steps = listOf(
                    AutomationStep(toolName = "device.status", label = "Check device status"),
                    AutomationStep(toolName = "memory.recall", args = mapOf("query" to "project"), label = "Recall active project")
                )
            ),
            AutomationItem(
                name = "Night Mode Prep",
                description = "Dim screen brightness, lower media volume, and turn off torch.",
                enabled = true,
                triggerType = "VOICE_PHRASE",
                triggerValue = "Night mode",
                steps = listOf(
                    AutomationStep(toolName = "device.brightness", args = mapOf("percent" to "15"), label = "Brightness 15%"),
                    AutomationStep(toolName = "device.volume", args = mapOf("percent" to "20"), label = "Volume 20%"),
                    AutomationStep(toolName = "device.torch", args = mapOf("state" to "off"), label = "Torch off")
                )
            ),
            AutomationItem(
                name = "Quick Torch Off",
                description = "Ensure flashlight is off and report battery percentage.",
                enabled = true,
                triggerType = "MANUAL",
                triggerValue = "One-tap",
                steps = listOf(
                    AutomationStep(toolName = "device.torch", args = mapOf("state" to "off"), label = "Torch off"),
                    AutomationStep(toolName = "device.status", label = "Battery status")
                )
            )
        )
        starterAutomations.forEach { item ->
            val cv = ContentValues().apply {
                put("name", item.name)
                put("description", item.description)
                put("enabled", if (item.enabled) 1 else 0)
                put("trigger_type", item.triggerType)
                put("trigger_value", item.triggerValue)
                put("steps_json", json.encodeToString(item.steps))
            }
            db.insert("automations", null, cv)
        }
    }

    private fun insertMemoryRaw(
        db: SQLiteDatabase,
        category: MemoryCategory,
        key: String,
        content: String,
        language: String = "en-IN",
        pinned: Boolean = false,
        updatedAt: Long = System.currentTimeMillis()
    ) {
        val cv = ContentValues().apply {
            put("category", category.name)
            put("key_name", key)
            put("content", content)
            put("language", language)
            put("pinned", if (pinned) 1 else 0)
            put("updated_at", updatedAt)
        }
        db.insert("memories", null, cv)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    suspend fun refreshAll() = withContext(Dispatchers.IO) {
        _memories.value = queryMemories()
        _messages.value = queryMessages()
        _activityLogs.value = queryLogs()
        _automations.value = queryAutomations()
    }

    // --- Memory ---
    private fun queryMemories(): List<MemoryItem> {
        val out = mutableListOf<MemoryItem>()
        readableDatabase.rawQuery(
            "SELECT id, category, key_name, content, language, pinned, updated_at FROM memories ORDER BY pinned DESC, updated_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    MemoryItem(
                        id = c.getLong(0),
                        category = runCatching { MemoryCategory.valueOf(c.getString(1)) }.getOrDefault(MemoryCategory.FACT),
                        key = c.getString(2),
                        content = c.getString(3),
                        language = c.getString(4),
                        pinned = c.getInt(5) == 1,
                        updatedAt = c.getLong(6)
                    )
                )
            }
        }
        return out
    }

    suspend fun upsertMemory(item: MemoryItem): Long = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            put("category", item.category.name)
            put("key_name", item.key.trim())
            put("content", item.content.trim())
            put("language", item.language)
            put("pinned", if (item.pinned) 1 else 0)
            put("updated_at", System.currentTimeMillis())
        }
        val id = if (item.id > 0) {
            writableDatabase.update("memories", cv, "id = ?", arrayOf(item.id.toString()))
            item.id
        } else {
            writableDatabase.insert("memories", null, cv)
        }
        _memories.value = queryMemories()
        id
    }

    suspend fun deleteMemory(id: Long) = withContext(Dispatchers.IO) {
        writableDatabase.delete("memories", "id = ?", arrayOf(id.toString()))
        _memories.value = queryMemories()
    }

    suspend fun searchMemories(query: String, limit: Int = 8): List<MemoryItem> = withContext(Dispatchers.IO) {
        val all = queryMemories()
        if (query.isBlank()) return@withContext all.take(limit)
        val tokens = query.lowercase().split(Regex("\\s+")).filter { it.length > 1 }
        if (tokens.isEmpty()) return@withContext all.take(limit)
        all.filter { item ->
            val hay = "${item.key} ${item.content} ${item.category.label}".lowercase()
            tokens.any { hay.contains(it) }
        }.take(limit)
    }

    suspend fun clearAllMemories() = withContext(Dispatchers.IO) {
        writableDatabase.delete("memories", null, null)
        _memories.value = emptyList()
    }

    // --- Chat messages ---
    private fun queryMessages(limit: Int = 150): List<ChatMessage> {
        val out = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            "SELECT id, role, text, ai_tier, tool_summary, language, timestamp FROM messages ORDER BY timestamp ASC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ChatMessage(
                        id = c.getLong(0),
                        role = runCatching { MessageRole.valueOf(c.getString(1)) }.getOrDefault(MessageRole.USER),
                        text = c.getString(2),
                        aiTier = runCatching { AiTier.valueOf(c.getString(3)) }.getOrDefault(AiTier.SYSTEM),
                        toolSummary = c.getString(4),
                        language = c.getString(5),
                        timestamp = c.getLong(6)
                    )
                )
            }
        }
        return out
    }

    suspend fun addMessage(message: ChatMessage): Long = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            put("role", message.role.name)
            put("text", message.text)
            put("ai_tier", message.aiTier.name)
            put("tool_summary", message.toolSummary)
            put("language", message.language)
            put("timestamp", message.timestamp)
        }
        val id = writableDatabase.insert("messages", null, cv)
        _messages.value = queryMessages()
        id
    }

    suspend fun clearMessages() = withContext(Dispatchers.IO) {
        writableDatabase.delete("messages", null, null)
        _messages.value = emptyList()
    }

    // --- Activity Logs ---
    private fun queryLogs(limit: Int = 60): List<ActivityLogItem> {
        val out = mutableListOf<ActivityLogItem>()
        readableDatabase.rawQuery(
            "SELECT id, action_name, risk_level, status, summary, ai_tier, latency_ms, timestamp FROM activity_logs ORDER BY timestamp DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ActivityLogItem(
                        id = c.getLong(0),
                        actionName = c.getString(1),
                        riskLevel = runCatching { ToolRiskLevel.valueOf(c.getString(2)) }.getOrDefault(ToolRiskLevel.LOW),
                        status = runCatching { ActionStatus.valueOf(c.getString(3)) }.getOrDefault(ActionStatus.SUCCESS),
                        summary = c.getString(4),
                        aiTier = runCatching { AiTier.valueOf(c.getString(5)) }.getOrDefault(AiTier.SYSTEM),
                        latencyMs = c.getLong(6),
                        timestamp = c.getLong(7)
                    )
                )
            }
        }
        return out
    }

    suspend fun logActivity(item: ActivityLogItem) = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            put("action_name", item.actionName)
            put("risk_level", item.riskLevel.name)
            put("status", item.status.name)
            put("summary", item.summary)
            put("ai_tier", item.aiTier.name)
            put("latency_ms", item.latencyMs)
            put("timestamp", item.timestamp)
        }
        writableDatabase.insert("activity_logs", null, cv)
        _activityLogs.value = queryLogs()
    }

    // --- Automations ---
    private fun queryAutomations(): List<AutomationItem> {
        val out = mutableListOf<AutomationItem>()
        readableDatabase.rawQuery(
            "SELECT id, name, description, enabled, trigger_type, trigger_value, steps_json, last_run_at, last_status FROM automations ORDER BY id ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val steps = runCatching {
                    json.decodeFromString<List<AutomationStep>>(c.getString(6))
                }.getOrDefault(emptyList())
                out.add(
                    AutomationItem(
                        id = c.getLong(0),
                        name = c.getString(1),
                        description = c.getString(2),
                        enabled = c.getInt(3) == 1,
                        triggerType = c.getString(4),
                        triggerValue = c.getString(5),
                        steps = steps,
                        lastRunAt = if (c.isNull(7)) null else c.getLong(7),
                        lastStatus = c.getString(8)
                    )
                )
            }
        }
        return out
    }

    suspend fun saveAutomation(item: AutomationItem): Long = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            put("name", item.name.trim())
            put("description", item.description.trim())
            put("enabled", if (item.enabled) 1 else 0)
            put("trigger_type", item.triggerType)
            put("trigger_value", item.triggerValue.trim())
            put("steps_json", json.encodeToString(item.steps))
            if (item.lastRunAt != null) put("last_run_at", item.lastRunAt)
            put("last_status", item.lastStatus)
        }
        val id = if (item.id > 0) {
            writableDatabase.update("automations", cv, "id = ?", arrayOf(item.id.toString()))
            item.id
        } else {
            writableDatabase.insert("automations", null, cv)
        }
        _automations.value = queryAutomations()
        id
    }

    suspend fun updateAutomationRun(id: Long, status: String) = withContext(Dispatchers.IO) {
        val cv = ContentValues().apply {
            put("last_run_at", System.currentTimeMillis())
            put("last_status", status)
        }
        writableDatabase.update("automations", cv, "id = ?", arrayOf(id.toString()))
        _automations.value = queryAutomations()
    }

    suspend fun deleteAutomation(id: Long) = withContext(Dispatchers.IO) {
        writableDatabase.delete("automations", "id = ?", arrayOf(id.toString()))
        _automations.value = queryAutomations()
    }

    companion object {
        private const val DB_NAME = "zeno_assistant.db"
        private const val DB_VERSION = 1
    }
}
