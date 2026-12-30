package com.zeno.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.runtime.remember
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
import com.zeno.assistant.core.designsystem.ZenoTheme
import com.zeno.assistant.core.designsystem.ZenoWebGlOrb

/**
 * Translucent bottom-of-screen AI globe overlay triggered by:
 * - Long-press Power / Side Button (when ZENO is set as Default Digital Assistant)
 * - Corner swipe gesture / Quick Settings Tile / Lock screen assist
 */
class ZenoAssistantActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as ZenoApp).container
        val autoListen = intent?.getBooleanExtra(EXTRA_AUTO_LISTEN, true) ?: true

        setContent {
            ZenoTheme {
                val orbState by container.session.orbState.collectAsState()
                val audioLevel by container.session.audioLevel.collectAsState()
                val transcript by container.session.liveTranscript.collectAsState()
                val lastResponse by container.session.lastResponse.collectAsState()
                val pending by container.session.pendingConfirmation.collectAsState()

                LaunchedEffect(Unit) {
                    if (autoListen && ContextCompat.checkSelfPermission(
                            this@ZenoAssistantActivity,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                    ) {
                        container.session.startListening()
                    }
                }

                val stateLabel = when (orbState) {
                    ZenoOrbState.LISTENING -> "LISTENING"
                    ZenoOrbState.THINKING -> "THINKING"
                    ZenoOrbState.EXECUTING -> "EXECUTING"
                    ZenoOrbState.SPEAKING -> "SPEAKING"
                    ZenoOrbState.OFFLINE -> "OFFLINE · LOCAL"
                    ZenoOrbState.ERROR -> "TAP GLOBE TO RETRY"
                    else -> "ZENO READY"
                }

                val stateColor = when (orbState) {
                    ZenoOrbState.LISTENING -> ZenoColors.AccentCyan
                    ZenoOrbState.SPEAKING -> ZenoColors.StatusLocal
                    ZenoOrbState.THINKING, ZenoOrbState.EXECUTING -> ZenoColors.StatusCloud
                    ZenoOrbState.ERROR -> ZenoColors.StatusDanger
                    else -> ZenoColors.AccentCyan
                }

                // Bottom-anchored luminous fade keeping the user's current app visible above
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.42f to Color(0x55000000),
                                0.72f to Color(0xCC020612),
                                1.0f to Color(0xF5000000)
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
                                borderColor = stateColor.copy(alpha = 0.4f),
                                containerColor = Color(0xC0081226),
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
                                            color = ZenoColors.AccentCyan,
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
                            Spacer(modifier = Modifier.height(6.dp))
                        }

                        StatusPill(label = stateLabel, dotColor = stateColor)

                        // Floating 3D WebGL neural AI globe anchored at bottom center
                        ZenoWebGlOrb(
                            state = orbState,
                            audioLevel = audioLevel,
                            onClick = { container.session.toggleListening() },
                            size = 240.dp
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
                            TextButton(onClick = { finish() }) {
                                Text("Dismiss", color = ZenoColors.TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_AUTO_LISTEN = "extra_auto_listen"
    }
}
