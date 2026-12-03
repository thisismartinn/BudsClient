package app.budsclient.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.budsclient.BudsRepository as R
import app.budsclient.BudsState
import app.budsclient.Firmware
import app.budsclient.protocol.FirmwareRemoteBinary

/** Install any published build (newer or older) or a local .bin, like the original's Firmware page. */
@Composable
fun FirmwareScreen(state: BudsState, onBack: () -> Unit) = SubScreen("Firmware", onBack) {
    val ui by Firmware.ui.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val current = state.info.version?.leftSoftwareVersion
    LaunchedEffect(state.model, state.connected) {
        if (state.connected) R.requestInfo()
        state.model?.let { if (ui.builds == null) Firmware.loadList(it) }
    }
    var confirm by remember { mutableStateOf<FirmwareRemoteBinary?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val bytes = runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() } }.getOrNull()
            if (bytes != null) Firmware.installFile(uri.lastPathSegment?.substringAfterLast('/') ?: "file", bytes)
        }
    }
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Text("Installed: ${current ?: "–"}", fontSize = 14.sp, color = cs.onSurfaceVariant)
        Text("Keep the earbuds out of the case, close to the phone, and charged above 50% until it finishes. Don't leave this app.",
            Modifier.padding(top = 6.dp, bottom = 8.dp), fontSize = 14.sp, color = cs.onSurfaceVariant)

        if (Firmware.busy || ui.phase == Firmware.Phase.Done) {
            SettingsCard {
                Text(ui.target ?: "", Modifier.padding(top = 14.dp), fontSize = 15.sp)
                LinearProgressIndicator({ ui.percent / 100f }, Modifier.fillMaxWidth().padding(vertical = 12.dp))
                Text(ui.detail ?: "", Modifier.padding(bottom = 12.dp), fontSize = 14.sp, color = cs.onSurfaceVariant)
                if (Firmware.busy) TextButton(Firmware::cancel, Modifier.padding(bottom = 6.dp)) { Text("Cancel") }
            }
        }
        ui.error?.let {
            Text(it, Modifier.padding(vertical = 8.dp), fontSize = 14.sp, color = cs.error)
        }

        SectionLabel("Available builds")
        SettingsCard {
            when {
                ui.phase == Firmware.Phase.Listing -> Text("Loading…", Modifier.padding(vertical = 14.dp), fontSize = 14.sp)
                ui.builds.isNullOrEmpty() -> ChevronRow("No builds found", "Tap to retry") { state.model?.let(Firmware::loadList) }
                else -> for (b in ui.builds!!) {
                    val name = b.buildName ?: "?"
                    val tag = when {
                        current == null -> null
                        name == current -> "Installed"
                        name.takeLast(4) < current.takeLast(4) -> "Older"
                        else -> "Newer"
                    }
                    ChevronRow(name, listOfNotNull(tag, b.region).joinToString(" · "), state.connected && !Firmware.busy && name != current) { confirm = b }
                }
            }
        }
        SectionLabel("Other")
        SettingsCard {
            ChevronRow("Install from file", "A .bin firmware file for this model", state.connected && !Firmware.busy) {
                picker.launch(arrayOf("application/octet-stream", "*/*"))
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    confirm?.let { b ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Install ${b.buildName}?") },
            text = { Text("Installing other firmware is at your own risk. An interrupted transfer is retried by the earbuds, but don't close the app or put them in the case until it's done.") },
            confirmButton = { TextButton({ confirm = null; Firmware.installRemote(b) }) { Text("Install") } },
            dismissButton = { TextButton({ confirm = null }) { Text("Cancel") } },
        )
    }
}
