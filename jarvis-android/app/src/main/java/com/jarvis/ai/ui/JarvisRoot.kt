package com.jarvis.ai.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.jarvis.ai.AppContainer
import com.jarvis.ai.ui.components.HudBackground
import com.jarvis.ai.ui.screens.AutomationScreen
import com.jarvis.ai.ui.screens.BrainSettingsScreen
import com.jarvis.ai.ui.screens.ConversationScreen
import com.jarvis.ai.ui.screens.DashboardScreen
import com.jarvis.ai.ui.screens.MemoryScreen
import com.jarvis.ai.ui.screens.PermissionsScreen
import com.jarvis.ai.ui.screens.PrivacyScreen
import com.jarvis.ai.ui.screens.ScreenAssistantScreen
import com.jarvis.ai.ui.screens.VoiceSettingsScreen
import com.jarvis.ai.ui.theme.Hud
import kotlinx.coroutines.launch

val LocalContainer = compositionLocalOf<AppContainer> { error("No AppContainer") }

enum class Route(val title: String, val icon: ImageVector) {
    DASHBOARD("Main Dashboard", Icons.Filled.Hub),
    CONVERSATION("AI Conversation", Icons.AutoMirrored.Filled.Chat),
    AUTOMATION("Automation Center", Icons.Filled.AutoAwesome),
    SCREEN("Screen Assistant", Icons.Filled.Screenshot),
    MEMORY("Memory Center", Icons.Filled.Memory),
    BRAIN("AI Brain Settings", Icons.Filled.SmartToy),
    VOICE("Voice Settings", Icons.Filled.RecordVoiceOver),
    PERMISSIONS("Permissions", Icons.Filled.Security),
    PRIVACY("Privacy Center", Icons.Filled.PrivacyTip),
}

/** Increments on every resume so screens re-read permission state after visiting Settings. */
@Composable
fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    return tick
}

@Composable
fun rememberPermissionRequester(onResult: (Map<String, Boolean>) -> Unit = {}) =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions(), onResult)

@Composable
fun JarvisRoot(container: AppContainer) {
    androidx.compose.runtime.CompositionLocalProvider(LocalContainer provides container) {
        val nav = rememberNavController()
        val drawer = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()
        val current by nav.currentBackStackEntryAsState()
        val openDrawer: () -> Unit = { scope.launch { drawer.open() } }
        val go: (Route) -> Unit = { r ->
            nav.navigate(r.name) {
                popUpTo(Route.DASHBOARD.name) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }

        ModalNavigationDrawer(
            drawerState = drawer,
            drawerContent = {
                ModalDrawerSheet(drawerContainerColor = Hud.BgDeep, drawerContentColor = Hud.Text) {
                    Column(Modifier.statusBarsPadding().padding(20.dp)) {
                        Text("J.A.R.V.I.S", style = MaterialTheme.typography.headlineMedium, color = Hud.Cyan)
                        Text("PERSONAL AI SYSTEM", style = MaterialTheme.typography.labelSmall, color = Hud.TextDim)
                    }
                    Route.entries.forEach { r ->
                        NavigationDrawerItem(
                            label = { Text(r.title) },
                            icon = { Icon(r.icon, null) },
                            selected = current?.destination?.route == r.name,
                            onClick = { scope.launch { drawer.close() }; go(r) },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = Hud.Cyan.copy(alpha = 0.14f), selectedIconColor = Hud.Cyan,
                                selectedTextColor = Hud.Cyan, unselectedIconColor = Hud.TextDim, unselectedTextColor = Hud.Text,
                            ),
                        )
                    }
                }
            },
        ) {
            HudBackground {
                NavHost(nav, startDestination = Route.DASHBOARD.name, modifier = Modifier.fillMaxSize()) {
                    composable(Route.DASHBOARD.name) { DashboardScreen(openDrawer, go) }
                    composable(Route.CONVERSATION.name) { ConversationScreen(openDrawer) }
                    composable(Route.AUTOMATION.name) { AutomationScreen(openDrawer, go) }
                    composable(Route.SCREEN.name) { ScreenAssistantScreen(openDrawer, go) }
                    composable(Route.MEMORY.name) { MemoryScreen(openDrawer) }
                    composable(Route.BRAIN.name) { BrainSettingsScreen(openDrawer) }
                    composable(Route.VOICE.name) { VoiceSettingsScreen(openDrawer, go) }
                    composable(Route.PERMISSIONS.name) { PermissionsScreen(openDrawer) }
                    composable(Route.PRIVACY.name) { PrivacyScreen(openDrawer, go) }
                }
            }
        }
    }
}

/** Standard page: menu button + title bar and a scrolling list of sections. */
@Composable
fun HudPage(title: String, onMenu: () -> Unit, actions: @Composable () -> Unit = {}, content: LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        HudTopBar(title, onMenu, actions)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

@Composable
fun HudTopBar(title: String, onMenu: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onMenu) { Icon(Icons.Filled.Menu, "Open menu", tint = Hud.Cyan) }
        Spacer(Modifier.width(4.dp))
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = Hud.Text, modifier = Modifier.weight(1f))
        actions()
    }
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(Hud.Line))
    Spacer(Modifier.size(10.dp))
}
