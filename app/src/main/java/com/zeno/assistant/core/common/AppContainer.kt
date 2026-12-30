package com.zeno.assistant.core.common

import android.content.Context
import com.zeno.assistant.core.ai.AiRouter
import com.zeno.assistant.core.ai.GeminiCloudClient
import com.zeno.assistant.core.ai.LocalAiStub
import com.zeno.assistant.core.ai.Tier0RuleEngine
import com.zeno.assistant.core.control.ActionOrchestrator
import com.zeno.assistant.core.control.DeviceInspector
import com.zeno.assistant.core.control.ToolRegistry
import com.zeno.assistant.core.control.buildAdvancedTools
import com.zeno.assistant.core.control.buildBuiltInTools
import com.zeno.assistant.core.database.ZenoDatabase
import com.zeno.assistant.core.datastore.ZenoPreferences
import com.zeno.assistant.core.session.ZenoSessionController
import com.zeno.assistant.core.update.AppUpdateManager
import com.zeno.assistant.core.voice.AndroidSpeechRecognizerProvider
import com.zeno.assistant.core.voice.AndroidTtsProvider
import com.zeno.assistant.core.voice.WakeWordStub

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val preferences = ZenoPreferences(appContext)
    val database = ZenoDatabase(appContext)
    val inspector = DeviceInspector(appContext)

    val stt = AndroidSpeechRecognizerProvider(appContext)
    val tts = AndroidTtsProvider(appContext)
    val wakeWord = WakeWordStub()

    val toolRegistry = ToolRegistry(
        buildBuiltInTools(appContext, inspector, database) + buildAdvancedTools()
    )
    val orchestrator = ActionOrchestrator(toolRegistry, database)

    val tier0Engine = Tier0RuleEngine()
    val localAi = LocalAiStub()
    val geminiClient = GeminiCloudClient(toolRegistry)
    val aiRouter = AiRouter(tier0Engine, localAi, geminiClient, preferences, inspector)

    val session = ZenoSessionController(
        preferences = preferences,
        database = database,
        stt = stt,
        tts = tts,
        aiRouter = aiRouter,
        orchestrator = orchestrator,
        inspector = inspector
    )

    val updateManager = AppUpdateManager(appContext)
}
