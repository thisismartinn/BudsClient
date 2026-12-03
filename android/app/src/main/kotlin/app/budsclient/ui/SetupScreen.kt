package app.budsclient.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.budsclient.BudsRepository.Paired
import app.budsclient.protocol.Model

/** Pick your earbuds from the phone's paired devices; if the model can't be guessed, pick the model too. */
@Composable
fun SetupScreen(paired: List<Paired>, onPick: (String, Model) -> Unit, onBack: () -> Unit, onOpenSettings: () -> Unit) {
    var chosen by remember { mutableStateOf<Paired?>(null) }
    val device = chosen
    if (device == null) {
        SubScreen("Choose your earbuds", onBack) {
            if (paired.isEmpty()) Row("No Galaxy Buds paired", "Open Bluetooth settings", onOpenSettings)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(paired, key = { it.address }) { p ->
                    Row(p.name, p.guess?.displayName ?: "Tap to choose the model") {
                        if (p.guess != null) onPick(p.address, p.guess) else chosen = p
                    }
                }
            }
        }
    } else {
        SubScreen("Which model?", { chosen = null }) {
            Text(device.name, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(bottom = 12.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Model.entries.filter { it != Model.NULL }) { m -> Row(m.displayName, "") { onPick(device.address, m) } }
            }
        }
    }
}

@Composable
private fun Row(title: String, subtitle: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick).padding(16.dp)) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        if (subtitle.isNotEmpty()) Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
