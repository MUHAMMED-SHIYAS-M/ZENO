package com.zeno.assistant

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.zeno.assistant.core.common.AppContainer
import com.zeno.assistant.core.designsystem.ZenoBackground
import com.zeno.assistant.core.designsystem.ZenoColors
import com.zeno.assistant.core.designsystem.ZenoTheme
import com.zeno.assistant.feature.automations.AutomationsScreen
import com.zeno.assistant.feature.chat.ChatScreen
import com.zeno.assistant.feature.home.HomeScreen
import com.zeno.assistant.feature.memory.MemoryScreen
import com.zeno.assistant.feature.settings.SettingsScreen

private enum class ZenoTab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Rounded.Home),
    CHAT("chat", "Chat", Icons.Rounded.ChatBubbleOutline),
    MEMORY("memory", "Memory", Icons.Rounded.Psychology),
    AUTOMATIONS("automations", "Auto", Icons.Rounded.AutoAwesome),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ZenoApp).container

        setContent {
            ZenoTheme {
                ZenoRootScaffold(container)
            }
        }
    }
}

@Composable
private fun ZenoRootScaffold(container: AppContainer) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: ZenoTab.HOME.route
    val context = LocalContext.current

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) container.session.toggleListening()
    }

    val multiPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        container.session.refreshDeviceStatus()
    }

    val onRequestMicAndListen: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            container.session.toggleListening()
        } else {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(Unit) {
        val prefs = container.preferences.getSnapshot()
        if (prefs.autoCheckUpdates && prefs.updateManifestUrl.isNotBlank()) {
            container.updateManager.checkForUpdate(prefs.updateManifestUrl)
        }
        // Ensure scheduled daily routines stay armed
        container.database.refreshAll()
        com.zeno.assistant.core.automation.AutomationScheduler.scheduleAll(
            context,
            container.database.automations.value
        )
    }

    ZenoBackground {
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                NavigationBar(
                    containerColor = ZenoColors.BackgroundElevated.copy(alpha = 0.94f),
                    contentColor = ZenoColors.TextPrimary
                ) {
                    ZenoTab.entries.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                if (currentRoute != tab.route) {
                                    navController.navigate(tab.route) {
                                        popUpTo(ZenoTab.HOME.route) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = ZenoColors.GlowIce,
                                selectedTextColor = ZenoColors.AccentCyan,
                                unselectedIconColor = ZenoColors.TextMuted,
                                unselectedTextColor = ZenoColors.TextMuted,
                                indicatorColor = ZenoColors.AccentViolet.copy(alpha = 0.24f)
                            )
                        )
                    }
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = ZenoTab.HOME.route,
                modifier = Modifier.padding(innerPadding)
            ) {
                composable(ZenoTab.HOME.route) {
                    HomeScreen(
                        container = container,
                        onRequestMicAndListen = onRequestMicAndListen,
                        onOpenSettings = { navController.navigate(ZenoTab.SETTINGS.route) }
                    )
                }
                composable(ZenoTab.CHAT.route) {
                    ChatScreen(
                        container = container,
                        onRequestMicAndListen = onRequestMicAndListen
                    )
                }
                composable(ZenoTab.MEMORY.route) {
                    MemoryScreen(container = container)
                }
                composable(ZenoTab.AUTOMATIONS.route) {
                    AutomationsScreen(container = container)
                }
                composable(ZenoTab.SETTINGS.route) {
                    SettingsScreen(
                        container = container,
                        onRequestPermissions = { perms -> multiPermLauncher.launch(perms) }
                    )
                }
            }
        }
    }
}
