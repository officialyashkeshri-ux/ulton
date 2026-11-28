package com.yash.jarvis

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.yash.jarvis.ui.screens.AutomationScreen
import com.yash.jarvis.ui.screens.BrainScreen
import com.yash.jarvis.ui.screens.ConversationScreen
import com.yash.jarvis.ui.screens.DashboardScreen
import com.yash.jarvis.ui.screens.MemoryScreen
import com.yash.jarvis.ui.screens.PermissionActions
import com.yash.jarvis.ui.screens.PermissionsScreen
import com.yash.jarvis.ui.screens.PrivacyScreen
import com.yash.jarvis.ui.screens.ScreenAssistantScreen
import com.yash.jarvis.ui.screens.VoiceScreen
import com.yash.jarvis.ui.theme.J
import com.yash.jarvis.ui.theme.JarvisTheme
import com.yash.jarvis.screen.ScreenCaptureService
import com.yash.jarvis.voice.WakeWordService
import kotlinx.coroutines.launch

private data class Dest(val route: String, val title: String, val icon: ImageVector)

private val destinations = listOf(
    Dest("dashboard", "Main Dashboard", Icons.Filled.Dashboard),
    Dest("chat", "AI Conversation", Icons.AutoMirrored.Filled.Chat),
    Dest("automation", "Automation Center", Icons.Filled.AutoAwesome),
    Dest("screen", "Screen Assistant", Icons.Filled.Screenshot),
    Dest("memory", "Memory Center", Icons.Filled.Memory),
    Dest("brain", "AI Brain Settings", Icons.Filled.Psychology),
    Dest("voice", "Voice Settings", Icons.Filled.GraphicEq),
    Dest("permissions", "Permissions", Icons.Filled.Security),
    Dest("privacy", "Privacy Center", Icons.Filled.Shield),
)

class MainActivity : ComponentActivity(), PermissionActions {

    private val container by lazy { JarvisApp.get(this).container }
    private var online by mutableStateOf(true)
    private var resumeTick by mutableIntStateOf(0)
    private var afterMicGranted: (() -> Unit)? = null

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) afterMicGranted?.invoke()
        else Toast.makeText(this, "JARVIS needs the microphone to hear you. You can still type.", Toast.LENGTH_LONG).show()
        afterMicGranted = null
        resumeTick++
    }

    private val genericPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { resumeTick++ }

    private val projectionConsent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val data = res.data
        if (res.resultCode == RESULT_OK && data != null) {
            ScreenCaptureService.start(this, res.resultCode, data)
            Toast.makeText(this, "Screen sharing on. Switch apps and ask \"what's on my screen\".", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(this, "Screen sharing was not allowed.", Toast.LENGTH_SHORT).show()
        }
    }

    private val netCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { runOnUiThread { online = true } }
        override fun onLost(network: Network) { runOnUiThread { online = isOnline() } }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        online = isOnline()
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(netCallback)
        setContent { JarvisTheme { JarvisRoot() } }
        handleAssist(intent)
        // Restore hands-free mode if the user left it on (must start while visible on Android 14+).
        lifecycleScope.launch {
            if (container.settings.current().wakeWordEnabled && !WakeWordService.running.value &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            ) WakeWordService.start(this@MainActivity)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAssist(intent)
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    override fun onDestroy() {
        runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(netCallback) }
        super.onDestroy()
    }

    private fun handleAssist(intent: Intent?) {
        if (intent?.action == Intent.ACTION_ASSIST) withMic { container.engine.onMicPressed() }
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun withMic(action: () -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) action()
        else { afterMicGranted = action; micPermission.launch(Manifest.permission.RECORD_AUDIO) }
    }

    private fun toggleWake(on: Boolean) {
        lifecycleScope.launch { container.settings.setWakeWordEnabled(on) }
        if (on) withMic {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) genericPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            WakeWordService.start(this)
        } else {
            WakeWordService.stop(this)
            container.engine.setWakeMode(false)
        }
    }

    private fun startScreenShare() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        projectionConsent.launch(mpm.createScreenCaptureIntent())
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    // ---------- PermissionActions ----------
    override fun requestRuntime(permission: String) {
        if (permission == Manifest.permission.RECORD_AUDIO) withMic { resumeTick++ } else genericPermission.launch(permission)
    }

    override fun openAccessibilitySettings() {
        Toast.makeText(this, "Find \"JARVIS Phone Control\" and turn it on.", Toast.LENGTH_LONG).show()
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    override fun openNotificationAccess() {
        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    @SuppressLint("BatteryLife")
    override fun requestBatteryExemption() {
        runCatching {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }.onFailure { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }

    override fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    // ---------- UI ----------
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun JarvisRoot() {
        val nav = rememberNavController()
        val drawer = rememberDrawerState(DrawerValue.Closed)
        val scope = rememberCoroutineScope()
        val backStack by nav.currentBackStackEntryAsState()
        val current = destinations.firstOrNull { it.route == backStack?.destination?.route } ?: destinations[0]
        val pending by container.engine.pending.collectAsStateWithLifecycle()
        val engine = container.engine
        val onMic = { withMic { engine.onMicPressed() } }

        ModalNavigationDrawer(
            drawerState = drawer,
            drawerContent = {
                ModalDrawerSheet(drawerContainerColor = J.Panel) {
                    Column(Modifier.padding(20.dp)) {
                        Text("J.A.R.V.I.S", style = MaterialTheme.typography.headlineLarge, color = J.Cyan)
                        Text("PERSONAL AI SYSTEM", style = MaterialTheme.typography.labelSmall, color = J.Muted)
                    }
                    destinations.forEach { d ->
                        NavigationDrawerItem(
                            label = { Text(d.title) },
                            icon = { Icon(d.icon, null) },
                            selected = d.route == current.route,
                            onClick = {
                                scope.launch { drawer.close() }
                                if (d.route != current.route) nav.navigate(d.route) {
                                    popUpTo("dashboard"); launchSingleTop = true
                                }
                            },
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = J.Cyan.copy(alpha = 0.15f),
                                selectedIconColor = J.Cyan, selectedTextColor = J.Cyan,
                                unselectedContainerColor = Color.Transparent,
                            ),
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        ) {
            Scaffold(
                containerColor = Color.Transparent,
                modifier = Modifier.background(Brush.radialGradient(listOf(Color(0xFF06223A), J.Bg), radius = 1400f)),
                topBar = {
                    TopAppBar(
                        title = { Text(if (current.route == "dashboard") "J.A.R.V.I.S" else current.title.uppercase(), style = MaterialTheme.typography.titleMedium, color = J.Cyan) },
                        navigationIcon = { IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Filled.Menu, "Menu", tint = J.Cyan) } },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                    )
                }
            ) { pad ->
                Box(Modifier.padding(pad).fillMaxSize()) {
                    NavHost(nav, startDestination = "dashboard") {
                        composable("dashboard") { DashboardScreen(engine, online, onMic, ::toggleWake) }
                        composable("chat") { ConversationScreen(engine, onMic) }
                        composable("automation") { AutomationScreen(engine, container.memory.topCommands) }
                        composable("screen") {
                            ScreenAssistantScreen(engine, ::startScreenShare, { ScreenCaptureService.stop(this@MainActivity) }, ::openAccessibilitySettings)
                        }
                        composable("memory") { MemoryScreen(container) }
                        composable("brain") { BrainScreen(container, ::openUrl) }
                        composable("voice") { VoiceScreen(container, ::toggleWake) }
                        composable("permissions") { PermissionsScreen(container, this@MainActivity, resumeTick) }
                        composable("privacy") { PrivacyScreen(container) }
                    }
                }
            }
        }

        pending?.let { p ->
            AlertDialog(
                onDismissRequest = { engine.confirm(false) },
                title = { Text("Confirm action") },
                text = { Text(p.prompt) },
                confirmButton = { TextButton(onClick = { engine.confirm(true) }) { Text("YES, CONTINUE") } },
                dismissButton = { TextButton(onClick = { engine.confirm(false) }) { Text("CANCEL") } },
                containerColor = J.PanelHi,
            )
        }
    }
}
