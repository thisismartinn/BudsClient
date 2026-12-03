package app.budsclient.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Rounded group of rows, as in the layout mockup. */
@Composable
fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 16.dp, vertical = 4.dp), content = content)
}

@Composable
fun SectionLabel(text: String) {
    Text(text.uppercase(), Modifier.padding(start = 4.dp, top = 18.dp, bottom = 6.dp), fontSize = 11.sp, letterSpacing = 0.6.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun RowText(title: String, subtitle: String?, modifier: Modifier) {
    Column(modifier) {
        Text(title, fontSize = 16.sp)
        if (!subtitle.isNullOrEmpty()) Text(subtitle, Modifier.padding(top = 2.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ToggleRow(title: String, subtitle: String? = null, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RowText(title, subtitle, Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled, modifier = Modifier.scale(0.85f))
    }
}

@Composable
fun ChevronRow(title: String, subtitle: String? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        RowText(title, subtitle, Modifier.weight(1f))
        Text("›", fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun ValueRow(title: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 14.sp)
        Text(value, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Slider that only sends when the finger is lifted, so dragging doesn't flood the earbuds with commands. */
@Composable
fun StepSlider(title: String, value: Int, range: IntRange, enabled: Boolean = true, label: (Int) -> String = { "$it" }, onCommit: (Int) -> Unit) {
    var local by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row { Text(title, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium); Text(label(local.toInt()), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Slider(value = local, onValueChange = { local = it }, onValueChangeFinished = { onCommit(local.toInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(), steps = (range.last - range.first - 1).coerceAtLeast(0), enabled = enabled)
    }
}

/** Pill-shaped single choice, used for levels and left/right switches. */
@Composable
fun <T> Segmented(options: List<T>, selected: T?, label: (T) -> String, enabled: Boolean = true, onSelect: (T) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(cs.surfaceContainerHigh).padding(3.dp)) {
        for (o in options) {
            val on = o == selected
            Box(Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (on) cs.primary else cs.surfaceContainerHigh)
                .clickable(enabled = enabled) { onSelect(o) }.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                Text(label(o), fontSize = 14.sp, color = if (on) cs.onPrimary else cs.onSurfaceVariant, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal)
            }
        }
    }
}

/** Two-step confirmation inside the page (no system dialogs), for destructive actions like factory reset. */
@Composable
fun ConfirmRow(title: String, subtitle: String, confirmText: String, onConfirm: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    if (!armed) ChevronRow(title, subtitle) { armed = true }
    else Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(confirmText, Modifier.weight(1f), fontSize = 14.sp, color = MaterialTheme.colorScheme.error)
        TextButton(onClick = { armed = false }) { Text("Cancel") }
        Button(onClick = { armed = false; onConfirm() }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("Confirm") }
    }
}

/** Single-choice row with a radio dot on the right; used for presets and touch actions. */
@Composable
fun PickRow(title: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    // Same rhythm as the switch rows: the radio's 48dp touch target is dropped (the whole row is clickable).
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else .45f))
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
            RadioButton(selected = selected, onClick = null, enabled = enabled, modifier = Modifier.size(22.dp))
        }
    }
}
