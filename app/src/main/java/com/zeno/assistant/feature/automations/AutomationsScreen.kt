package com.zeno.assistant.feature.automations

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zeno.assistant.core.common.AppContainer
import com.zeno.assistant.core.designsystem.GlassCard
import com.zeno.assistant.core.designsystem.ZenoColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AutomationsScreen(container: AppContainer) {
    val automations by container.database.automations.collectAsState()
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Automations", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Multi-step routines triggered by voice phrase or one tap",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(modifier = Modifier.height(6.dp))
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = ZenoColors.AccentCyan.copy(alpha = 0.25f)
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
                        "Scheduled triggers (WorkManager/AlarmManager) and Bluetooth/notification rules plug into this same engine in Phase 6.",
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
                                    container.database.saveAutomation(item.copy(enabled = checked))
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ZenoColors.BackgroundPrimary,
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
                            onClick = { scope.launch { container.database.deleteAutomation(item.id) } }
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
                                contentColor = ZenoColors.BackgroundPrimary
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
