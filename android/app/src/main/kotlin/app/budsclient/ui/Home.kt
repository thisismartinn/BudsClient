package app.budsclient.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.budsclient.BudsState
import app.budsclient.Link
import app.budsclient.protocol.EqPreset
import app.budsclient.protocol.Model
import app.budsclient.protocol.NoiseControlMode

private fun drawableFor(ctx: android.content.Context, model: Model?, side: String): Int {
    val key = (model ?: Model.Buds3Pro).name.lowercase()
    return ctx.resources.getIdentifier("bud_${key}_$side", "drawable", ctx.packageName)
}

@Composable
fun HomeScreen(state: BudsState, diagnostics: String, lastCrash: String, onNoiseControl: (NoiseControlMode) -> Unit, onOpen: (String) -> Unit, onChangeDevice: () -> Unit, onAddDevice: () -> Unit) {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            DeviceChip(connected = state.link == Link.Connected, onClick = onChangeDevice)
            Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onAddDevice),
                contentAlignment = Alignment.Center) { Text("+", fontSize = 22.sp) }
        }
        Row(Modifier.fillMaxWidth().height(170.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
            for (side in listOf("l", "r")) {
                val id = drawableFor(ctx, state.model, side)
                if (id != 0) Image(painterResource(id), null, Modifier.weight(1f, fill = false).height(150.dp), contentScale = ContentScale.Fit)
            }
        }
        Text(state.deviceName.ifEmpty { "Galaxy Buds" }, Modifier.fillMaxWidth().padding(top = 8.dp), fontSize = 24.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center)
        Text(statusLine(state), Modifier.fillMaxWidth(), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (lastCrash.isNotEmpty()) DiagPanel("The app crashed last time. Please send this:\n$lastCrash")
        if (diagnostics.isNotEmpty() && (state.link != Link.Connected || diagnostics.startsWith("Ignored")))
            DiagPanel(diagnostics)
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
            Battery("L", state.batteryL); Battery("R", state.batteryR); Battery("Case", state.batteryCase)
        }
        NoiseCard(state.noiseControl, enabled = state.link == Link.Connected, onSelect = onNoiseControl, onOpen = { onOpen("noise") })
        val eq = eqOf(state)
        val e = state.ext
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("Equalizer", eq?.let { (on, p) -> if (on) EqPreset.entries.first { it.id == p }.label else "Off" } ?: "–", Modifier.weight(1f)) { onOpen("eq") }
            Tile("Touch controls", e?.let { if (it.touchpadLock) "Blocked" else "${it.touchpadOptionL.label} · ${it.touchpadOptionR.label}" } ?: "–", Modifier.weight(1f)) { onOpen("touch") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile("Find my earbuds", if (state.finding) "Beeping…" else "Make them beep", Modifier.weight(1f)) { onOpen("find") }
            Tile("Advanced", "Calls, connection", Modifier.weight(1f)) { onOpen("advanced") }
        }
        Tile("About earbuds", "Firmware, fit test, reset", Modifier.fillMaxWidth()) { onOpen("system") }
        Spacer(Modifier.height(24.dp))
    }
}

private fun statusLine(s: BudsState) = when {
    s.message != null -> s.message
    s.link == Link.Connected -> "Connected"
    s.link == Link.Connecting -> "Connecting…"
    else -> "Not connected"
}

@Composable private fun DeviceChip(connected: Boolean, onClick: () -> Unit) {
    Box(Modifier.clickable(onClick = onClick)) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
            Text("🎧", fontSize = 16.sp)
        }
        if (connected) Box(Modifier.size(11.dp).align(Alignment.TopEnd).clip(CircleShape).background(androidx.compose.ui.graphics.Color(0xFF1FA84F))
            .border(2.dp, MaterialTheme.colorScheme.background, CircleShape))
    }
}

@Composable private fun Battery(label: String, percent: Int?) {
    Column(Modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val low = percent != null && percent <= 15
        Box(Modifier.fillMaxWidth().height(2.dp).background(if (low) androidx.compose.ui.graphics.Color(0xFFF5A524) else MaterialTheme.colorScheme.onBackground))
        Text("$label ${percent?.let { "$it%" } ?: "–"}", Modifier.padding(top = 6.dp), fontSize = 12.sp)
    }
}

@Composable private fun NoiseCard(selected: NoiseControlMode?, enabled: Boolean, onSelect: (NoiseControlMode) -> Unit, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onOpen).padding(16.dp)) {
        Text("Noise control", fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Text(selected?.label ?: "–", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.SpaceAround) {
            for (m in listOf(NoiseControlMode.NoiseReduction, NoiseControlMode.AmbientSound, NoiseControlMode.Off)) ModeButton(m, m == selected, enabled) { onSelect(m) }
        }
    }
}

@Composable fun ModeButton(mode: NoiseControlMode, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.width(88.dp).clickable(enabled = enabled, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(54.dp).clip(CircleShape).then(if (selected) Modifier.background(cs.primary) else Modifier.border(1.dp, cs.outlineVariant, CircleShape)),
            contentAlignment = Alignment.Center) {
            Text(mode.glyph, fontSize = 20.sp, color = if (selected) cs.onPrimary else cs.onSurface.copy(alpha = if (enabled) 1f else .4f))
        }
        Text(mode.label, Modifier.padding(top = 6.dp), fontSize = 11.sp, textAlign = TextAlign.Center, color = if (selected) cs.onSurface else cs.onSurfaceVariant)
    }
}

@Composable private fun Tile(title: String, subtitle: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick).padding(14.dp).heightIn(min = 84.dp), verticalArrangement = Arrangement.Bottom) {
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

val NoiseControlMode.label get() = when (this) {
    NoiseControlMode.Off -> "Off"; NoiseControlMode.NoiseReduction -> "Noise cancelling"
    NoiseControlMode.AmbientSound -> "Ambient sound"; NoiseControlMode.Adaptive -> "Adaptive"
}
val NoiseControlMode.glyph get() = when (this) {
    NoiseControlMode.Off -> "⊘"; NoiseControlMode.NoiseReduction -> "◐"; NoiseControlMode.AmbientSound -> "◌"; NoiseControlMode.Adaptive -> "◎"
}

@Composable private fun DiagPanel(text: String) {
    androidx.compose.foundation.text.selection.SelectionContainer {
        Text(text, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(10.dp),
            fontSize = 10.sp, lineHeight = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
