package app.budsclient

import app.budsclient.protocol.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Firmware install / downgrade (port of the original's Firmware page). The FOTA protocol lives in the protocol module
 * ([FirmwareTransfer]); this object downloads builds, guards against the wrong model, and drives one transfer.
 */
object Firmware {
    enum class Phase { Idle, Listing, Downloading, Flashing, Done, Failed }
    data class UiState(
        val phase: Phase = Phase.Idle,
        val builds: List<FirmwareRemoteBinary>? = null,
        val target: String? = null,
        val percent: Int = 0,
        val detail: String? = null,
        val error: String? = null,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui
    private val remote = FirmwareRemoteClient()
    @Volatile private var transfer: FirmwareTransfer? = null
    val busy get() = _ui.value.phase == Phase.Downloading || _ui.value.phase == Phase.Flashing

    fun loadList(model: Model) {
        if (busy) return
        _ui.update { it.copy(phase = Phase.Listing, error = null) }
        scope.launch {
            runCatching { remote.searchForFirmware(model, null, allowDowngrade = true) }
                .onSuccess { list -> _ui.update { it.copy(phase = Phase.Idle, builds = list.sortedByDescending { b -> b.buildName?.takeLast(4) }) } }
                .onFailure { e -> _ui.update { it.copy(phase = Phase.Failed, error = "Couldn't load the firmware list: ${e.message}") } }
        }
    }

    fun installRemote(build: FirmwareRemoteBinary) = install(build.buildName ?: "?") { remote.downloadAndParse(build) }
    fun installFile(name: String, bytes: ByteArray) = install(name) { FirmwareBinary(bytes, name, false) }

    private fun install(name: String, load: () -> FirmwareBinary) {
        val s = BudsRepository.state.value
        val spec = s.spec
        if (busy) return
        if (!s.connected || spec == null) { fail(FirmwareTransferException.MSG_CONNECTION_PRECHECK); return }
        _ui.update { it.copy(phase = Phase.Downloading, target = name, percent = 0, detail = "Downloading…", error = null) }
        scope.launch {
            val binary = try { load() } catch (e: FirmwareParseException) { fail("Not a valid firmware file: ${e.errorMessage}"); return@launch }
                catch (e: Exception) { fail("Download failed: ${e.message}"); return@launch }
            // Same safety check as the original: never flash another model's firmware.
            val connected = s.info.sku?.modelFromSku() ?: spec.model
            if (!binary.isCompatibleWith(connected)) { fail("This firmware is for ${binary.detectedModel}, not ${connected}."); return@launch }
            start(spec, binary)
        }
    }

    private fun start(spec: DeviceSpec, binary: FirmwareBinary) {
        val t = try { FirmwareTransfer(spec, binary, BudsRepository::send) } catch (e: Exception) { fail(e.message ?: "Not supported"); return }
        t.addListener(object : FirmwareTransferListener {
            override fun onProgress(p: FirmwareProgress) = _ui.update { it.copy(percent = p.percent, detail = "Copying to the earbuds… ${p.percent}%") }
            override fun onCurrentBlockChanged(b: FirmwareBlockChanged) = _ui.update {
                it.copy(detail = "Sending segment ${b.segmentId} · ${b.offset / 1024} / ${b.segmentSize / 1024} KB")
            }
            override fun onError(e: FirmwareTransferException) { transfer = null; fail("${e.errorName}: ${e.errorMessage}") }
            override fun onFinished() {
                transfer = null
                _ui.update { it.copy(phase = Phase.Done, percent = 100, detail = "Done. The earbuds install the update and restart; put them in the case for a moment if they don't.") }
            }
            override fun onReconnectRequested() = BudsRepository.restartLink()
            override fun onLog(line: String) = BudsRepository.log("FOTA: $line")
        })
        transfer = t
        _ui.update { it.copy(phase = Phase.Flashing, detail = "Starting session…") }
        t.start()
    }

    fun cancel() { transfer?.cancel(); transfer = null; _ui.update { it.copy(phase = Phase.Idle, detail = null) } }
    fun reset() { if (!busy) _ui.update { it.copy(phase = Phase.Idle, error = null, detail = null, target = null) } }

    /** Called for every received message. */
    fun onMessage(msg: SppMessage) { transfer?.onMessage(msg) }
    fun onDisconnected() { transfer?.onDisconnected() }

    private fun fail(msg: String) = _ui.update { it.copy(phase = Phase.Failed, error = msg, detail = null) }
}
