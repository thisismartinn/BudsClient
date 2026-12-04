package app.budsclient

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.budsclient.ui.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge() // dark status-bar icons on the light theme, light ones on dark
        super.onCreate(savedInstanceState)
        setContent {
            BudsTheme {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { App() }
            }
        }
    }

    @Composable
    private fun App() {
        // Collected with lifecycle awareness: no recomposition work while the app is in the background.
        val state by BudsRepository.state.collectAsStateWithLifecycle()
        val nav = rememberNavController()
        val diagnostics by BudsRepository.diagnostics.collectAsStateWithLifecycle()
        val lastCrash by BudsRepository.lastCrash.collectAsStateWithLifecycle()
        val paired by BudsRepository.paired.collectAsStateWithLifecycle()
        val needsSetup by BudsRepository.needsSetup.collectAsStateWithLifecycle()
        LaunchedEffect(needsSetup) { if (needsSetup) nav.navigate("setup") { launchSingleTop = true } }
        val needed = remember {
            buildList {
                if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }.toTypedArray()
        }
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
            if (Build.VERSION.SDK_INT < 31 || r[Manifest.permission.BLUETOOTH_CONNECT] == true) BudsService.start(this)
            else BudsRepository.onLink(Link.Idle, message = "Allow “Nearby devices” in app settings to connect")
        }
        LaunchedEffect(Unit) {
            val missing = needed.filter { ContextCompat.checkSelfPermission(this@MainActivity, it) != PackageManager.PERMISSION_GRANTED }
            if (missing.isEmpty()) BudsService.start(this@MainActivity) else launcher.launch(missing.toTypedArray())
        }
        NavHost(
            nav, startDestination = "home",
            enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(300)) },
            exitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(300), targetOffset = { it / 4 }) + fadeOut(tween(300), 0.6f) },
            popEnterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(300), initialOffset = { it / 4 }) },
            popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(300)) },
        ) {
            composable("home") {
                HomeScreen(state, diagnostics, lastCrash, BudsRepository::setNoiseControl, onOpen = { nav.navigate(it) }, onChangeDevice = { nav.navigate("setup") },
                    onAddDevice = { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }, onReconnect = { BudsRepository.reconnectNow(); BudsService.start(this@MainActivity) })
            }
            composable("setup") {
                SetupScreen(paired, onPick = { addr, model -> BudsService.select(this@MainActivity, addr, model); nav.popBackStack("home", false) },
                    onBack = { nav.popBackStack() }, onOpenSettings = { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) })
            }
            val back: () -> Unit = { nav.popBackStack() }
            composable("noise") { NoiseControlScreen(state, back) }
            composable("eq") { EqualizerScreen(state, back) }
            composable("touch") { TouchScreen(state, back) }
            composable("find") { FindScreen(state, back) }
            composable("advanced") { AdvancedScreen(state, back) }
            composable("system") { SystemScreen(state, onChangeDevice = { nav.navigate("setup") }, onOpen = { nav.navigate(it) }, onBack = back) }
            composable("rename") { RenameScreen(back) }
            composable("firmware") { FirmwareScreen(state, back) }
            composable("history") { UsageHistoryScreen(back) }
        }
    }
}
