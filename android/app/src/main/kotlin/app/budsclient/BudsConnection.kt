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
            val socket = runCatching { connect() }.getOrNull()
            if (socket == null) {
                BudsRepository.onLink(Link.Idle, message = "Can't reach ${device.name}. Retrying…")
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

    private suspend fun connect(): BluetoothSocket = withContext(Dispatchers.IO) {
        adapter.cancelDiscovery() // an active scan makes connect() slow and flaky
        device.createRfcommSocketToServiceRecord(spec.serviceUuid).also { it.connect() }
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
}
