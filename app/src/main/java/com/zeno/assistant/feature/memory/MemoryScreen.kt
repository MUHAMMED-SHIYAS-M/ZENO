package com.zeno.assistant.feature.memory

import android.content.Intent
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.zeno.assistant.core.common.AppContainer
import com.zeno.assistant.core.common.MemoryCategory
import com.zeno.assistant.core.common.MemoryItem
import com.zeno.assistant.core.designsystem.GlassCard
import com.zeno.assistant.core.designsystem.ZenoColors
import kotlinx.coroutines.launch

@Composable
fun MemoryScreen(container: AppContainer) {
    val context = LocalContext.current
    val allMemories by container.database.memories.collectAsState()
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<MemoryCategory?>(null) }
    var editingMemory by remember { mutableStateOf<MemoryItem?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val filtered = allMemories.filter { item ->
        val catOk = selectedCategory == null || item.category == selectedCategory
        val qOk = query.isBlank() ||
            item.key.contains(query, ignoreCase = true) ||
            item.content.contains(query, ignoreCase = true)
        catOk && qOk
    }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = ZenoColors.AccentCyan,
                contentColor = ZenoColors.BackgroundPrimary
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add memory")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Memory", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Inspect, edit, pin, export, or delete local memories",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                IconButton(
                    onClick = {
                        val exported = allMemories.joinToString(",\n") { m ->
                            "  {\"category\":\"${m.category.name}\",\"key\":\"${m.key.replace("\"", "'")}\",\"content\":\"${m.content.replace("\"", "'")}\",\"pinned\":${m.pinned}}"
                        }
                        val payload = "[\n$exported\n]"
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"
                            putExtra(Intent.EXTRA_SUBJECT, "ZENO Memory Backup")
                            putExtra(Intent.EXTRA_TEXT, payload)
                        }
                        context.startActivity(Intent.createChooser(share, "Export ZENO Memory"))
                    }
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = "Export backup", tint = ZenoColors.AccentCyan)
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = ZenoColors.TextMuted) },
                placeholder = { Text("Search memory…", color = ZenoColors.TextMuted) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ZenoColors.AccentCyan,
                    unfocusedBorderColor = ZenoColors.GlassBorder,
                    focusedTextColor = ZenoColors.TextPrimary,
                    unfocusedTextColor = ZenoColors.TextPrimary,
                    focusedContainerColor = ZenoColors.SurfaceGlass,
                    unfocusedContainerColor = ZenoColors.SurfaceGlass
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("All") },
                    colors = chipColors()
                )
                MemoryCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                        label = { Text(cat.label) },
                        colors = chipColors()
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 84.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "No matching memories found. Say \"Remember that…\" or tap + to add one.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { item ->
                        GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.category.label.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ZenoColors.AccentCyan
                                    )
                                    Row {
                                        IconButton(
                                            onClick = {
                                                editingMemory = item
                                                showAddDialog = true
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Edit",
                                                tint = ZenoColors.AccentCyan,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                scope.launch {
                                                    container.database.upsertMemory(item.copy(pinned = !item.pinned))
                                                }
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.PushPin,
                                                contentDescription = "Pin",
                                                tint = if (item.pinned) ZenoColors.AccentCyan else ZenoColors.TextMuted,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                scope.launch { container.database.deleteMemory(item.id) }
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete",
                                                tint = ZenoColors.StatusDanger.copy(alpha = 0.85f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                                Text(item.key, style = MaterialTheme.typography.titleMedium)
                                Text(item.content, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddMemoryDialog(
            existing = editingMemory,
            onDismiss = {
                showAddDialog = false
                editingMemory = null
            },
            onSave = { cat, key, content ->
                val base = editingMemory
                scope.launch {
                    container.database.upsertMemory(
                        if (base != null) {
                            base.copy(category = cat, key = key, content = content)
                        } else {
                            MemoryItem(category = cat, key = key, content = content)
                        }
                    )
                }
                showAddDialog = false
                editingMemory = null
            }
        )
    }
}

@Composable
private fun chipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = ZenoColors.AccentCyan.copy(alpha = 0.18f),
    selectedLabelColor = ZenoColors.AccentCyan,
    containerColor = ZenoColors.SurfaceGlass,
    labelColor = ZenoColors.TextSecondary
)

@Composable
private fun AddMemoryDialog(
    existing: MemoryItem? = null,
    onDismiss: () -> Unit,
    onSave: (MemoryCategory, String, String) -> Unit
) {
    var key by remember(existing) { mutableStateOf(existing?.key.orEmpty()) }
    var content by remember(existing) { mutableStateOf(existing?.content.orEmpty()) }
    var category by remember(existing) { mutableStateOf(existing?.category ?: MemoryCategory.FACT) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ZenoColors.BackgroundElevated,
        title = { Text(if (existing != null) "Edit Memory" else "Add Memory", color = ZenoColors.TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MemoryCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label) },
                            colors = chipColors()
                        )
                    }
                }
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text("Title (e.g., Amma)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Details (e.g., phone number or note)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (key.isNotBlank() && content.isNotBlank()) onSave(category, key, content)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ZenoColors.AccentCyan,
                    contentColor = ZenoColors.BackgroundPrimary
                )
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = ZenoColors.TextSecondary)
            }
        }
    )
}
