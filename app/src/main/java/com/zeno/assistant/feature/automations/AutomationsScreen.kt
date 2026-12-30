package com.zeno.assistant.feature.automations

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.zeno.assistant.core.automation.AutomationScheduler
import com.zeno.assistant.core.common.AppContainer
import com.zeno.assistant.core.common.AutomationItem
import com.zeno.assistant.core.common.AutomationStep
import com.zeno.assistant.core.designsystem.GlassCard
import com.zeno.assistant.core.designsystem.ZenoColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val presetSteps = listOf(
    AutomationStep("briefing.now", emptyMap(), "Speak briefing"),
    AutomationStep("weather.current", emptyMap(), "Check weather"),
    AutomationStep("device.status", emptyMap(), "Battery status"),
    AutomationStep("device.torch", mapOf("state" to "off"), "Torch off"),
    AutomationStep("device.volume", mapOf("percent" to "20"), "Volume 20%"),
    AutomationStep("device.brightness", mapOf("percent" to "20"), "Brightness 20%"),
    AutomationStep("notifications.read", emptyMap(), "Read notifications")
)

@Composable
fun AutomationsScreen(container: AppContainer) {
    val context = LocalContext.current
    val automations by container.database.automations.collectAsState()
    val scope = rememberCoroutineScope()
    var showCreate by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreate = true },
                containerColor = ZenoColors.AccentCyan,
                contentColor = ZenoColors.BackgroundDeep
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "New routine")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("Automations", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Multi-step routines triggered by voice phrase, daily schedule (HH:mm), or one tap",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(6.dp))
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = ZenoColors.AccentViolet.copy(alpha = 0.4f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = ZenoColors.AccentCyan,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            "Scheduled routines run via AlarmManager and automatically re-arm after phone reboot.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            items(automations, key = { it.id }) { item ->
                GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "TRIGGER · ${item.triggerType}: \"${item.triggerValue}\"",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ZenoColors.AccentCyan
                                )
                            }
                            Switch(
                                checked = item.enabled,
                                onCheckedChange = { checked ->
                                    scope.launch {
                                        val updated = item.copy(enabled = checked)
                                        container.database.saveAutomation(updated)
                                        if (checked && updated.triggerType == "SCHEDULE") {
                                            AutomationScheduler.schedule(context, updated)
                                        } else {
                                            AutomationScheduler.cancel(context, updated.id)
                                        }
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ZenoColors.BackgroundDeep,
                                    checkedTrackColor = ZenoColors.AccentCyan
                                )
                            )
                        }

                        Text(item.description, style = MaterialTheme.typography.bodyMedium)

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            item.steps.forEachIndexed { idx, step ->
                                Text(
                                    text = "${idx + 1}. ${step.label} (${step.toolName})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ZenoColors.TextSecondary
                                )
                            }
                        }

                        item.lastRunAt?.let { ts ->
                            val formatted = SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(Date(ts))
                            Text(
                                text = "Last run: $formatted · ${item.lastStatus ?: "Done"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ZenoColors.StatusLocal
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    AutomationScheduler.cancel(context, item.id)
                                    scope.launch { container.database.deleteAutomation(item.id) }
                                }
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete routine",
                                    tint = ZenoColors.TextMuted
                                )
                            }
                            Button(
                                onClick = { container.session.runAutomation(item) },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ZenoColors.AccentCyan,
                                    contentColor = ZenoColors.BackgroundDeep
                                )
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.size(4.dp))
                                Text("Run Now")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreateAutomationDialog(
            onDismiss = { showCreate = false },
            onSave = { item ->
                scope.launch {
                    val id = container.database.saveAutomation(item)
                    if (item.triggerType == "SCHEDULE") {
                        AutomationScheduler.schedule(context, item.copy(id = id))
                    }
                }
                showCreate = false
            }
        )
    }
}

@Composable
private fun CreateAutomationDialog(
    onDismiss: () -> Unit,
    onSave: (AutomationItem) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var triggerType by remember { mutableStateOf("SCHEDULE") }
    var triggerValue by remember { mutableStateOf("07:30") }
    val selected = remember { mutableStateListOf(presetSteps.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ZenoColors.BackgroundElevated,
        title = { Text("New Routine", color = ZenoColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name (e.g., Daily Brief)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("SCHEDULE", "VOICE_PHRASE", "MANUAL").forEach { t ->
                        FilterChip(
                            selected = triggerType == t,
                            onClick = {
                                triggerType = t
                                triggerValue = when (t) {
                                    "SCHEDULE" -> "07:30"
                                    "VOICE_PHRASE" -> "Run my routine"
                                    else -> "One-tap"
                                }
                            },
                            label = { Text(t.replace("_", " ").take(8)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ZenoColors.AccentCyan.copy(alpha = 0.2f),
                                selectedLabelColor = ZenoColors.AccentCyan
                            )
                        )
                    }
                }
                OutlinedTextField(
                    value = triggerValue,
                    onValueChange = { triggerValue = it },
                    label = {
                        Text(
                            if (triggerType == "SCHEDULE") "Time (24h HH:mm)"
                            else "Trigger phrase / label"
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Select steps:", style = MaterialTheme.typography.labelSmall, color = ZenoColors.TextMuted)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presetSteps.forEach { step ->
                        val active = selected.any { it.toolName == step.toolName }
                        FilterChip(
                            selected = active,
                            onClick = {
                                if (active) selected.removeAll { it.toolName == step.toolName }
                                else selected.add(step)
                            },
                            label = { Text(step.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ZenoColors.AccentViolet.copy(alpha = 0.28f),
                                selectedLabelColor = ZenoColors.GlowIce
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank() && selected.isNotEmpty()) {
                        onSave(
                            AutomationItem(
                                name = name.trim(),
                                description = "Custom routine with ${selected.size} step(s).",
                                enabled = true,
                                triggerType = triggerType,
                                triggerValue = triggerValue.trim(),
                                steps = selected.toList()
                            )
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ZenoColors.AccentCyan,
                    contentColor = ZenoColors.BackgroundDeep
                )
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ZenoColors.TextSecondary)
            }
        }
    )
}
