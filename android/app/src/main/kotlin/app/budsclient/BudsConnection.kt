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
            val socket = connect()
            if (socket == null) {
                BudsRepository.onLink(Link.Idle, message = "Can't reach ${device.name ?: spec.baseName}. $HINT")
                delay(backoff); backoff = (backoff * 2).coerceAtMost(30_000L); continue
            }
            backoff = 1_000L
            BudsRepository.onLink(Link.Connected, device.name ?: spec.baseName, spec)
            try { session(socket) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { BudsRepository.setDiagnostics("Session ended: ${e.javaClass.simpleName}: ${e.message}") }
            finally { runCatching { socket.close() } }
            BudsRepository.sender = null
            BudsRepository.onLink(Link.Idle, message = "Connection lost. Reconnecting…")
            delay(1_000)
        }
    }

    /**
     * Same as the original client (GalaxyBudsClient.Android BluetoothService.ConnectAsync): one secure RFCOMM
     * socket to the model's service UUID. Only if that fails, try the other SPP UUIDs the buds advertise.
     * No SDP refresh: it races with connect() on some phones.
     */
    private suspend fun connect(): BluetoothSocket? = withContext(Dispatchers.IO) {
        adapter.cancelDiscovery()
        val advertised = device.uuids?.map { it.uuid }.orEmpty()
        val candidates = (listOf(spec.serviceUuid) + listOf(Uuids.SppNew, Uuids.SppStandard, Uuids.SppLegacy).filter { it in advertised }).distinct()
        val log = StringBuilder()
        log.append("${device.name} · ${device.address}\nmodel ${spec.model} · bond ${device.bondState} · SDK ${android.os.Build.VERSION.SDK_INT}\n")
        log.append("advertised: ${advertised.joinToString { it.toString().take(8) }.ifEmpty { "none" }}\n")
        for (uuid in candidates) {
            val tag = uuid.toString().take(8)
            var s: BluetoothSocket? = null
            try {
                s = device.createRfcommSocketToServiceRecord(uuid)
                s.connect()
                BudsRepository.setDiagnostics(log.append("$tag: connected").toString())
                return@withContext s
            } catch (e: Exception) {
                log.append("$tag: ${e.javaClass.simpleName}: ${e.message}\n")
                runCatching { s?.close() }
            }
        }
        BudsRepository.setDiagnostics(log.toString())
        null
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
