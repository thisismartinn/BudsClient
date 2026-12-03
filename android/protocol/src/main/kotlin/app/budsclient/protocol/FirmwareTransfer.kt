package app.budsclient.protocol

import java.util.concurrent.CopyOnWriteArrayList

/** Pluggable timer source so tests can drive the FOTA timeouts deterministically. */
interface FotaScheduler {
    /** Runs [task] once after [delayMs]. The returned handle cancels it (no-op if already run). */
    fun schedule(delayMs: Long, task: () -> Unit): FotaTimerHandle
}

fun interface FotaTimerHandle { fun cancel() }

/** Default [FotaScheduler] backed by a daemon [java.util.Timer]. */
class JavaTimerFotaScheduler : FotaScheduler {
    private val timer = java.util.Timer("fota-timeouts", true)
    override fun schedule(delayMs: Long, task: () -> Unit): FotaTimerHandle {
        val t = object : java.util.TimerTask() { override fun run() = task() }
        timer.schedule(t, delayMs)
        return FotaTimerHandle { t.cancel() }
    }
    /** Stops the underlying thread. */
    fun shutdown() = timer.cancel()
}

/**
 * Callbacks of [FirmwareTransfer] (the events of the C# FirmwareTransferManager). All methods default to no-ops.
 * Callbacks run synchronously on the thread that caused them (the caller of [FirmwareTransfer.onMessage]/start/cancel,
 * or the scheduler thread for timeouts) while the transfer's internal lock is held: do not block, post to your UI thread.
 */
interface FirmwareTransferListener {
    fun onStateChanged(state: FirmwareTransfer.State) {}
    /** FOTA_UPDATE percent report from the device (copy progress). */
    fun onProgress(progress: FirmwareProgress) {}
    fun onMtuChanged(mtu: Int) {}
    fun onCurrentSegmentIdChanged(segmentId: Int) {}
    fun onCurrentBlockChanged(block: FirmwareBlockChanged) {}
    /**
     * Transfer failed. As in the C#, the transfer has already been reset ([FirmwareTransfer.cancel], incl.
     * [onReconnectRequested]) when this is called.
     */
    fun onError(error: FirmwareTransferException) {}
    /**
     * Transfer complete (FOTA_UPDATE state 0 or FOTA_RESULT 0); the device now flashes on its own. Called *before* the
     * transfer resets itself (C# order: Finished, then Cancel()).
     */
    fun onFinished() {}
    /**
     * The C# Cancel() always ends with `DisconnectAsync(); Task.Delay(100); ConnectAsync()`. Since this class is decoupled
     * from Bluetooth, it asks the app to do that here (disconnect, wait ~100 ms, reconnect). Called on every reset:
     * error, finish, explicit cancel.
     */
    fun onReconnectRequested() {}
    /** Debug log lines (the C# Log.Debug calls). */
    fun onLog(message: String) {}
}

/**
 * Port of GalaxyBudsClient/Message/FirmwareTransferManager.cs, decoupled from Bluetooth.
 *
 * Usage: create, add a listener, call [start]; feed *every* received [SppMessage] to [onMessage]; call [onDisconnected]
 * when the SPP link drops and [cancel] when the user aborts or a Bluetooth error happens. Outgoing messages are passed
 * to [send] (encode them with the same [spec]).
 *
 * Protocol (driven by the device):
 *  1. -> FOTA_OPEN (request, segment table). Session timeout 20 s.
 *  2. <- FOTA_OPEN result. != 0: SessionFail; == 0: control timeout 20 s.
 *  3. <- FOTA_CONTROL SendMtu(mtu<=650)      -> FOTA_CONTROL (response) SendMtu echo; control timeout stopped.
 *     <- FOTA_CONTROL ReadyToDownload(seg)   -> FOTA_CONTROL (response) ReadyToDownload echo; current segment = seg.
 *  4. <- FOTA_DOWNLOAD_DATA(offset, n)       -> n x FOTA_DOWNLOAD_DATA (response, fragment) of mtu bytes each.
 *  5. <- FOTA_UPDATE percent                 -> progress.
 *     <- FOTA_UPDATE state change            -> FOTA_UPDATE (response, [1]); state 0: finished, else CopyFail.
 *     <- FOTA_RESULT                         -> FOTA_RESULT (response, [1]); result 0: finished, else VerifyFail.
 *
 * Every error resets the transfer (C#: the manager's own Error handler calls Cancel()).
 *
 * @throws IllegalArgumentException if [spec] does not support firmware updates at all (the C# UI never offers FOTA
 *   for such devices; the original Buds' legacy 1-byte frame size cannot carry FOTA packets).
 */
class FirmwareTransfer(
    val spec: DeviceSpec,
    val binary: FirmwareBinary,
    private val send: (SppMessage) -> Unit,
    private val scheduler: FotaScheduler = JavaTimerFotaScheduler(),
    val sessionTimeoutMs: Long = DEFAULT_TIMEOUT_MS,
    val controlTimeoutMs: Long = DEFAULT_TIMEOUT_MS,
) {
    enum class State { Ready, InitializingSession, Uploading }

    companion object {
        /** C#: `new Timer(20000)` for both session and control timeouts. */
        const val DEFAULT_TIMEOUT_MS = 20_000L
    }

    private val lock = Any()
    private val listeners = CopyOnWriteArrayList<FirmwareTransferListener>()

    fun addListener(l: FirmwareTransferListener) { listeners += l }
    fun removeListener(l: FirmwareTransferListener) { listeners -= l }

    init {
        require(spec.supports(Feature.FirmwareUpdates) && !spec.supports(Feature.SppLegacyMessageHeader)) {
            "${spec.model} does not support firmware updates"
        }
    }

    // --- state (C# fields) ---
    @Volatile var state: State = State.Ready
        private set
    /** C#: `_binary != null`. Messages are only processed while active. */
    @Volatile private var active = false
    @Volatile var mtuSize: Int = 0
        private set
    @Volatile var currentSegment: Int = 0
        private set
    @Volatile var currentProgress: Int = 0
        private set
    /** Offset of the last DOWNLOAD_DATA packet sent (C# `_lastSegmentOffset`; informational). */
    @Volatile var lastSegmentOffset: Long = 0
        private set
    /** Whether the last DOWNLOAD_DATA packet sent was flagged as last fragment (C# `_lastFragment`; informational). */
    @Volatile var lastFragment: Boolean = false
        private set

    private val sessionTimeout = Timeout(sessionTimeoutMs) {
        raiseError(FirmwareTransferException(FirmwareTransferException.Code.SessionTimeout,
            FirmwareTransferException.MSG_SESSION_TIMEOUT))
    }
    private val controlTimeout = Timeout(controlTimeoutMs) {
        raiseError(FirmwareTransferException(FirmwareTransferException.Code.ControlTimeout,
            FirmwareTransferException.MSG_CONTROL_TIMEOUT))
    }

    fun isInProgress(): Boolean = state != State.Ready

    /**
     * Port of Install(binary). The C# "not connected" pre-check is the caller's job (report
     * [FirmwareTransferException.MSG_CONNECTION_PRECHECK] yourself). If a transfer is already in progress this raises an
     * InProgress error, which - exactly like the C# - also cancels the running transfer.
     */
    fun start(): Unit = synchronized(lock) {
        if (state != State.Ready) {
            raiseError(FirmwareTransferException(FirmwareTransferException.Code.InProgress, FirmwareTransferException.MSG_PENDING))
            return
        }
        mtuSize = 0
        currentSegment = 0
        lastSegmentOffset = 0
        lastFragment = false
        currentProgress = 0
        active = true

        setState(State.InitializingSession)

        // The lock is held across send + timer start, so a fast reply processed on another thread cannot run
        // before the session timeout is armed (a theoretical race in the C#).
        if (!sendSafely(SppMessage(MsgId.FOTA_OPEN, MsgType.Request, binary.serializeTable()))) return
        sessionTimeout.start()
    }

    /**
     * Port of Cancel(): resets all state, stops the timeouts and asks the app to reconnect
     * ([FirmwareTransferListener.onReconnectRequested]). Like the C#, this does not send anything to the device.
     */
    fun cancel(): Unit = synchronized(lock) {
        active = false
        mtuSize = 0
        currentSegment = 0
        lastSegmentOffset = 0
        lastFragment = false

        setState(State.Ready)

        sessionTimeout.stop()
        controlTimeout.stop()

        listeners.forEach { it.onReconnectRequested() }
    }

    /** Port of the BluetoothImpl.Disconnected handler: raises a Disconnected error if a transfer is active. */
    fun onDisconnected(): Unit = synchronized(lock) {
        if (active) {
            log("Disconnected. Transfer cancelled")
            raiseError(FirmwareTransferException(FirmwareTransferException.Code.Disconnected, FirmwareTransferException.MSG_CONNECTION))
        }
    }

    /** Feed every received message here. Messages are ignored unless a transfer is active; undecodable FOTA messages are dropped (as in the C#). */
    fun onMessage(msg: SppMessage): Unit = synchronized(lock) {
        if (!active) return
        try {
            handle(msg)
        } catch (e: InvalidPacketException) {
            // C#: decoder exception is logged by BluetoothImpl.ProcessDataBlock and the message is dropped.
            log("Dropped undecodable ${msg.id}: ${e.message}")
        } catch (e: RuntimeException) {
            // C#: an exception here escapes an `async void` handler (would crash the app). We fail the transfer instead.
            raiseError(FirmwareTransferException(FirmwareTransferException.Code.Unknown, e.toString(), e))
        }
    }

    // ------------------------------------------------------------------------------------------------------------------

    private fun handle(msg: SppMessage) {
        when (msg.id) {
            MsgId.FOTA_OPEN -> {
                val session = FotaSession.decode(msg)
                log("Session result is ${session.resultCode}")
                sessionTimeout.stop()
                if (session.resultCode != 0) {
                    raiseError(FirmwareTransferException(FirmwareTransferException.Code.SessionFail,
                        FirmwareTransferException.MSG_SESSION.format(session.resultCode)))
                } else {
                    controlTimeout.start()
                }
            }
            MsgId.FOTA_CONTROL -> {
                val control = FotaControl.decode(msg)
                log("Control block has CID: ${control.controlId}")
                when (control.controlIdRaw) {
                    FirmwareConstants.ControlId.SendMtu.id -> {
                        controlTimeout.stop()
                        mtuSize = control.mtuSize
                        listeners.forEach { it.onMtuChanged(control.mtuSize) }
                        if (!sendSafely(FotaEncoders.control(FirmwareConstants.ControlId.SendMtu, control.mtuSize))) return
                        log("MTU size set to ${control.mtuSize}")
                    }
                    FirmwareConstants.ControlId.ReadyToDownload.id -> {
                        currentSegment = control.id
                        listeners.forEach { it.onCurrentSegmentIdChanged(control.id) }
                        if (!sendSafely(FotaEncoders.control(FirmwareConstants.ControlId.ReadyToDownload, control.id))) return
                        log("Ready to download segment ${control.id}")
                    }
                }
            }
            MsgId.FOTA_DOWNLOAD_DATA -> {
                val download = FotaDownloadDataRequest.decode(msg)
                setState(State.Uploading)

                val segment = binary.getSegmentById(currentSegment)
                val base = download.receivedOffset.toInt()
                val block = FirmwareBlockChanged(currentSegment, base, base + mtuSize * download.requestPacketNumber,
                    download.requestPacketNumber, segment?.size?.toInt() ?: 0, segment?.crc32?.toInt() ?: 0)
                listeners.forEach { it.onCurrentBlockChanged(block) }

                for (i in 0 until download.requestPacketNumber) {
                    val offset = base + mtuSize * i
                    // Build the packet first: the C# would throw from Array.Copy before sending a truncated segment.
                    val packet = FotaEncoders.downloadData(binary, currentSegment, offset, mtuSize)
                    lastFragment = FotaEncoders.isLastFragment(binary, currentSegment, offset, mtuSize)
                    lastSegmentOffset = offset.toLong()
                    if (!sendSafely(packet)) return
                    if (!active) return
                }
            }
            MsgId.FOTA_UPDATE -> {
                val update = FotaUpdate.decode(msg)
                when (update.updateIdRaw) {
                    FirmwareConstants.UpdateId.Percent.id -> {
                        currentProgress = update.percent
                        val estimated = estimateBytes(binary.totalSize, currentProgress)
                        listeners.forEach { it.onProgress(FirmwareProgress(currentProgress, estimated, binary.totalSize)) }
                        log("Copy progress: ${update.percent}% ($estimated/${binary.totalSize} bytes)")
                    }
                    FirmwareConstants.UpdateId.StateChange.id -> {
                        if (!sendSafely(SppMessage(MsgId.FOTA_UPDATE, MsgType.Response, byteArrayOf(1)))) return
                        log("State changed: ${update.state}, result code: ${update.resultCode}")
                        if (update.state == 0) {
                            log("Transfer complete (FOTA_STATE_CHANGE). The device will now proceed with the flashing process on its own.")
                            listeners.forEach { it.onFinished() }
                            cancel()
                        } else {
                            log("Copy failed, result code: ${update.resultCode}")
                            raiseError(FirmwareTransferException(FirmwareTransferException.Code.CopyFail,
                                FirmwareTransferException.MSG_COPY.format(update.resultCode)))
                        }
                    }
                }
            }
            MsgId.FOTA_RESULT -> {
                val result = FotaResult.decode(msg)
                if (!sendSafely(SppMessage(MsgId.FOTA_RESULT, MsgType.Response, byteArrayOf(1)))) return
                log("Finished. Result: ${result.result}, error code: ${result.errorCode}")
                if (result.result == 0) {
                    log("Transfer complete (FOTA_RESULT). The device will now proceed with the flashing process on its own.")
                    listeners.forEach { it.onFinished() }
                    cancel()
                } else {
                    raiseError(FirmwareTransferException(FirmwareTransferException.Code.VerifyFail,
                        FirmwareTransferException.MSG_VERIFY.format(result.errorCode)))
                }
            }
            else -> Unit
        }
    }

    private fun setState(value: State) {
        val old = state
        state = value
        if (old != value) {
            log("Status changed to $value")
            listeners.forEach { it.onStateChanged(value) }
        }
    }

    /** C# Error event: the manager's own handler (registered first) cancels, then the UI handler runs. */
    private fun raiseError(error: FirmwareTransferException): Unit = synchronized(lock) {
        log("Error: ${error.message}")
        cancel()
        listeners.forEach { it.onError(error) }
    }

    /**
     * C#: BluetoothImpl.SendAsync swallows BluetoothException and raises BluetoothError, whose handler in the manager
     * calls Cancel(). Here a throwing [send] is reported as a Disconnected error (which also cancels). Returns false on failure.
     */
    private fun sendSafely(msg: SppMessage): Boolean = try {
        send(msg)
        true
    } catch (e: Exception) {
        log("Send failed: $e")
        if (active) raiseError(FirmwareTransferException(FirmwareTransferException.Code.Disconnected,
            FirmwareTransferException.MSG_CONNECTION, e))
        false
    }

    private fun log(message: String) = listeners.forEach { it.onLog("FirmwareTransfer: $message") }

    /**
     * Mirrors System.Timers.Timer semantics as used by the C#: Start() on a running timer does not restart it,
     * Stop() disarms. (The C# timer auto-resets, but every elapse raises an error which stops it, so one-shot is equivalent.)
     */
    private inner class Timeout(private val delayMs: Long, private val onElapsed: () -> Unit) {
        private var handle: FotaTimerHandle? = null
        private var generation = 0

        fun start(): Unit = synchronized(lock) {
            if (handle != null) return
            val gen = ++generation
            handle = scheduler.schedule(delayMs) {
                synchronized(lock) {
                    if (gen != generation || handle == null) return@synchronized // stopped meanwhile
                    handle = null
                    onElapsed()
                }
            }
        }

        fun stop(): Unit = synchronized(lock) {
            handle?.cancel()
            handle = null
            generation++
        }
    }
}

/**
 * C#: `(long)Math.Round(TotalSize * (percent / 100f))` - single-precision product, then banker's rounding
 * (MidpointRounding.ToEven) in double.
 */
internal fun estimateBytes(totalSize: Long, percent: Int): Long =
    Math.rint((totalSize.toFloat() * (percent / 100f)).toDouble()).toLong()
