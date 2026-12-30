package com.zeno.assistant.feature.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.zeno.assistant.BuildConfig
import com.zeno.assistant.core.common.ActivationMode
import com.zeno.assistant.core.common.AiRoutingMode
import com.zeno.assistant.core.common.AppContainer
import com.zeno.assistant.core.common.LanguageMode
import com.zeno.assistant.core.common.PowerProfile
import com.zeno.assistant.core.common.VoiceProfile
import com.zeno.assistant.core.control.ServiceHealthUtils
import com.zeno.assistant.core.datastore.ZenoSettingsState
import com.zeno.assistant.core.designsystem.GlassCard
import com.zeno.assistant.core.designsystem.ZenoColors
import com.zeno.assistant.core.update.UpdateUiState
import com.zeno.assistant.core.voice.WakeWordForegroundService
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    container: AppContainer,
    onRequestPermissions: (Array<String>) -> Unit
) {
    val context = LocalContext.current
    val settings by container.preferences.settingsFlow.collectAsState(initial = ZenoSettingsState())
    val hasOfflineMl by container.session.hasOfflineMalayalamVoice.collectAsState()
    val hasBritishVoice by container.session.hasBritishVoice.collectAsState()
    val britishVoices by container.session.availableBritishVoices.collectAsState()
    val activeVoiceLabel by container.session.activeVoiceLabel.collectAsState()
    val updateState by container.updateManager.state.collectAsState()
    val wakeRunning by WakeWordForegroundService.isRunning.collectAsState()
    val wakeStatus by WakeWordForegroundService.statusText.collectAsState()
    val installedModels by container.modelManager.installedFiles.collectAsState()
    val modelDlState by container.modelManager.downloadState.collectAsState()
    val scope = rememberCoroutineScope()

    var apiKeyDraft by remember { mutableStateOf("") }
    var modelDraft by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }
    var cityDraft by remember(settings.defaultCity) { mutableStateOf(settings.defaultCity) }
    var denylistDraft by remember { mutableStateOf("") }
    var updateUrlDraft by remember(settings.updateManifestUrl) { mutableStateOf(settings.updateManifestUrl) }
    var connectionStatus by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    // Re-evaluate all Android permission badges whenever returning from Settings / permission dialogs
    var permRefreshTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permRefreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Hybrid AI, voice activation, privacy, and Samsung permissions",
                style = MaterialTheme.typography.bodyMedium
            )
        }

        // Hybrid AI & Gemini Key
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("HYBRID AI & GEMINI", style = MaterialTheme.typography.labelSmall, color = ZenoColors.AccentCyan)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AiRoutingMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.aiRoutingMode == mode,
                                onClick = { scope.launch { container.preferences.setAiRoutingMode(mode) } },
                                label = { Text(mode.label) },
                                colors = settingChipColors()
                            )
                        }
                    }
                    Text(settings.aiRoutingMode.description, style = MaterialTheme.typography.bodyMedium)

                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = {
                            Text(
                                if (settings.hasGeminiKey) "Gemini API Key (saved securely)" else "Enter Gemini API Key",
                                color = ZenoColors.TextMuted
                            )
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors()
                    )

                    OutlinedTextField(
                        value = modelDraft,
                        onValueChange = { modelDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Gemini Model", color = ZenoColors.TextMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors()
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    if (apiKeyDraft.isNotBlank()) {
                                        container.preferences.setGeminiApiKey(apiKeyDraft)
                                        apiKeyDraft = ""
                                    }
                                    container.preferences.setGeminiModel(modelDraft)
                                    connectionStatus = "Saved encrypted in Android Keystore."
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ZenoColors.AccentCyan,
                                contentColor = ZenoColors.BackgroundPrimary
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Save")
                        }
                        OutlinedButton(
                            enabled = !testing,
                            onClick = {
                                scope.launch {
                                    testing = true
                                    connectionStatus = "Testing connection…"
                                    val key = apiKeyDraft.ifBlank { container.preferences.getGeminiApiKey() }
                                    val res = container.geminiClient.testConnection(key, modelDraft)
                                    connectionStatus = res.getOrElse { "Failed: ${it.message}" }
                                    testing = false
                                }
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(if (testing) "Testing…" else "Test API", color = ZenoColors.TextPrimary)
                        }
                    }
                    connectionStatus?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = ZenoColors.AccentCyan)
                    }
                    Text(
                        "Local LLM (Tier 1): ${container.localAi.modelLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenoColors.TextMuted
                    )
                }
            }
        }

        // JARVIS Voice Studio
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = ZenoColors.AccentCyan.copy(alpha = 0.4f)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RecordVoiceOver,
                            contentDescription = null,
                            tint = ZenoColors.AccentCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "ZENO VOICE STUDIO · DEEP CINEMATIC PROFILE",
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenoColors.AccentCyan
                        )
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        VoiceProfile.entries.forEach { profile ->
                            FilterChip(
                                selected = settings.voiceProfile == profile,
                                onClick = { scope.launch { container.preferences.setVoiceProfile(profile) } },
                                label = { Text(profile.label) },
                                colors = settingChipColors()
                            )
                        }
                    }

                    Text(
                        text = settings.voiceProfile.description,
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Text(
                        text = "Active voice: $activeVoiceLabel",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasBritishVoice) ZenoColors.StatusLocal else ZenoColors.StatusWarning
                    )

                    if (britishVoices.isNotEmpty()) {
                        Text(
                            text = "BRITISH VOICES ON DEVICE",
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenoColors.TextMuted
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = settings.preferredTtsVoiceName.isBlank(),
                                onClick = { scope.launch { container.preferences.setPreferredTtsVoiceName("") } },
                                label = { Text("Auto (Best UK Male)") },
                                colors = settingChipColors()
                            )
                            britishVoices.forEach { voice ->
                                FilterChip(
                                    selected = settings.preferredTtsVoiceName == voice.name,
                                    onClick = { scope.launch { container.preferences.setPreferredTtsVoiceName(voice.name) } },
                                    label = { Text(voice.displayLabel) },
                                    colors = settingChipColors()
                                )
                            }
                        }
                    }

                    // Pitch tuning
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Pitch (Depth)", style = MaterialTheme.typography.titleSmall, color = ZenoColors.TextPrimary)
                            Text(
                                String.format(java.util.Locale.US, "%.2fx", settings.voicePitch),
                                style = MaterialTheme.typography.labelSmall,
                                color = ZenoColors.AccentCyan
                            )
                        }
                        Slider(
                            value = settings.voicePitch,
                            onValueChange = { value -> scope.launch { container.preferences.setVoicePitch(value) } },
                            valueRange = 0.60f..1.25f,
                            colors = SliderDefaults.colors(
                                thumbColor = ZenoColors.AccentCyan,
                                activeTrackColor = ZenoColors.AccentCyan,
                                inactiveTrackColor = ZenoColors.AccentIndigo
                            )
                        )
                    }

                    // Rate tuning
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Pace (Cadence)", style = MaterialTheme.typography.titleSmall, color = ZenoColors.TextPrimary)
                            Text(
                                String.format(java.util.Locale.US, "%.2fx", settings.voiceRate),
                                style = MaterialTheme.typography.labelSmall,
                                color = ZenoColors.AccentCyan
                            )
                        }
                        Slider(
                            value = settings.voiceRate,
                            onValueChange = { value -> scope.launch { container.preferences.setVoiceRate(value) } },
                            valueRange = 0.70f..1.25f,
                            colors = SliderDefaults.colors(
                                thumbColor = ZenoColors.AccentCyan,
                                activeTrackColor = ZenoColors.AccentCyan,
                                inactiveTrackColor = ZenoColors.AccentIndigo
                            )
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { container.session.previewVoice() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ZenoColors.AccentCyan,
                                contentColor = ZenoColors.BackgroundPrimary
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Preview Voice")
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    val intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
                                    context.startActivity(intent)
                                }
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("UK Voice Pack", color = ZenoColors.TextPrimary)
                        }
                    }

                    Text(
                        text = "Tip: For Google's deepest offline British voice, install English (UK) under Speech Services by Google → Voice data, then tap Preview Voice.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenoColors.TextMuted
                    )
                }
            }
        }

        // Activation & Voice
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ACTIVATION & VOICE", style = MaterialTheme.typography.labelSmall, color = ZenoColors.AccentCyan)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ActivationMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.activationMode == mode,
                                onClick = { scope.launch { container.preferences.setActivationMode(mode) } },
                                label = { Text(mode.label) },
                                colors = settingChipColors()
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PowerProfile.entries.forEach { p ->
                            FilterChip(
                                selected = settings.powerProfile == p,
                                onClick = { scope.launch { container.preferences.setPowerProfile(p) } },
                                label = { Text(p.label) },
                                colors = settingChipColors()
                            )
                        }
                    }
                    Text(
                        "Status: $wakeStatus · Phrases: \"Hey ZENO\", \"Hi ZENO\", \"ZENO\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (wakeRunning) ZenoColors.StatusLocal else ZenoColors.TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (wakeRunning) {
                                    container.wakeWord.stop()
                                } else {
                                    val micOk = hasPerm(context, Manifest.permission.RECORD_AUDIO)
                                    if (micOk) container.wakeWord.start {}
                                    else onRequestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO))
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (wakeRunning) ZenoColors.StatusDanger else ZenoColors.AccentCyan,
                                contentColor = ZenoColors.BackgroundDeep
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(if (wakeRunning) "Stop \"Hey ZENO\"" else "Start \"Hey ZENO\"")
                        }
                    }
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Wake Word Sensitivity", style = MaterialTheme.typography.titleSmall, color = ZenoColors.TextPrimary)
                            Text(
                                "${(settings.wakeWordSensitivity * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = ZenoColors.AccentCyan
                            )
                        }
                        Slider(
                            value = settings.wakeWordSensitivity,
                            onValueChange = { v -> scope.launch { container.preferences.setWakeWordSensitivity(v) } },
                            valueRange = 0.1f..0.95f,
                            colors = SliderDefaults.colors(
                                thumbColor = ZenoColors.AccentCyan,
                                activeTrackColor = ZenoColors.AccentCyan,
                                inactiveTrackColor = ZenoColors.AccentIndigo
                            )
                        )
                    }
                    OutlinedTextField(
                        value = cityDraft,
                        onValueChange = { cityDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Default City (Weather & Briefing)", color = ZenoColors.TextMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors()
                    )
                    OutlinedButton(
                        onClick = { scope.launch { container.preferences.setDefaultCity(cityDraft) } },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Save City", color = ZenoColors.TextPrimary)
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LanguageMode.entries.forEach { lang ->
                            FilterChip(
                                selected = settings.languageMode == lang,
                                onClick = { scope.launch { container.preferences.setLanguageMode(lang) } },
                                label = { Text(lang.label) },
                                colors = settingChipColors()
                            )
                        }
                    }

                    Text(
                        text = if (hasOfflineMl) "Offline Malayalam TTS voice pack detected."
                        else "Offline Malayalam TTS pack not detected (download via Android Settings → Text-to-speech).",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasOfflineMl) ZenoColors.StatusLocal else ZenoColors.StatusWarning
                    )

                    SettingSwitchRow(
                        title = "Speak voice replies",
                        subtitle = "Read responses aloud after voice commands",
                        checked = settings.speakReplies,
                        onChange = { scope.launch { container.preferences.setSpeakReplies(it) } }
                    )
                    SettingSwitchRow(
                        title = "Follow-up listening",
                        subtitle = "Keep listening briefly for follow-up questions without re-triggering",
                        checked = settings.followUpListening,
                        onChange = { scope.launch { container.preferences.setFollowUpListening(it) } }
                    )
                    SettingSwitchRow(
                        title = "Redact OTPs & cards before Cloud AI",
                        subtitle = "Mask codes and card numbers before sending to Gemini",
                        checked = settings.privacyRedactCloud,
                        onChange = { scope.launch { container.preferences.setPrivacyRedactCloud(it) } }
                    )
                }
            }
        }

        // Permissions Health Center
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "PERMISSIONS HEALTH CENTER",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenoColors.AccentCyan
                    )
                    // Read refresh tick so Compose recomposes after returning from permission dialogs
                    val tick = permRefreshTick
                    val micOk = tick >= 0 && hasPerm(context, Manifest.permission.RECORD_AUDIO)
                    val contactsOk = tick >= 0 && hasPerm(context, Manifest.permission.READ_CONTACTS)
                    val callOk = tick >= 0 && hasPerm(context, Manifest.permission.CALL_PHONE)
                    val cameraOk = tick >= 0 && hasPerm(context, Manifest.permission.CAMERA)
                    val writeSettingsOk = tick >= 0 && Settings.System.canWrite(context)
                    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    val batteryUnrestricted = tick >= 0 && pm?.isIgnoringBatteryOptimizations(context.packageName) == true

                    PermissionRow("Microphone", micOk) {
                        onRequestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO))
                    }
                    PermissionRow("Contacts (for Call/SMS)", contactsOk) {
                        onRequestPermissions(arrayOf(Manifest.permission.READ_CONTACTS))
                    }
                    if (BuildConfig.ADVANCED_SERVICES_ENABLED) {
                        PermissionRow("Direct Call", callOk) {
                            onRequestPermissions(arrayOf(Manifest.permission.CALL_PHONE))
                        }
                    } else {
                        PermissionRow("Calls (Dialer mode — no permission needed)", true) {}
                    }
                    PermissionRow("Camera / Torch", cameraOk) {
                        onRequestPermissions(arrayOf(Manifest.permission.CAMERA))
                    }
                    PermissionRow("Calendar (Dashboard & Briefing)", container.calendarProvider.hasPermission()) {
                        onRequestPermissions(arrayOf(Manifest.permission.READ_CALENDAR))
                    }
                    PermissionRow("Modify System Settings (Brightness)", writeSettingsOk) {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_WRITE_SETTINGS,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    }
                    PermissionRow("Unrestricted Battery (Samsung One UI)", batteryUnrestricted) {
                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        context.startActivity(intent)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val notifOk = hasPerm(context, Manifest.permission.POST_NOTIFICATIONS)
                        PermissionRow("Notifications", notifOk) {
                            onRequestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "ADVANCED CONTROL SERVICES (PHASE 3)",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenoColors.AccentCyan
                    )
                    PermissionRow(
                        "Default Digital Assistant (Side button / Swipe)",
                        ServiceHealthUtils.isDefaultAssistant(context)
                    ) {
                        ServiceHealthUtils.openDefaultAssistantSettings(context)
                    }
                    if (BuildConfig.ADVANCED_SERVICES_ENABLED) {
                        PermissionRow(
                            "Notification Access (Read & Reply)",
                            ServiceHealthUtils.isNotificationListenerEnabled(context)
                        ) {
                            ServiceHealthUtils.openNotificationAccessSettings(context)
                        }
                        PermissionRow(
                            "Accessibility Service (Screen & System Actions)",
                            ServiceHealthUtils.isAccessibilityEnabled(context)
                        ) {
                            ServiceHealthUtils.openAccessibilitySettings(context)
                        }
                        OutlinedButton(
                            onClick = { ServiceHealthUtils.openAppInfoForRestrictedSettings(context) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "Samsung Sideload Fix: Open App Info → ⋮ → Allow restricted settings",
                                style = MaterialTheme.typography.labelSmall,
                                color = ZenoColors.StatusWarning
                            )
                        }
                        Text(
                            "On Android 13+/14+, enable 'Allow restricted settings' once in App Info before turning on Notification Access or Accessibility.",
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenoColors.TextMuted
                        )
                    } else {
                        Text(
                            "Running Standard (Play-Protect-safe) build. Voice, JARVIS voice, Hybrid AI, Assistant Power-Button Orb, Calls (dialer), Apps, Alarms & Torch are active. Install the 'advanced' APK via USB/ADB for Screen & Notification control.",
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenoColors.StatusLocal
                        )
                    }
                }
            }
        }

        // Phase 5: Offline AI Model Manager
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = ZenoColors.AccentViolet.copy(alpha = 0.4f)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "OFFLINE AI MODEL MANAGER · ${container.modelManager.totalStorageMb()} MB USED",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenoColors.AccentMagenta
                    )
                    Text(
                        "Built-in offline intelligence is active immediately (math, units, memory Q&A, greetings). Download optional GGUF / Whisper weights here for future native llama.cpp inference:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    container.modelManager.catalog.forEach { spec ->
                        val installed = spec.fileName in installedModels
                        val downloadingThis = modelDlState.activeModelId == spec.id
                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = 10.dp,
                            containerColor = ZenoColors.BackgroundElevated
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(spec.name, style = MaterialTheme.typography.titleSmall, color = ZenoColors.TextPrimary)
                                        Text("${spec.sizeLabel} · ${spec.purpose}", style = MaterialTheme.typography.labelSmall, color = ZenoColors.TextMuted)
                                    }
                                    if (installed) {
                                        OutlinedButton(
                                            onClick = { container.modelManager.delete(spec) },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                        ) {
                                            Text("Delete", style = MaterialTheme.typography.labelSmall, color = ZenoColors.StatusDanger)
                                        }
                                    } else {
                                        OutlinedButton(
                                            enabled = modelDlState.activeModelId == null,
                                            onClick = { scope.launch { container.modelManager.download(spec) } },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                if (downloadingThis) "${modelDlState.progressPercent}%" else "Download",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ZenoColors.AccentCyan
                                            )
                                        }
                                    }
                                }
                                if (downloadingThis) {
                                    LinearProgressIndicator(
                                        progress = { modelDlState.progressPercent / 100f },
                                        modifier = Modifier.fillMaxWidth(),
                                        color = ZenoColors.AccentCyan,
                                        trackColor = ZenoColors.AccentIndigo
                                    )
                                }
                            }
                        }
                    }
                    Text(modelDlState.statusMessage, style = MaterialTheme.typography.labelSmall, color = ZenoColors.TextSecondary)
                }
            }
        }

        // App Updates (OTA)
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = ZenoColors.AccentCyan.copy(alpha = 0.35f)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = ZenoColors.AccentCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "APP UPDATES · v${container.updateManager.currentVersionName} (code ${container.updateManager.currentVersionCode} · ${container.updateManager.currentChannel})",
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenoColors.AccentCyan
                        )
                    }

                    OutlinedTextField(
                        value = updateUrlDraft,
                        onValueChange = { updateUrlDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Update Feed URL (version.json)", color = ZenoColors.TextMuted) },
                        placeholder = { Text("http://192.168.1.10:8088/version.json", color = ZenoColors.TextMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = fieldColors()
                    )

                    SettingSwitchRow(
                        title = "Auto-check for updates on launch",
                        subtitle = "Shows a banner on Home when a newer build is published",
                        checked = settings.autoCheckUpdates,
                        onChange = { scope.launch { container.preferences.setAutoCheckUpdates(it) } }
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    container.preferences.setUpdateManifestUrl(updateUrlDraft)
                                    container.updateManager.checkForUpdate(updateUrlDraft)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ZenoColors.AccentCyan,
                                contentColor = ZenoColors.BackgroundPrimary
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Check Updates")
                        }
                    }

                    when (val st = updateState) {
                        UpdateUiState.Idle -> Unit
                        UpdateUiState.Checking -> Text("Checking for updates…", style = MaterialTheme.typography.bodyMedium)
                        is UpdateUiState.UpToDate -> Text(
                            "ZENO is up to date (${st.currentVersion}).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ZenoColors.StatusLocal
                        )
                        is UpdateUiState.Available -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Update available: v${st.manifest.versionName} (code ${st.manifest.versionCode})",
                                style = MaterialTheme.typography.titleSmall,
                                color = ZenoColors.StatusLocal
                            )
                            if (st.manifest.releaseNotes.isNotBlank()) {
                                Text(st.manifest.releaseNotes, style = MaterialTheme.typography.bodyMedium)
                            }
                            Button(
                                onClick = { scope.launch { container.updateManager.downloadAndInstall(st.manifest) } },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ZenoColors.StatusLocal,
                                    contentColor = ZenoColors.BackgroundPrimary
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(if (BuildConfig.ADVANCED_SERVICES_ENABLED) "Download & Install" else "Download Update")
                            }
                        }
                        is UpdateUiState.Downloading -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Downloading v${st.manifest.versionName}… ${st.progressPercent}%", style = MaterialTheme.typography.bodyMedium)
                            LinearProgressIndicator(
                                progress = { st.progressPercent / 100f },
                                modifier = Modifier.fillMaxWidth(),
                                color = ZenoColors.AccentCyan,
                                trackColor = ZenoColors.AccentIndigo
                            )
                        }
                        is UpdateUiState.ReadyToInstall -> Button(
                            onClick = { container.updateManager.launchInstaller(st.apkFile) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ZenoColors.StatusLocal,
                                contentColor = ZenoColors.BackgroundPrimary
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Install v${st.manifest.versionName}")
                        }
                        is UpdateUiState.Error -> Text(
                            st.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ZenoColors.StatusWarning
                        )
                    }

                    Text(
                        "Tip: Run D:\\ZENO\\scripts\\serve-update.ps1 on your PC (or host version.json on GitHub) to push updates straight to your phone.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenoColors.TextMuted
                    )
                }
            }
        }

        // Samsung One UI Hardening Wizard
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "SAMSUNG ONE UI SETUP WIZARD",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenoColors.AccentCyan
                    )
                    Text(
                        "Quick shortcuts to keep ZENO responsive on Samsung phones:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { ServiceHealthUtils.openDefaultAssistantSettings(context) },
                            shape = RoundedCornerShape(10.dp)
                        ) { Text("Default Assistant", style = MaterialTheme.typography.labelSmall, color = ZenoColors.TextPrimary) }
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) { Text("Unrestricted Battery", style = MaterialTheme.typography.labelSmall, color = ZenoColors.TextPrimary) }
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) }
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) { Text("Side Button Settings", style = MaterialTheme.typography.labelSmall, color = ZenoColors.TextPrimary) }
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) { Text("TTS Voice Packs", style = MaterialTheme.typography.labelSmall, color = ZenoColors.TextPrimary) }
                    }
                    Text(
                        "Tip: On One UI go to Advanced features → Side button → Press and hold → Digital assistant, and add ZENO to Never auto sleeping apps.",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenoColors.TextMuted
                    )
                }
            }
        }

        // Sensitive App Denylist editor
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("SENSITIVE APP DENYLIST", style = MaterialTheme.typography.labelSmall, color = ZenoColors.AccentCyan)
                    Text(
                        "NotificationListener & AccessibilityService automatically block and ignore these apps:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    settings.denylistedPackages.sorted().forEach { pkg ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                pkg,
                                style = MaterialTheme.typography.labelSmall,
                                color = ZenoColors.TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { scope.launch { container.preferences.removeDenylistedPackage(pkg) } },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove",
                                    tint = ZenoColors.StatusDanger,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = denylistDraft,
                            onValueChange = { denylistDraft = it },
                            modifier = Modifier.weight(1f),
                            label = { Text("Package name (e.g. com.bank.app)", color = ZenoColors.TextMuted) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = fieldColors()
                        )
                        Button(
                            onClick = {
                                if (denylistDraft.isNotBlank()) {
                                    scope.launch { container.preferences.addDenylistedPackage(denylistDraft) }
                                    denylistDraft = ""
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ZenoColors.AccentCyan,
                                contentColor = ZenoColors.BackgroundDeep
                            ),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Add")
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(10.dp)) }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = ZenoColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ZenoColors.BackgroundPrimary,
                checkedTrackColor = ZenoColors.AccentCyan
            )
        )
    }
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    onFix: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                contentDescription = null,
                tint = if (granted) ZenoColors.StatusLocal else ZenoColors.StatusWarning,
                modifier = Modifier.size(18.dp)
            )
            Text(label, style = MaterialTheme.typography.bodyMedium, color = ZenoColors.TextPrimary)
        }
        if (!granted) {
            OutlinedButton(
                onClick = onFix,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text("Grant", style = MaterialTheme.typography.labelSmall, color = ZenoColors.AccentCyan)
            }
        } else {
            Text("OK", style = MaterialTheme.typography.labelSmall, color = ZenoColors.StatusLocal)
        }
    }
}

private fun hasPerm(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

@Composable
private fun settingChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = ZenoColors.AccentCyan.copy(alpha = 0.18f),
    selectedLabelColor = ZenoColors.AccentCyan,
    containerColor = ZenoColors.BackgroundElevated,
    labelColor = ZenoColors.TextSecondary
)

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = ZenoColors.AccentCyan,
    unfocusedBorderColor = ZenoColors.GlassBorder,
    focusedTextColor = ZenoColors.TextPrimary,
    unfocusedTextColor = ZenoColors.TextPrimary,
    focusedContainerColor = ZenoColors.BackgroundElevated,
    unfocusedContainerColor = ZenoColors.BackgroundElevated
)
