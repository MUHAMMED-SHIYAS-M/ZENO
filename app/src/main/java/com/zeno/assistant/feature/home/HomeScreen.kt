package com.zeno.assistant.feature.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import com.zeno.assistant.R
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeno.assistant.BuildConfig
import com.zeno.assistant.core.common.ActionStatus
import com.zeno.assistant.core.common.AppContainer
import com.zeno.assistant.core.common.ZenoOrbState
import com.zeno.assistant.core.dashboard.NewsHeadline
import com.zeno.assistant.core.dashboard.WeatherSnapshot
import com.zeno.assistant.core.designsystem.AiTierBadge
import com.zeno.assistant.core.designsystem.ConfirmationCard
import com.zeno.assistant.core.designsystem.GlassCard
import com.zeno.assistant.core.designsystem.StatusPill
import com.zeno.assistant.core.designsystem.ZenoColors
import com.zeno.assistant.core.designsystem.ZenoPlasmaOrb
import com.zeno.assistant.core.update.UpdateUiState
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val quickCommands = if (BuildConfig.ADVANCED_SERVICES_ENABLED) {
    listOf(
        "Briefing",
        "Weather",
        "News",
        "Read notifications",
        "Battery status",
        "Torch on",
        "Quick settings"
    )
} else {
    listOf(
        "Briefing",
        "Weather",
        "News",
        "Battery status",
        "Torch on",
        "Volume 50%"
    )
}

@Composable
fun HomeScreen(
    container: AppContainer,
    onRequestMicAndListen: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val orbState by container.session.orbState.collectAsState()
    val audioLevel by container.session.audioLevel.collectAsState()
    val transcript by container.session.liveTranscript.collectAsState()
    val lastResponse by container.session.lastResponse.collectAsState()
    val lastTier by container.session.lastTier.collectAsState()
    val snapshot by container.session.deviceSnapshot.collectAsState()
    val pending by container.session.pendingConfirmation.collectAsState()
    val settings by container.preferences.settingsFlow.collectAsState(initial = null)
    val logs by container.database.activityLogs.collectAsState()
    val memories by container.database.memories.collectAsState()
    val updateState by container.updateManager.state.collectAsState()
    val scope = rememberCoroutineScope()
    var weather by remember { mutableStateOf<WeatherSnapshot?>(null) }
    var headlines by remember { mutableStateOf<List<NewsHeadline>>(emptyList()) }
    val nextEvent = remember(settings?.defaultCity, snapshot.batteryPercent) {
        container.calendarProvider.nextEvents(limit = 1).firstOrNull()
    }

    LaunchedEffect(snapshot.isOnline, settings?.defaultCity) {
        if (snapshot.isOnline) {
            val city = settings?.defaultCity ?: "Kochi"
            weather = container.weatherProvider.fetch(city).getOrNull()
            headlines = container.newsProvider.fetchHeadlines(limit = 3).getOrDefault(emptyList())
        }
    }

    val onlineDot = if (snapshot.isOnline) ZenoColors.StatusCloud else ZenoColors.StatusLocal
    val modeLabel = when {
        !snapshot.isOnline -> "OFFLINE · LOCAL"
        settings?.hasGeminiKey == true -> "HYBRID · READY"
        else -> "LOCAL · ADD KEY"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.zeno_logo_mark),
                        contentDescription = "ZENO Logo",
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .border(1.dp, ZenoColors.BrandBorderGradient, CircleShape)
                    )
                    Column {
                        Text(
                            text = "ZENO",
                            style = MaterialTheme.typography.displaySmall,
                            color = ZenoColors.TextPrimary
                        )
                        Text(
                            text = settings?.languageMode?.label ?: "Auto (EN/ML)",
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenoColors.AccentMagenta
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        label = modeLabel,
                        dotColor = onlineDot,
                        onClick = onOpenSettings
                    )
                    IconButton(onClick = { container.session.refreshDeviceStatus() }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh status",
                            tint = ZenoColors.TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Update Available banner (when a newer build is published)
        when (val st = updateState) {
            is UpdateUiState.Available -> item {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = ZenoColors.StatusLocal.copy(alpha = 0.65f),
                    contentPadding = 12.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = ZenoColors.StatusLocal,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Update available · v${st.manifest.versionName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = ZenoColors.TextPrimary
                            )
                            Text(
                                st.manifest.releaseNotes.lineSequence().firstOrNull().orEmpty()
                                    .ifBlank { "Tap to download the latest ZENO build." },
                                style = MaterialTheme.typography.labelSmall,
                                color = ZenoColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = { scope.launch { container.updateManager.downloadAndInstall(st.manifest) } },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ZenoColors.StatusLocal,
                                contentColor = ZenoColors.BackgroundPrimary
                            )
                        ) {
                            Text("Update", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            is UpdateUiState.Downloading -> item {
                GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Downloading ZENO v${st.manifest.versionName}… ${st.progressPercent}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = ZenoColors.AccentCyan
                        )
                        LinearProgressIndicator(
                            progress = { st.progressPercent / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = ZenoColors.AccentCyan,
                            trackColor = ZenoColors.AccentIndigo
                        )
                    }
                }
            }
            is UpdateUiState.ReadyToInstall -> item {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = ZenoColors.StatusLocal,
                    contentPadding = 12.dp,
                    onClick = { container.updateManager.launchInstaller(st.apkFile) }
                ) {
                    Text(
                        "Tap to install ZENO v${st.manifest.versionName}",
                        style = MaterialTheme.typography.titleSmall,
                        color = ZenoColors.StatusLocal
                    )
                }
            }
            else -> Unit
        }

        // Hero Voice Orb
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ZenoPlasmaOrb(
                    state = orbState,
                    audioLevel = audioLevel,
                    onClick = onRequestMicAndListen,
                    size = 264.dp
                )
                Text(
                    text = when (orbState) {
                        ZenoOrbState.LISTENING -> "Listening… tap globe to stop"
                        ZenoOrbState.THINKING -> "Thinking…"
                        ZenoOrbState.EXECUTING -> "Executing action…"
                        ZenoOrbState.SPEAKING -> "Speaking…"
                        ZenoOrbState.OFFLINE -> "Offline · Local commands ready"
                        ZenoOrbState.ERROR -> "Tap globe to retry"
                        else -> "Tap globe to speak"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = ZenoColors.TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                if (transcript.isNotBlank()) {
                    Text(
                        text = "“$transcript”",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ZenoColors.AccentCyan,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = 14.dp,
                    borderColor = ZenoColors.GlassBorder
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "LATEST RESPONSE",
                                style = MaterialTheme.typography.labelSmall,
                                color = ZenoColors.TextMuted
                            )
                            AiTierBadge(lastTier)
                        }
                        Text(
                            text = lastResponse,
                            style = MaterialTheme.typography.bodyLarge,
                            color = ZenoColors.TextPrimary,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Pending confirmation card
        pending?.let { confirmation ->
            item {
                ConfirmationCard(
                    confirmation = confirmation,
                    onConfirm = { container.session.confirmPendingAction() },
                    onCancel = { container.session.cancelPendingAction() }
                )
            }
        }

        // Quick command chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickCommands.forEach { cmd ->
                    GlassCard(
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = 10.dp,
                        borderColor = ZenoColors.AccentCyan.copy(alpha = 0.25f),
                        onClick = { container.session.submitCommand(cmd, fromVoice = false) }
                    ) {
                        Text(
                            text = cmd,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ZenoColors.TextPrimary
                        )
                    }
                }
            }
        }

        // Personal Dashboard Grid
        item {
            Text(
                text = "PERSONAL DASHBOARD",
                style = MaterialTheme.typography.labelSmall,
                color = ZenoColors.TextMuted,
                modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    title = "Battery",
                    value = "${snapshot.batteryPercent}%",
                    subtitle = if (snapshot.isCharging) "Charging" else "On battery",
                    icon = if (snapshot.isCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                    accent = if (snapshot.batteryPercent <= 20) ZenoColors.StatusWarning else ZenoColors.StatusLocal,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    title = "Network",
                    value = snapshot.networkLabel,
                    subtitle = if (snapshot.isOnline) "Cloud ready" else "Local only",
                    icon = if (snapshot.isOnline) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                    accent = if (snapshot.isOnline) ZenoColors.StatusCloud else ZenoColors.AccentBlueMuted,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    title = "Storage Free",
                    value = "${snapshot.freeStorageGb} GB",
                    subtitle = "of ${snapshot.totalStorageGb} GB",
                    icon = Icons.Rounded.Storage,
                    accent = ZenoColors.AccentCyan,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    title = "Memory",
                    value = "${memories.size} items",
                    subtitle = if (snapshot.torchOn) "Torch ON" else "Torch OFF",
                    icon = if (snapshot.torchOn) Icons.Rounded.FlashlightOn else Icons.Rounded.Memory,
                    accent = if (snapshot.torchOn) ZenoColors.StatusWarning else ZenoColors.AccentBlueMuted,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    title = "Weather",
                    value = weather?.let { "${it.temperatureC}°C" } ?: "—",
                    subtitle = weather?.let { "${it.city} · ${it.condition}" }
                        ?: if (snapshot.isOnline) "Tap Weather chip" else "Offline",
                    icon = Icons.Rounded.Cloud,
                    accent = ZenoColors.AccentCyan,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    title = "Next Event",
                    value = nextEvent?.title?.take(16) ?: "Clear",
                    subtitle = nextEvent?.displayTime
                        ?: if (container.calendarProvider.hasPermission()) "No events in 48h" else "Grant Calendar in Settings",
                    icon = Icons.Rounded.CalendarMonth,
                    accent = ZenoColors.AccentViolet,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AI USAGE", style = MaterialTheme.typography.labelSmall, color = ZenoColors.TextMuted)
                    Text(
                        text = "T0: ${settings?.usageTier0Count ?: 0}  ·  T1: ${settings?.usageTier1Count ?: 0}  ·  T2: ${settings?.usageTier2Count ?: 0}",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZenoColors.AccentCyan
                    )
                }
            }
            if (headlines.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = 12.dp,
                    onClick = { container.session.submitCommand("news", fromVoice = false) }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("TOP HEADLINES", style = MaterialTheme.typography.labelSmall, color = ZenoColors.AccentMagenta)
                        headlines.take(3).forEach { h ->
                            Text(
                                text = "• ${h.title}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ZenoColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Recent Activity
        item {
            Text(
                text = "RECENT ACTIVITY",
                style = MaterialTheme.typography.labelSmall,
                color = ZenoColors.TextMuted,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        if (logs.isEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No actions executed yet. Try tapping a quick chip above or speaking to ZENO.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ZenoColors.TextSecondary
                    )
                }
            }
        } else {
            items(logs.take(5), key = { it.id }) { log ->
                val statusColor = when (log.status) {
                    ActionStatus.SUCCESS -> ZenoColors.StatusLocal
                    ActionStatus.PENDING_CONFIRMATION -> ZenoColors.StatusWarning
                    ActionStatus.CANCELLED -> ZenoColors.AccentBlueMuted
                    else -> ZenoColors.StatusDanger
                }
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = 12.dp,
                    borderColor = ZenoColors.GlassBorder.copy(alpha = 0.55f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = log.actionName,
                                style = MaterialTheme.typography.titleSmall,
                                color = ZenoColors.TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = log.summary,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(log.timestamp)),
                                style = MaterialTheme.typography.labelSmall,
                                color = ZenoColors.TextMuted
                            )
                            Text(
                                text = log.status.name.take(7),
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(10.dp)) }
    }
}

@Composable
private fun MetricTile(
    title: String,
    value: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    GlassCard(modifier = modifier, contentPadding = 14.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = title.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = ZenoColors.TextMuted
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = ZenoColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = ZenoColors.TextSecondary
            )
        }
    }
}
