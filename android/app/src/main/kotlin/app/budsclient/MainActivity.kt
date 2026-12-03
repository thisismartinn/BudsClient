package app.budsclient

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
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
        val needed = remember {
            buildList {
                if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }.toTypedArray()
        }
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
            if (Build.VERSION.SDK_INT < 31 || r[Manifest.permission.BLUETOOTH_CONNECT] == true) BudsService.start(this)
        }
        LaunchedEffect(Unit) {
            val missing = needed.filter { ContextCompat.checkSelfPermission(this@MainActivity, it) != PackageManager.PERMISSION_GRANTED }
            if (missing.isEmpty()) BudsService.start(this@MainActivity) else launcher.launch(missing.toTypedArray())
        }
        NavHost(nav, startDestination = "home") {
            composable("home") {
                HomeScreen(state, BudsRepository::setNoiseControl, onOpenNoise = { nav.navigate("noise") },
                    onAddDevice = { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) })
            }
            composable("noise") { NoiseControlScreen(state, BudsRepository::setNoiseControl) { nav.popBackStack() } }
        }
    }
}
