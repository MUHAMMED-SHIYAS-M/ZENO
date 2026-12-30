package com.zeno.assistant.feature.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.zeno.assistant.core.common.AppContainer
import com.zeno.assistant.core.common.LanguageMode
import com.zeno.assistant.core.common.MessageRole
import com.zeno.assistant.core.common.ZenoOrbState
import com.zeno.assistant.core.designsystem.AiTierBadge
import com.zeno.assistant.core.designsystem.ConfirmationCard
import com.zeno.assistant.core.designsystem.GlassCard
import com.zeno.assistant.core.designsystem.StatusPill
import com.zeno.assistant.core.designsystem.ZenoColors
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    container: AppContainer,
    onRequestMicAndListen: () -> Unit
) {
    val context = LocalContext.current
    val messages by container.database.messages.collectAsState()
    val pending by container.session.pendingConfirmation.collectAsState()
    val orbState by container.session.orbState.collectAsState()
    val settings by container.preferences.settingsFlow.collectAsState(initial = null)
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val snippet = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                    reader.readText().take(6000)
                }.orEmpty()
            }.getOrDefault("")
            if (snippet.isNotBlank()) {
                container.session.submitCommand(
                    "Summarize this document concisely:\n\n$snippet",
                    fromVoice = false
                )
            }
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val isListening = orbState == ZenoOrbState.LISTENING

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Chat", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Voice & typed conversation with tool execution",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(
                    label = settings?.languageMode?.label?.take(4)?.uppercase() ?: "AUTO",
                    dotColor = ZenoColors.AccentCyan,
                    onClick = {
                        val current = settings?.languageMode ?: LanguageMode.AUTO
                        val next = when (current) {
                            LanguageMode.AUTO -> LanguageMode.EN_IN
                            LanguageMode.EN_IN -> LanguageMode.ML_IN
                            LanguageMode.ML_IN -> LanguageMode.AUTO
                        }
                        scope.launch { container.preferences.setLanguageMode(next) }
                    }
                )
                IconButton(
                    onClick = {
                        docPickerLauncher.launch(arrayOf("text/*", "application/json", "application/xml"))
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AttachFile,
                        contentDescription = "Summarize document",
                        tint = ZenoColors.AccentCyan
                    )
                }
                IconButton(onClick = { scope.launch { container.database.clearMessages() } }) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Clear chat",
                        tint = ZenoColors.TextSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 6.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Ask ZENO anything", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Try:\n• \"Torch on aakku\"\n• \"Set alarm for 6:30 AM\"\n• \"Remember that my bike service is on Sunday\"\n• \"Call Amma\" (asks confirmation first)",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            } else {
                items(messages, key = { it.id }) { msg ->
                    val isUser = msg.role == MessageRole.USER
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                    ) {
                        GlassCard(
                            modifier = Modifier.widthIn(max = 310.dp),
                            shape = RoundedCornerShape(
                                topStart = 18.dp,
                                topEnd = 18.dp,
                                bottomStart = if (isUser) 18.dp else 4.dp,
                                bottomEnd = if (isUser) 4.dp else 18.dp
                            ),
                            containerColor = if (isUser) ZenoColors.AccentIndigo.copy(alpha = 0.85f) else ZenoColors.SurfaceGlass,
                            borderColor = if (isUser) ZenoColors.AccentCyan.copy(alpha = 0.45f) else ZenoColors.GlassBorder,
                            contentPadding = 12.dp
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                if (!isUser) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        AiTierBadge(msg.aiTier)
                                        msg.toolSummary?.let {
                                            Text(
                                                text = it,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ZenoColors.AccentCyan
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = ZenoColors.TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            pending?.let { confirmation ->
                item {
                    ConfirmationCard(
                        confirmation = confirmation,
                        onConfirm = { container.session.confirmPendingAction() },
                        onCancel = { container.session.cancelPendingAction() }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Ask ZENO or run a command…", color = ZenoColors.TextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ZenoColors.AccentCyan,
                    unfocusedBorderColor = ZenoColors.GlassBorder,
                    focusedTextColor = ZenoColors.TextPrimary,
                    unfocusedTextColor = ZenoColors.TextPrimary,
                    focusedContainerColor = ZenoColors.SurfaceGlass,
                    unfocusedContainerColor = ZenoColors.SurfaceGlass
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (inputText.isNotBlank()) {
                            container.session.submitCommand(inputText, fromVoice = false)
                            inputText = ""
                        }
                    }
                )
            )

            FloatingActionButton(
                onClick = {
                    if (inputText.isNotBlank()) {
                        container.session.submitCommand(inputText, fromVoice = false)
                        inputText = ""
                    } else {
                        onRequestMicAndListen()
                    }
                },
                shape = CircleShape,
                containerColor = if (isListening) ZenoColors.StatusDanger else ZenoColors.AccentCyan,
                contentColor = ZenoColors.BackgroundPrimary,
                modifier = Modifier.size(50.dp)
            ) {
                Icon(
                    imageVector = when {
                        inputText.isNotBlank() -> Icons.AutoMirrored.Rounded.Send
                        isListening -> Icons.Rounded.Stop
                        else -> Icons.Rounded.Mic
                    },
                    contentDescription = "Send or speak"
                )
            }
        }
    }
}
