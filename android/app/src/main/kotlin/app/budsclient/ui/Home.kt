package app.budsclient.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.material.icons.rounded.Bolt
import app.budsclient.protocol.Model
import app.budsclient.protocol.Placement
import app.budsclient.protocol.NoiseControlMode

private fun drawableFor(ctx: android.content.Context, model: Model?, side: String): Int {
    val key = (model ?: Model.Buds3Pro).name.lowercase()
    return ctx.resources.getIdentifier("bud_${key}_$side", "drawable", ctx.packageName)
}

@Composable
fun HomeScreen(state: BudsState, diagnostics: String, lastCrash: String, onNoiseControl: (NoiseControlMode) -> Unit, onOpen: (String) -> Unit, onChangeDevice: () -> Unit, onAddDevice: () -> Unit, onReconnect: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        // Header stays pinned while the page scrolls underneath.
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            DeviceChip(connected = state.link == Link.Connected, onClick = onChangeDevice)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.link == Link.Connected && state.supports(app.budsclient.protocol.Feature.Rename))
                    Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer).clickable { onOpen("rename") },
                        contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Edit, "Rename earbuds", Modifier.size(20.dp)) }
                Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onAddDevice),
                    contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, "Pair new earbuds", Modifier.size(22.dp)) }
            }
        }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val connected = state.link == Link.Connected
        // Disconnected: the illustration fades back and everything that needs the earbuds is hidden.
        val budsAlpha by animateFloatAsState(if (connected) 1f else 0.3f, tween(400), label = "buds")
        // Hold the earbuds to see voltage and temperature; they're fetched only while held.
        var held by remember { mutableStateOf(false) }
        LaunchedEffect(held, connected) {
            if (!held || !connected) { held = false; return@LaunchedEffect }
            while (true) { app.budsclient.BudsRepository.requestLive(); kotlinx.coroutines.delay(2000) }
        }
        val live by app.budsclient.BudsRepository.live.collectAsState()
        val liveAlpha by animateFloatAsState(if (held) 1f else 0f, tween(if (held) 150 else 200), label = "hold")
        var budsWidth by remember { mutableIntStateOf(0) }
        val density = androidx.compose.ui.platform.LocalDensity.current
        Box(Modifier.fillMaxWidth().height(170.dp).alpha(budsAlpha).pointerInput(connected) {
            if (connected) detectTapGestures(onPress = { held = true; tryAwaitRelease(); held = false })
        }) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                Row(Modifier.onSizeChanged { budsWidth = it.width }, verticalAlignment = Alignment.Bottom) {
                    for (side in listOf("l", "r")) {
                        val id = drawableFor(ctx, state.model, side)
                        if (id != 0) Image(painterResource(id), null, Modifier.height(150.dp), contentScale = ContentScale.Fit)
                    }
                }
            }
            // Readings sit right beside each earbud: a gap the width of the earbuds keeps them clear of the image.
            if (liveAlpha > 0f) {
                val d = live
                Row(Modifier.fillMaxSize().padding(top = 20.dp).alpha(liveAlpha), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    LiveReading(d?.leftAdcVCell, d?.leftThermistor, Alignment.End)
                    Spacer(Modifier.width(with(density) { budsWidth.toDp() } + 16.dp))
                    LiveReading(d?.rightAdcVCell, d?.rightThermistor, Alignment.Start)
                }
            }
        }
        Text(state.deviceName.ifEmpty { "Galaxy Buds" }, Modifier.fillMaxWidth().padding(top = 8.dp), fontSize = 24.sp, fontWeight = FontWeight.Light, textAlign = TextAlign.Center)
        Text(statusLine(state), Modifier.fillMaxWidth(), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (lastCrash.isNotEmpty()) DiagPanel("The app crashed last time. Please send this:\n$lastCrash")
        AnimatedVisibility(!connected, enter = fadeIn(tween(300)), exit = fadeOut(tween(200))) {
            Column(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onReconnect, Modifier.widthIn(min = 200.dp).height(48.dp), enabled = state.link != Link.Connecting) {
                    Text(if (state.link == Link.Connecting) "Connecting…" else "Reconnect")
                }
                TextButton(onChangeDevice) { Text("Choose other earbuds") }
            }
        }
        AnimatedVisibility(connected, enter = fadeIn(tween(400)) + expandVertically(tween(400)), exit = fadeOut(tween(250)) + shrinkVertically(tween(300))) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (diagnostics.startsWith("Ignored")) DiagPanel(diagnostics)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 48.dp), horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) {
                    Battery("L", state.batteryL, state.placementL == Placement.Charging)
                    state.batteryCase?.takeIf { it > 0 }?.let { Battery("Case", it, state.chargingCase) }
                    Battery("R", state.batteryR, state.placementR == Placement.Charging)
                }
                NoiseCard(state.noiseControl, enabled = true, onSelect = onNoiseControl, onOpen = { onOpen("noise") })
                val eq = eqOf(state)
                val e = state.ext
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile(Icons.Rounded.GraphicEq, "Equalizer", eq?.let { (on, p) -> if (on) (if (p == CUSTOM) "Custom" else EqPreset.entries.first { it.id == p }.label) else "Off" } ?: "–", Modifier.weight(1f).fillMaxHeight()) { onOpen("eq") }
                    Tile(Icons.Rounded.TouchApp, "Touch controls", e?.let { if (it.touchpadLock) "Blocked" else if (it.touchpadOptionL == it.touchpadOptionR) it.touchpadOptionL.label else "L: ${it.touchpadOptionL.label}\nR: ${it.touchpadOptionR.label}" } ?: "–", Modifier.weight(1f).fillMaxHeight()) { onOpen("touch") }
                }
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tile(Icons.Rounded.MyLocation, "Find my earbuds", if (state.finding) "Beeping…" else "Make them beep", Modifier.weight(1f).fillMaxHeight()) { onOpen("find") }
                    Tile(Icons.Rounded.Tune, "Advanced", "Calls, connection", Modifier.weight(1f).fillMaxHeight()) { onOpen("advanced") }
                }
                Row(Modifier.height(IntrinsicSize.Min)) { Tile(Icons.Outlined.Info, "About earbuds", "Firmware, rename, fit test, reset", Modifier.fillMaxWidth().fillMaxHeight()) { onOpen("system") } }
            }
        }
        if (state.link != Link.Connected) ConnectionLog()
        Spacer(Modifier.height(24.dp))
    }
    }
}

private fun wearLine(l: Placement, r: Placement): String? {
    val inCase = setOf(Placement.Case, Placement.ClosedCase, Placement.Charging)
    return when {
        l == Placement.Wearing && r == Placement.Wearing -> "In ears"
        l == Placement.Wearing -> "Left in ear"
        r == Placement.Wearing -> "Right in ear"
        l == Placement.Idle || r == Placement.Idle -> "Out of case"
        l in inCase && r in inCase -> "In case"
        else -> null
    }
}

private fun statusLine(s: BudsState) = when {
    s.message != null -> s.message
    s.link == Link.Connected -> listOfNotNull("Connected", wearLine(s.placementL, s.placementR),
        "Charging".takeIf { s.placementL == Placement.Charging || s.placementR == Placement.Charging || s.chargingCase }).joinToString(" · ")
    s.link == Link.Connecting -> "Connecting…"
    else -> "Disconnected"
}

@Composable private fun ConnectionLog() {
    var showLog by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TextButton({ showLog = !showLog }) {
            Text(if (showLog) "Hide connection log" else "Connection log", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (showLog) {
            val log by app.budsclient.BudsRepository.messageLog.collectAsState()
            DiagPanel(log.take(40).joinToString("\n").ifEmpty { "Nothing logged yet" })
        }
    }
}

@Composable private fun DeviceChip(connected: Boolean, onClick: () -> Unit) {
    Box(Modifier.clickable(onClick = onClick)) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
            Icon(painterResource(app.budsclient.R.drawable.ic_bud), "Choose earbuds", Modifier.size(26.dp), tint = MaterialTheme.colorScheme.onPrimary)
        }
        if (connected) Box(Modifier.size(11.dp).align(Alignment.TopEnd).clip(CircleShape).background(androidx.compose.ui.graphics.Color(0xFF1FA84F))
            .border(2.dp, MaterialTheme.colorScheme.background, CircleShape))
    }
}

@Composable private fun LiveReading(volts: Double?, temp: Double?, align: Alignment.Horizontal) {
    Column(Modifier.width(64.dp), horizontalAlignment = align) {
        // Some earbuds report 0 V; leave it out rather than show a wrong number.
        volts?.takeIf { it > 0 }?.let { Text("%.2f V".format(it), fontSize = 15.sp) }
        Text(temp?.takeIf { it > 0 }?.let { "%.1f °C".format(it) } ?: "–", fontSize = 15.sp)
    }
}

@Composable private fun Battery(label: String, percent: Int?, charging: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val low = percent != null && percent <= 15
        val fill = when { charging -> androidx.compose.ui.graphics.Color(0xFF34C759); low -> androidx.compose.ui.graphics.Color(0xFFF5A524); else -> cs.onBackground }
        val frac by animateFloatAsState(((percent ?: 0) / 100f).coerceIn(0f, 1f), tween(500), label = "bat")
        Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(cs.onBackground.copy(alpha = 0.18f))) {
                Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(fill))
            }
            // The bolt sits on the bar; a ring in the page colour cuts it out so it reads on any fill.
            if (charging) Box(Modifier.size(14.dp).clip(CircleShape).background(cs.background), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Bolt, "Charging", Modifier.size(12.dp), tint = fill)
            }
        }
        Text("$label ${percent?.let { "$it%" } ?: "–"}", Modifier.padding(top = 2.dp), fontSize = 14.sp)
    }
}

@Composable private fun NoiseCard(selected: NoiseControlMode?, enabled: Boolean, onSelect: (NoiseControlMode) -> Unit, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onOpen).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Noise control", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(selected?.label ?: "–", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.SpaceAround) {
            for (m in listOf(NoiseControlMode.NoiseReduction, NoiseControlMode.AmbientSound, NoiseControlMode.Off)) ModeButton(m, m == selected, enabled) { onSelect(m) }
        }
    }
}

@Composable fun ModeButton(mode: NoiseControlMode, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.width(112.dp).clickable(enabled = enabled, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(54.dp).clip(CircleShape).then(if (selected) Modifier.background(cs.primary) else Modifier.border(1.dp, cs.outlineVariant, CircleShape)),
            contentAlignment = Alignment.Center) {
            Icon(mode.icon, null, Modifier.size(24.dp), tint = if (selected) cs.onPrimary else cs.onSurface.copy(alpha = if (enabled) 1f else .4f))
        }
        Text(mode.label, Modifier.padding(top = 6.dp), fontSize = 13.sp, maxLines = 1, softWrap = false, textAlign = TextAlign.Center, color = if (selected) cs.onSurface else cs.onSurfaceVariant)
    }
}

@Composable private fun Tile(icon: ImageVector, title: String, subtitle: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.heightIn(min = 108.dp).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick).padding(14.dp)) {
        Icon(icon, null, Modifier.size(22.dp))
        Spacer(Modifier.weight(1f).heightIn(min = 12.dp))
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

val NoiseControlMode.label get() = when (this) {
    NoiseControlMode.Off -> "Off"; NoiseControlMode.NoiseReduction -> "Noise cancelling"
    NoiseControlMode.AmbientSound -> "Ambient sound"; NoiseControlMode.Adaptive -> "Adaptive"
}
val NoiseControlMode.icon get() = when (this) {
    NoiseControlMode.Off -> Icons.Rounded.Block; NoiseControlMode.NoiseReduction -> Icons.Rounded.HearingDisabled
    NoiseControlMode.AmbientSound -> Icons.Rounded.Hearing; NoiseControlMode.Adaptive -> Icons.Rounded.AutoAwesome
}

@Composable private fun DiagPanel(text: String) {
    androidx.compose.foundation.text.selection.SelectionContainer {
        Text(text, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(10.dp),
            fontSize = 10.sp, lineHeight = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
