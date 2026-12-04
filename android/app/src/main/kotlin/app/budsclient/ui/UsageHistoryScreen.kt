package app.budsclient.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.budsclient.BudsRepository
import app.budsclient.History
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Span(val label: String, val ms: Long, val ticks: Int, val pattern: String) {
    Day("24 hours", 24 * 3_600_000L, 4, "HH:mm"),
    Week("7 days", 7 * 24 * 3_600_000L, 7, "EEE"),
    Month("30 days", 30 * 24 * 3_600_000L, 5, "d MMM"),
}

private val RightBlue = Color(0xFF5B8DEF)
private val ChargeGreen = Color(0xFF34C759)

@Composable
fun UsageHistoryScreen(onBack: () -> Unit) = SubScreen("Usage history", onBack) {
    var span by remember { mutableStateOf(Span.Day) }
    var keep by remember { mutableStateOf(History.enabled) }
    var rows by remember { mutableStateOf<List<History.Record>?>(null) }
    var month by remember { mutableStateOf<List<History.Record>>(emptyList()) }
    val mac = BudsRepository.address ?: History.lastDevice
    val now = remember(span, keep) { System.currentTimeMillis() }
    LaunchedEffect(span, keep, mac) {
        if (mac == null) { rows = emptyList(); return@LaunchedEffect }
        withContext(Dispatchers.IO) {
            month = History.load(mac, now - Span.Month.ms)
            rows = month.filter { it.time >= now - span.ms }
        }
    }
    val cs = MaterialTheme.colorScheme
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(cs.surfaceContainer).padding(16.dp)) {
            Segmented(Span.entries, span, { it.label }) { span = it }
            Spacer(Modifier.height(14.dp))
            val data = rows
            if (data != null && data.none { !it.isGap }) {
                Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    Text(if (keep) "No history yet. It fills in while the app is connected." else "History is off.",
                        fontSize = 14.sp, color = cs.onSurfaceVariant)
                }
            } else Chart(data.orEmpty(), now - span.ms, now, span)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Legend("Left", cs.onSurface); Legend("Right", RightBlue); Legend("Case", cs.onSurfaceVariant); Legend("Charging", ChargeGreen.copy(alpha = 0.5f))
            }
        }
        Spacer(Modifier.height(8.dp))
        SettingsCard {
            ValueRow("Average use", History.hoursPerCharge(month)?.let { "about %.1f h per charge".format(it) } ?: "Not enough data yet")
            ToggleRow("Keep history", "Saved on this phone for 30 days", keep) { History.enabled = it; keep = it }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Legend(text: String, color: Color) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(10.dp, 3.dp).clip(RoundedCornerShape(2.dp)).background(color))
    Text(text, Modifier.padding(start = 5.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Chart(rows: List<History.Record>, from: Long, to: Long, span: Span) {
    val cs = MaterialTheme.colorScheme
    val left = cs.onSurface; val case = cs.onSurfaceVariant; val grid = cs.outlineVariant.copy(alpha = 0.5f)
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val w = size.width; val h = size.height
        fun x(t: Long) = ((t - from).toFloat() / (to - from)) * w
        fun y(v: Int) = h - v / 100f * h
        // Charging periods: from a row where either earbud charges until the next row.
        for ((a, b) in (rows + rows.lastOrNull()?.copy(time = to)).filterNotNull().zipWithNext()) {
            if (!a.isGap && (a.chargingLeft || a.chargingRight)) {
                val x0 = x(a.time).coerceAtLeast(0f); val x1 = x(b.time)
                drawRect(ChargeGreen.copy(alpha = 0.12f), Offset(x0, 0f), Size(x1 - x0, h))
            }
        }
        for (v in listOf(0, 25, 50, 75, 100)) drawLine(grid, Offset(0f, y(v)), Offset(w, y(v)), 1.dp.toPx())
        fun line(pick: (History.Record) -> Int?, color: Color, dashed: Boolean) {
            val path = Path(); var open = false
            for (r in rows) {
                val v = pick(r)
                if (r.isGap || v == null) { open = false; continue }
                if (open) path.lineTo(x(r.time), y(v)) else path.moveTo(x(r.time), y(v))
                open = true
            }
            // Carry the newest value up to now if the earbuds are still connected.
            rows.lastOrNull()?.let { r -> pick(r)?.takeIf { !r.isGap && BudsRepository.state.value.link == app.budsclient.Link.Connected }?.let { path.lineTo(w, y(it)) } }
            drawPath(path, color, style = Stroke(if (dashed) 1.5.dp.toPx() else 2.dp.toPx(),
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())) else null))
        }
        line({ it.case }, case, dashed = true)
        line({ it.left }, left, dashed = false)
        line({ it.right }, RightBlue, dashed = false)
    }
    val fmt = remember(span) { SimpleDateFormat(span.pattern, Locale.getDefault()) }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        for (i in 0..span.ticks) {
            val t = from + (to - from) * i / span.ticks
            Text(if (i == span.ticks) "now" else fmt.format(Date(t)), fontSize = 11.sp, color = cs.onSurfaceVariant)
        }
    }
}
