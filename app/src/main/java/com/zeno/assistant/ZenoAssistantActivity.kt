package com.zeno.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.zeno.assistant.core.common.ZenoOrbState
import com.zeno.assistant.core.designsystem.ConfirmationCard
import com.zeno.assistant.core.designsystem.GlassCard
import com.zeno.assistant.core.designsystem.StatusPill
import com.zeno.assistant.core.designsystem.ZenoColors
import com.zeno.assistant.core.designsystem.ZenoPlasmaOrb
import com.zeno.assistant.core.designsystem.ZenoTheme
import kotlinx.coroutines.delay

/**
 * Translucent bottom-of-screen AI globe overlay triggered by:
 * - Long-press Power / Side Button (when ZENO is set as Default Digital Assistant)
 * - Corner swipe gesture / Quick Settings Tile / "Hey ZENO" wake word
 *
 * Uses native Compose ZenoNeuralOrb (always visible on frame 1 over translucent windows)
 * and waits for real window focus before engaging the microphone so Android never blocks capture.
 */
class ZenoAssistantActivity : ComponentActivity() {
    private var hasWindowFocusState = mutableStateOf(false)
    private var autoListenPending = false
    private var initialCommandPending: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as ZenoApp).container
        initialCommandPending = intent?.getStringExtra(EXTRA_INITIAL_COMMAND)?.takeIf { it.isNotBlank() }
        autoListenPending = (intent?.getBooleanExtra(EXTRA_AUTO_LISTEN, true) ?: true) &&
            initialCommandPending == null

        setContent {
            ZenoTheme {
                val orbState by container.session.orbState.collectAsState()
                val audioLevel by container.session.audioLevel.collectAsState()
                val transcript by container.session.liveTranscript.collectAsState()
                val lastResponse by container.session.lastResponse.collectAsState()
                val pending by container.session.pendingConfirmation.collectAsState()
                val hasFocus by remember { hasWindowFocusState }
                var autoStarted by remember { mutableStateOf(false) }

                val micPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) {
                        container.session.startListening()
                    }
                }

                // Fallback Android system voice picker (guarantees voice works on every Samsung ROM)
                val systemVoiceLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) { result ->
                    val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                    val text = matches?.firstOrNull()?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        container.session.submitCommand(text, fromVoice = true)
                    }
                }

                // Execute inline wake-word command OR wait for window focus before starting mic
                LaunchedEffect(hasFocus, initialCommandPending) {
                    val cmd = initialCommandPending
                    if (!cmd.isNullOrBlank()) {
                        initialCommandPending = null
                        container.session.submitCommand(cmd, fromVoice = true)
                        return@LaunchedEffect
                    }
                    if (hasFocus && autoListenPending && !autoStarted) {
                        autoStarted = true
                        autoListenPending = false
                        // Give Android audio HAL time to finish releasing WakeWord's AudioRecord
                        com.zeno.assistant.core.voice.WakeWordForegroundService.setAssistantListening(true)
                        delay(350)
                        val granted = ContextCompat.checkSelfPermission(
                            this@ZenoAssistantActivity,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            container.session.startListening()
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                }

                val stateLabel = when (orbState) {
                    ZenoOrbState.LISTENING -> "LISTENING…"
                    ZenoOrbState.THINKING -> "THINKING…"
                    ZenoOrbState.EXECUTING -> "EXECUTING…"
                    ZenoOrbState.SPEAKING -> "SPEAKING…"
                    ZenoOrbState.OFFLINE -> "OFFLINE · LOCAL"
                    ZenoOrbState.ERROR -> "TAP ORB TO RETRY"
                    else -> "ZENO READY"
                }

                val stateColor = when (orbState) {
                    ZenoOrbState.LISTENING -> ZenoColors.AccentCyan
                    ZenoOrbState.SPEAKING -> ZenoColors.StatusLocal
                    ZenoOrbState.THINKING, ZenoOrbState.EXECUTING -> ZenoColors.AccentViolet
                    ZenoOrbState.ERROR -> ZenoColors.StatusDanger
                    else -> ZenoColors.AccentCyan
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.36f to Color(0x55000000),
                                0.68f to Color(0xD8030510),
                                1.0f to Color(0xFA000000)
                            )
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { finish() }
                        ),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 20.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        pending?.let { confirmation ->
                            ConfirmationCard(
                                confirmation = confirmation,
                                onConfirm = { container.session.confirmPendingAction() },
                                onCancel = { container.session.cancelPendingAction() }
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                        }

                        if (transcript.isNotBlank() || lastResponse.isNotBlank()) {
                            GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(22.dp),
                                borderColor = stateColor.copy(alpha = 0.45f),
                                containerColor = Color(0xCC080C1E),
                                contentPadding = 14.dp
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (transcript.isNotBlank()) {
                                        Text(
                                            text = "“$transcript”",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = ZenoColors.GlowIce,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                    Text(
                                        text = lastResponse,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = ZenoColors.TextPrimary,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        StatusPill(label = stateLabel, dotColor = stateColor)

                        Spacer(modifier = Modifier.height(4.dp))

                        // Exact Stitch Holographic Glass-Plasma AI Orb (GLES2 TextureView + fallback)
                        ZenoPlasmaOrb(
                            state = orbState,
                            audioLevel = audioLevel,
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    this@ZenoAssistantActivity,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    container.session.toggleListening()
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            size = 264.dp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(onClick = {
                                startActivity(Intent(this@ZenoAssistantActivity, MainActivity::class.java))
                                finish()
                            }) {
                                Text("Open ZENO", color = ZenoColors.AccentCyan)
                            }
                            TextButton(onClick = {
                                val voiceIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to ZENO")
                                }
                                runCatching { systemVoiceLauncher.launch(voiceIntent) }
                            }) {
                                Text("System Mic", color = ZenoColors.AccentMagenta)
                            }
                            TextButton(onClick = { finish() }) {
                                Text("Dismiss", color = ZenoColors.TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        initialCommandPending = intent.getStringExtra(EXTRA_INITIAL_COMMAND)?.takeIf { it.isNotBlank() }
        autoListenPending = intent.getBooleanExtra(EXTRA_AUTO_LISTEN, true) && initialCommandPending == null
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        hasWindowFocusState.value = hasFocus
    }

    override fun onDestroy() {
        (application as? ZenoApp)?.container?.stt?.stopListening()
        com.zeno.assistant.core.voice.WakeWordForegroundService.setAssistantListening(false)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_AUTO_LISTEN = "extra_auto_listen"
        const val EXTRA_INITIAL_COMMAND = "extra_initial_command"
    }
}
