package app.budsclient

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import app.budsclient.protocol.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import java.io.IOException

/**
 * One RFCOMM session. Reconnects only when the user taps Reconnect or the earbuds connect to the phone. All blocking I/O
 * runs on Dispatchers.IO; the UI only ever sees [BudsRepository.state].
 */
@SuppressLint("MissingPermission") // BLUETOOTH_CONNECT is checked by the caller before starting the service
class BudsConnection(private val adapter: BluetoothAdapter, private val device: BluetoothDevice, private val spec: DeviceSpec) {

    /**
     * No background retries: wait until the user taps Reconnect or the earbuds connect to the phone on their own
     * (Bluetooth ACL link up, e.g. taken out of the case).
     */
    /** Returns true if the user asked (Reconnect), false if the earbuds' own Bluetooth link came up. */
    private suspend fun waitForWake(): Boolean {
        BudsRepository.wake.receive()
        while (BudsRepository.wake.tryReceive().isSuccess) Unit // drop duplicate wake-ups
        return BudsRepository.state.value.link == Link.Connecting
    }

    suspend fun run() = coroutineScope {
        var byUser = true      // first attempt (app opened) and Reconnect taps show progress and errors
        var autoTries = 0      // after the earbuds reconnect on their own, RFCOMM may need a moment: retry briefly
        var reattaches = 0     // consecutive short sessions; stops a reconnect loop if the earbuds keep dropping us
        while (isActive) {
            if (BudsRepository.altMode.value) { altSession(); continue }
            if (byUser) BudsRepository.onLink(Link.Connecting, message = null)
            val socket = connect()
            if (BudsRepository.altMode.value) { runCatching { socket?.close() }; continue }
            if (socket == null) {
                if (!byUser && autoTries < 3) { autoTries++; delay(2_000); continue }
                BudsRepository.onLink(Link.Idle, message = if (byUser) "Can't reach the earbuds. Take them out of the case, or $HINT" else null)
                byUser = waitForWake(); autoTries = 0; continue
            }
            autoTries = 0
            BudsRepository.aclDown = false
            BudsRepository.onLink(Link.Connected, device.name ?: spec.baseName, spec, address = device.address)
            val started = System.currentTimeMillis()
            try { session(socket) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { BudsRepository.log("Session ended: ${e.javaClass.simpleName}: ${e.message}") }
            finally { runCatching { socket.close() } }
            BudsRepository.sender = null
            Firmware.onDisconnected()
            if (BudsRepository.altMode.value) continue // left on purpose for the rename channel
            if (BudsRepository.restartPending) { BudsRepository.restartPending = false; delay(100); byUser = true; continue }
            // The data link often drops right after the earbuds leave the case while they stay connected to the phone.
            // If Android hasn't reported the earbuds gone, reattach quietly; otherwise show Disconnected and wait.
            delay(1_500)
            reattaches = if (System.currentTimeMillis() - started > 15_000) 0 else reattaches + 1
            if (!BudsRepository.aclDown && reattaches <= 5) { BudsRepository.log("Data link dropped, earbuds still connected: reattaching"); byUser = false; continue }
            BudsRepository.onLink(Link.Idle, message = null)
            byUser = waitForWake()
        }
    }

    /**
     * Same as the original client (GalaxyBudsClient.Android BluetoothService.ConnectAsync): one secure RFCOMM
     * socket to the model's service UUID. Only if that fails, try the other SPP UUIDs the buds advertise.
     * No SDP refresh: it races with connect() on some phones.
     */
    private suspend fun connect(): BluetoothSocket? = withContext(Dispatchers.IO) {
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
                BudsRepository.log(log.append("$tag: connected").toString())
                return@withContext s
            } catch (e: Exception) {
                log.append("$tag: ${e.javaClass.simpleName}: ${e.message}\n")
                runCatching { s?.close() }
            }
        }
        BudsRepository.log(log.toString().trim())
        null
    }

    /**
     * Rename channel (the original's "alternative mode"): the normal link is closed and the earbuds are reached on the
     * SMEP UUID with 0xFC/0xCC framing until the user leaves the rename screen.
     */
    private suspend fun altSession() {
        BudsRepository.onLink(Link.Idle, message = "Renaming…")
        BudsRepository.onAlt(connected = false)
        val socket = withContext(Dispatchers.IO) {
            runCatching { device.createRfcommSocketToServiceRecord(Uuids.SmepSpp).also { it.connect() } }.getOrNull()
        }
        if (socket == null) {
            BudsRepository.onAlt(connected = false, error = "Couldn't open the rename channel. Try again with the earbuds out of the case.")
            BudsRepository.altMode.first { !it }; return
        }
        try {
            session(socket, alternative = true)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { }
        finally { runCatching { socket.close() }; BudsRepository.altSender = null; BudsRepository.onAlt(connected = false) }
        if (BudsRepository.altMode.value) BudsRepository.altMode.first { !it }
    }

    private suspend fun session(socket: BluetoothSocket, alternative: Boolean = false) = coroutineScope {
        val outbox = Channel<ByteArray>(Channel.UNLIMITED)
        val sender: (SppMessage) -> Unit = { outbox.trySend(it.encode(spec, alternative)) }
        if (alternative) BudsRepository.altSender = sender else BudsRepository.sender = sender
        // Rename channel: the original waits 150 ms after connecting, then asks for the name. The sender must exist first.
        if (alternative) launch { delay(150); BudsRepository.onAlt(connected = true) }
        // Switching channel (entering/leaving rename) ends this session by closing the socket, which unblocks read().
        val watcher = launch { BudsRepository.altMode.first { it != alternative }; runCatching { socket.close() } }
        val restartAt = BudsRepository.restart.value
        val restarter = launch { BudsRepository.restart.first { it != restartAt }; runCatching { socket.close() } }
        val writer = launch(Dispatchers.IO) { for (bytes in outbox) { socket.outputStream.write(bytes); socket.outputStream.flush() } }
        try {
            withContext(Dispatchers.IO) {
                val parser = SppStreamParser(spec, alternative)
                val buf = ByteArray(2048)
                val input = socket.inputStream
                while (isActive) {
                    val n = input.read(buf)
                    if (n < 0) { BudsRepository.log("Earbuds closed the connection"); break }
                    for (m in parser.feed(buf, n)) if (alternative) BudsRepository.onAltMessage(m) else BudsRepository.onMessage(m, spec)
                }
            }
        } finally { outbox.close(); writer.cancel(); watcher.cancel(); restarter.cancel() }
    }

    private companion object {
        const val HINT = "Connect the earbuds to this phone first and close Galaxy Wearable."
    }
}
