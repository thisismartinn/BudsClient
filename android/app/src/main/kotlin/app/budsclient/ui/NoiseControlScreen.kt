package app.budsclient.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.budsclient.BudsState
import app.budsclient.Link
import app.budsclient.protocol.NoiseControlMode

/** Header pattern from the layout: back arrow above a light, left-aligned title. */
@Composable
fun SubScreen(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(16.dp))
        Text("‹", Modifier.clickable(onClick = onBack).padding(end = 16.dp, bottom = 12.dp), fontSize = 30.sp)
        Text(title, fontSize = 30.sp, fontWeight = FontWeight.Light)
        Spacer(Modifier.height(16.dp))
        content()
    }
}

@Composable
fun NoiseControlScreen(state: BudsState, onSelect: (NoiseControlMode) -> Unit, onBack: () -> Unit) = SubScreen("Noise control", onBack) {
    val modes = listOf(NoiseControlMode.NoiseReduction, NoiseControlMode.AmbientSound, NoiseControlMode.Off)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
        for (m in modes) ModeButton(m, m == state.noiseControl, state.link == Link.Connected) { onSelect(m) }
    }
    if (state.link != Link.Connected)
        Text("Connect your earbuds to change this.", Modifier.padding(top = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
}
