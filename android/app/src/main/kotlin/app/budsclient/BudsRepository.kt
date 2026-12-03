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
    fun request(id: MsgId) = send(SppMessage(id, MsgType.Request, ByteArray(0)))

    /**
     * Sends a setting and applies it to the local snapshot straight away, so the switch doesn't jump back while the
     * earbuds process it. The next extended status from the earbuds corrects it if they rejected the change.
     */
    fun apply(msg: SppMessage, local: (ExtendedStatusFull) -> ExtendedStatusFull) {
        _state.update { s -> s.ext?.let { s.copy(ext = local(it)) } ?: s }
        send(msg)
    }
    fun setBool(id: MsgId, value: Boolean, local: (ExtendedStatusFull) -> ExtendedStatusFull) = apply(Commands.setBool(id, value), local)
    fun setByte(id: MsgId, value: Int, local: (ExtendedStatusFull) -> ExtendedStatusFull) = apply(Commands.setByte(id, value), local)

    fun setNoiseControl(mode: NoiseControlMode) {
        _state.update { it.copy(noiseControl = mode, ext = it.ext?.copy(noiseControlMode = mode)) } // optimistic
        send(Requests.setNoiseControl(mode))
    }

    fun setFinding(on: Boolean) {
        val s = _state.value
        val id = when {
            !on -> MsgId.FIND_MY_EARBUDS_STOP
            s.supports(Feature.FmgRingWhileWearing) -> MsgId.FIND_MY_EARBUDS_ON_WEARING_START
            else -> MsgId.FIND_MY_EARBUDS_START
        }
        if (on) _state.update { it.copy(mutedL = false, mutedR = false) }
        _state.update { it.copy(finding = on) }
        request(id)
    }

    fun setMute(left: Boolean, right: Boolean) {
        _state.update { it.copy(mutedL = left, mutedR = right) }
        send(Commands.fmgMuteEarbud(left, right))
    }

    fun startFitTest(on: Boolean) {
        _state.update { it.copy(fitTestRunning = on, fitTest = if (on) null else it.fitTest) }
        send(Commands.setBool(MsgId.CHECK_THE_FIT_OF_EARBUDS, on))
    }

    fun runSelfTest() { _state.update { it.copy(selfTest = null, notice = "Running self test…") }; request(MsgId.SELF_TEST) }
    fun pairingMode() { request(MsgId.PAIRING_MODE); notice("Pairing mode requested. The earbuds disconnect and can be paired with another device.") }
    fun factoryReset() { request(MsgId.RESET); notice("Resetting…") }
    fun notice(text: String?) = _state.update { it.copy(notice = text) }

    /** Asks for the read-only details shown on the device info screen (like the original's System info page). */
    fun requestInfo() {
        val s = _state.value
        request(MsgId.VERSION_INFO)
        request(MsgId.DEBUG_SERIAL_NUMBER)
        if (s.supports(Feature.BatteryType)) request(MsgId.BATTERY_TYPE)
        if (s.supports(Feature.BuildInfo)) request(MsgId.DEBUG_BUILD_INFO)
        if (s.supports(Feature.DebugSku)) request(MsgId.DEBUG_SKU)
        if (s.supports(Feature.CradleSerialNumber)) request(MsgId.CRADLE_SERIAL_NUMBER)
    }

    fun onLink(link: Link, name: String = "", spec: DeviceSpec? = null, message: String? = null) {
        if (link != Link.Connected) managerInfoSent = false
        _state.update {
            if (link == Link.Idle || link == Link.Connecting && spec == null) it.copy(link = link, message = message, finding = false, fitTestRunning = false)
            else BudsState(link = link, model = spec?.model, spec = spec, deviceName = name, message = message)
        }
    }

    private fun info(f: (DeviceInfo) -> DeviceInfo) = _state.update { it.copy(info = f(it.info)) }

    fun onMessage(msg: SppMessage, spec: DeviceSpec) {
        try {
            when (msg.id) {
                MsgId.STATUS_UPDATED -> StatusUpdate.decode(msg, spec).let { s ->
                    _state.update { it.copy(batteryL = s.batteryL, batteryR = s.batteryR, batteryCase = s.batteryCase.takeIf { c -> c > 0 } ?: it.batteryCase,
                        placementL = s.placementL, placementR = s.placementR) }
                }
                MsgId.EXTENDED_STATUS_UPDATED -> {
                    val e = ExtendedStatusFull.decode(msg, spec)
                    val nc = when {
                        spec.supports(Feature.NoiseControl, e.revision) -> e.noiseControlMode
                        e.noiseCancelling -> NoiseControlMode.NoiseReduction
                        e.ambientSoundEnabled -> NoiseControlMode.AmbientSound
                        else -> NoiseControlMode.Off
                    }
                    _state.update { it.copy(ext = e, batteryL = e.batteryL, batteryR = e.batteryR,
                        batteryCase = e.batteryCase.takeIf { c -> c > 0 } ?: it.batteryCase,
                        placementL = e.placementL, placementR = e.placementR, noiseControl = nc) }
                    if (!managerInfoSent) { managerInfoSent = true; send(ManagerInfo.message(Build.VERSION.SDK_INT)) }
                }
                MsgId.NOISE_CONTROLS_UPDATE -> {
                    val m = NoiseControlUpdate.decode(msg).mode
                    _state.update { it.copy(noiseControl = m, ext = it.ext?.copy(noiseControlMode = m)) }
                }
                MsgId.AMBIENT_MODE_UPDATED -> AmbientModeUpdate.decode(msg).let { u ->
                    _state.update { it.copy(ext = it.ext?.copy(ambientSoundEnabled = u.enabled),
                        noiseControl = if (u.enabled) NoiseControlMode.AmbientSound else if (it.noiseControl == NoiseControlMode.AmbientSound) NoiseControlMode.Off else it.noiseControl) }
                }
                MsgId.NOISE_REDUCTION_MODE_UPDATE -> NoiseReductionModeUpdate.decode(msg).let { u ->
                    _state.update { it.copy(ext = it.ext?.copy(noiseCancelling = u.enabled),
                        noiseControl = if (u.enabled) NoiseControlMode.NoiseReduction else if (it.noiseControl == NoiseControlMode.NoiseReduction) NoiseControlMode.Off else it.noiseControl) }
                }
                MsgId.AMBIENT_VOLUME -> AmbientVolume.decode(msg).let { v ->
                    _state.update { it.copy(ext = it.ext?.copy(ambientSoundVolume = v.ambientVolume)) }
                }
                MsgId.TOUCH_UPDATED -> TouchUpdate.decode(msg).let { t -> _state.update { it.copy(ext = it.ext?.copy(touchpadLock = t.touchpadLocked)) } }
                MsgId.MUTE_EARBUD_STATUS_UPDATED -> MuteUpdate.decode(msg).let { m -> _state.update { it.copy(mutedL = m.leftMuted, mutedR = m.rightMuted) } }
                MsgId.FIND_MY_EARBUDS_STOP -> _state.update { it.copy(finding = false) }
                MsgId.CHECK_THE_FIT_OF_EARBUDS_RESULT -> FitTestResult.decode(msg).let { r -> _state.update { it.copy(fitTest = r, fitTestRunning = false) } }
                MsgId.SELF_TEST -> SelfTest.decode(msg).let { r -> _state.update { it.copy(selfTest = r, notice = null) } }
                MsgId.RESET -> ResetResponse.decode(msg).let { r ->
                    notice(if (r.resultCode == 0) "Factory reset done. The earbuds will restart." else "Reset failed (code ${r.resultCode}).")
                }
                MsgId.VERSION_INFO -> VersionInfo.decode(msg, spec).let { v -> info { it.copy(version = v) } }
                MsgId.DEBUG_SERIAL_NUMBER -> DebugSerialNumber.decode(msg).let { v -> info { it.copy(serial = v) } }
                MsgId.BATTERY_TYPE -> BatteryType.decode(msg).let { v -> info { it.copy(batteryType = v) } }
                MsgId.DEBUG_SKU -> DebugSku.decode(msg).let { v -> info { it.copy(sku = v) } }
                MsgId.CRADLE_SERIAL_NUMBER -> CradleSerialNumber.decode(msg).let { v -> info { it.copy(cradle = v) } }
                MsgId.DEBUG_BUILD_INFO -> DebugBuildInfo.decode(msg).let { v -> info { it.copy(buildInfo = v.buildString) } }
                else -> Unit
            }
        } catch (e: Exception) {
            // A malformed or unexpected message must never take the connection (or the app) down; drop it.
            _diag.value = "Ignored ${msg.id}: ${e.javaClass.simpleName}: ${e.message}"
        }
    }
}
