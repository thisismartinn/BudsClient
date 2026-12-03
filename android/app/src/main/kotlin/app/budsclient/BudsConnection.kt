package app.budsclient

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import app.budsclient.protocol.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.io.IOException

/**
 * One RFCOMM session with automatic reconnect (exponential backoff, capped). All blocking I/O
 * runs on Dispatchers.IO; the UI only ever sees [BudsRepository.state].
 */
@SuppressLint("MissingPermission") // BLUETOOTH_CONNECT is checked by the caller before starting the service
class BudsConnection(private val adapter: BluetoothAdapter, private val device: BluetoothDevice, private val spec: DeviceSpec) {

    suspend fun run() = coroutineScope {
        var backoff = 1_000L
        while (isActive) {
            BudsRepository.onLink(Link.Connecting, message = null)
            val result = connect()
            val socket = result.getOrNull()
            if (socket == null) {
                val reason = result.exceptionOrNull()?.message?.take(80).orEmpty()
                BudsRepository.onLink(Link.Idle, message = "Can't reach ${device.name ?: spec.baseName}. $HINT${if (reason.isNotEmpty()) " ($reason)" else ""}")
                delay(backoff); backoff = (backoff * 2).coerceAtMost(30_000L); continue
            }
            backoff = 1_000L
            BudsRepository.onLink(Link.Connected, device.name ?: spec.baseName, spec)
            try { session(socket) } catch (_: IOException) { } finally { runCatching { socket.close() } }
            BudsRepository.sender = null
            BudsRepository.onLink(Link.Idle, message = "Connection lost. Reconnecting…")
            delay(1_000)
        }
    }

    /**
     * Tries the earbuds' own service UUID first, then the other known SPP UUIDs, each as a secure and an
     * insecure socket. Returns the first that connects, or the last error so the UI can show why.
     */
    private suspend fun connect(): Result<BluetoothSocket> = withContext(Dispatchers.IO) {
        adapter.cancelDiscovery() // an active scan makes connect() slow and flaky
        if (device.uuids.isNullOrEmpty()) { runCatching { device.fetchUuidsWithSdp() }; delay(1_500) } // only when nothing is cached
        val advertised = device.uuids?.map { it.uuid }.orEmpty()
        val candidates = (listOf(spec.serviceUuid) + listOf(Uuids.SppNew, Uuids.SppStandard, Uuids.SppLegacy).filter { it in advertised }).distinct()
        val log = StringBuilder()
        log.append("${device.name} · ${device.address}\nmodel ${spec.model} · bond ${device.bondState} · SDK ${android.os.Build.VERSION.SDK_INT}\n")
        log.append("advertised: ${advertised.joinToString { it.toString().take(8) }.ifEmpty { "none" }}\n")
        var last: Throwable? = null
        for (uuid in candidates) for (secure in listOf(true, false)) {
            val tag = "${uuid.toString().take(8)} ${if (secure) "secure" else "insecure"}"
            val s = runCatching {
                if (secure) device.createRfcommSocketToServiceRecord(uuid) else device.createInsecureRfcommSocketToServiceRecord(uuid)
            }.getOrElse { last = it; log.append("$tag: create failed: ${it.message}\n"); null } ?: continue
            try { s.connect(); BudsRepository.setDiagnostics(log.append("$tag: connected").toString()); return@withContext Result.success(s) }
            catch (e: IOException) { last = e; log.append("$tag: ${e.message}\n"); runCatching { s.close() }; delay(400) }
        }
        BudsRepository.setDiagnostics(log.toString())
        Result.failure(last ?: IOException("no socket"))
    }

    private suspend fun session(socket: BluetoothSocket) = coroutineScope {
        val outbox = Channel<ByteArray>(Channel.UNLIMITED)
        BudsRepository.sender = { outbox.trySend(it.encode(spec)) }
        val writer = launch(Dispatchers.IO) { for (bytes in outbox) { socket.outputStream.write(bytes); socket.outputStream.flush() } }
        try {
            withContext(Dispatchers.IO) {
                val parser = SppStreamParser(spec)
                val buf = ByteArray(2048)
                val input = socket.inputStream
                while (isActive) {
                    val n = input.read(buf)
                    if (n < 0) break
                    for (m in parser.feed(buf, n)) BudsRepository.onMessage(m, spec)
                }
            }
        } finally { outbox.close(); writer.cancel() }
    }

    private companion object {
        const val HINT = "Connect the earbuds to this phone first and close Galaxy Wearable."
    }
}
