package app.budsclient.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.budsclient.BudsRepository as R
import app.budsclient.protocol.Rename

/** Port of the original's Rename page: talks to the earbuds over the separate rename channel while open. */
@Composable
fun RenameScreen(onBack: () -> Unit) = SubScreen("Rename", onBack) {
    DisposableEffect(Unit) { R.enterRename(); onDispose { R.leaveRename() } }
    val st by R.rename.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    LaunchedEffect(st.current) { if (name.isEmpty() && st.current != null) name = st.current!! }
    val valid = Rename.isValid(name, st.limit)
    val cs = MaterialTheme.colorScheme
    Text(
        when {
            st.error != null -> st.error!!
            !st.connected -> "Opening the rename channel… The normal connection pauses until you leave this page."
            st.limit == null -> "Reading the current name…"
            st.done -> "Renamed. It can take a moment to show up in Bluetooth settings."
            else -> "Up to ${st.limit!! - 1} bytes."
        },
        Modifier.padding(bottom = 16.dp), fontSize = 14.sp, color = if (st.error != null) cs.error else cs.onSurfaceVariant,
    )
    OutlinedTextField(name, { name = it; }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Earbuds name") },
        enabled = st.connected && st.limit != null, isError = name.isNotEmpty() && st.limit != null && !valid)
    Spacer(Modifier.height(16.dp))
    Button({ R.rename(name.trim()) }, Modifier.fillMaxWidth().height(52.dp), enabled = st.connected && valid && name.trim() != st.current) { Text("Rename") }
}
