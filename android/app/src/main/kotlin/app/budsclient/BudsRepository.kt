package app.budsclient

import android.os.Build
import app.budsclient.protocol.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Single source of truth shared by the service (writer) and the UI (reader). */
object BudsRepository {
    private val _state = MutableStateFlow(BudsState())
    val state: StateFlow<BudsState> = _state

    /** Bluetooth devices already paired with the phone, offered in the setup screen. */
    data class Paired(val name: String, val address: String, val guess: Model?)
    private val _paired = MutableStateFlow<List<Paired>>(emptyList())
    val paired: StateFlow<List<Paired>> = _paired
    private val _diag = MutableStateFlow("")
    /** Plain-text log of the last connection attempts, shown under the status line so failures can be reported. */
    val diagnostics: StateFlow<String> = _diag
    fun setDiagnostics(text: String) { _diag.value = text }
    private val _crash = MutableStateFlow("")
    /** Stack trace of the previous crash, if any. Kept separate so connection logs don't overwrite it. */
    val lastCrash: StateFlow<String> = _crash
    fun setLastCrash(text: String) { _crash.value = text }

    private val _needsSetup = MutableStateFlow(false)
    /** True when no earbuds could be recognised automatically and the user has to pick them. */
    val needsSetup: StateFlow<Boolean> = _needsSetup
    fun setPaired(list: List<Paired>, needsSetup: Boolean) { _paired.value = list; _needsSetup.value = needsSetup }

    /** Set by the active connection; messages are queued and written off the main thread. */
    @Volatile var sender: ((SppMessage) -> Unit)? = null
    private var managerInfoSent = false

    fun send(msg: SppMessage) { sender?.invoke(msg) }

    fun setNoiseControl(mode: NoiseControlMode) {
        _state.update { it.copy(noiseControl = mode) } // optimistic; corrected by the device's update
        send(Requests.setNoiseControl(mode))
    }

    fun onLink(link: Link, name: String = "", spec: DeviceSpec? = null, message: String? = null) {
        if (link != Link.Connected) managerInfoSent = false
        _state.update {
            if (link == Link.Idle || link == Link.Connecting && spec == null) it.copy(link = link, message = message)
            else BudsState(link = link, model = spec?.model, deviceName = name, message = message)
        }
    }

    fun onMessage(msg: SppMessage, spec: DeviceSpec) {
        try {
            when (msg.id) {
                MsgId.STATUS_UPDATED -> StatusUpdate.decode(msg, spec).let { s ->
                    _state.update { it.copy(batteryL = s.batteryL, batteryR = s.batteryR, batteryCase = s.batteryCase.takeIf { c -> c > 0 } ?: it.batteryCase,
                        placementL = s.placementL, placementR = s.placementR) }
                }
                MsgId.EXTENDED_STATUS_UPDATED -> {
                    val s = ExtendedStatus.decode(msg, spec)
                    _state.update { it.copy(batteryL = s.batteryL, batteryR = s.batteryR, batteryCase = s.batteryCase,
                        placementL = s.placementL, placementR = s.placementR,
                        noiseControl = s.noiseControl ?: it.noiseControl, equalizerMode = s.equalizerMode ?: it.equalizerMode) }
                    if (!managerInfoSent) { managerInfoSent = true; send(ManagerInfo.message(Build.VERSION.SDK_INT)) }
                }
                MsgId.NOISE_CONTROLS_UPDATE -> {
                    val m = NoiseControlUpdate.decode(msg).mode
                    _state.update { it.copy(noiseControl = m) }
                }
                else -> Unit
            }
        } catch (e: Exception) {
            // A malformed or unexpected message must never take the connection (or the app) down; drop it.
            _diag.value = "Ignored ${msg.id}: ${e.javaClass.simpleName}: ${e.message}"
        }
    }
}
