package app.budsclient.protocol

/*
 * Ports of the simple decoders under GalaxyBudsClient/Message/Decoder/. Every decode() throws only
 * InvalidPacketException on short/malformed payloads; where the C# caught errors, partial results are kept.
 */

private fun ascii(bytes: ByteArray, from: Int = 0, len: Int = bytes.size - from): String {
    val sb = StringBuilder(len)
    for (i in from until from + len) { val c = bytes[i].toInt() and 0xFF; sb.append(if (c < 0x80) c.toChar() else '?') }
    return sb.toString()
}
private fun hexUpper(v: Int) = Integer.toHexString(v).uppercase()
private fun hexLower(v: Int) = Integer.toHexString(v)
private fun macString(r: PayloadReader, start: Int) = (0 until 6).joinToString(":") { "%02X".format(r.at(start + it)) }
private fun tooShort(what: String): Nothing = throw InvalidPacketException(InvalidPacketException.Code.OutOfRange, "$what: payload too short")

private val SW_MONTH = "ABCDEFGHIJKL".map { it.toString() }
private val SW_REL_VER = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".map { it.toString() }
private val SW_YEAR = "OPQRSTUVWXYZ".map { it.toString() }
private val SW_VER = listOf("E", "U")

/** VERSION_INFO (port of DebugModeVersionDecoder). */
data class VersionInfo(
    val leftHardwareVersion: String,
    val rightHardwareVersion: String,
    val leftSoftwareVersion: String,
    val rightSoftwareVersion: String,
    val leftTouchSoftwareVersion: String,
    val rightTouchSoftwareVersion: String,
) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec): VersionInfo = guardDecode("VERSION_INFO") {
            val r = PayloadReader(msg.payload)
            fun sw(start: Int): String {
                val swVar = if (r.at(start) == 0) "E" else "U"
                val year = (r.at(start + 1) and 0xF0) shr 4
                val month = r.at(start + 1) and 0x0F
                val rel = r.at(start + 2)
                var relStr = if (rel < SW_REL_VER.size) SW_REL_VER[rel] else ""
                if (spec.model == Model.Buds) relStr = if (rel <= 15) hexUpper(rel) else SW_REL_VER[rel - 16]
                val pre = spec.model.buildPrefix.trimStart('R')
                return "R" + pre + "XX" + swVar + "0A" + SW_YEAR[year] + SW_MONTH[month] + relStr
            }
            VersionInfo(
                "rev" + hexUpper((r.at(0) and 0xF0) shr 4) + "." + hexUpper(r.at(0) and 0x0F),
                "rev" + hexUpper((r.at(1) and 0xF0) shr 4) + "." + hexUpper(r.at(1) and 0x0F),
                sw(2), sw(5), hexLower(r.at(8)), hexLower(r.at(9)),
            )
        }
    }
}

/** DEBUG_SERIAL_NUMBER: two 11-byte ASCII serials. */
data class DebugSerialNumber(val leftSerialNumber: String, val rightSerialNumber: String) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): DebugSerialNumber {
            if (msg.payload.size < 22) tooShort("DEBUG_SERIAL_NUMBER")
            return DebugSerialNumber(ascii(msg.payload, 0, 11), ascii(msg.payload, 11, 11))
        }
    }
}

/** BATTERY_TYPE: two 2-byte ASCII battery types. */
data class BatteryType(val leftBatteryType: String, val rightBatteryType: String) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): BatteryType {
            if (msg.payload.size < 4) tooShort("BATTERY_TYPE")
            return BatteryType(ascii(msg.payload, 0, 2), ascii(msg.payload, 2, 2))
        }
    }
}

/** Parameters of an acknowledged message (C# IAckParameter implementations). */
sealed interface AckParameter {
    /** SimpleAckParameter: boolean or byte value (already un-inverted for call path / seamless connection). */
    data class Simple(val value: Int) : AckParameter
    data class TouchAndHoldNoiseControls(
        val leftActiveNoiseCanceling: Boolean = false,
        val leftAmbientSound: Boolean = false,
        val leftOff: Boolean = false,
        val activeNoiseCanceling: Boolean = false,
        val ambientSound: Boolean = false,
        val off: Boolean = false,
    ) : AckParameter
    data class CustomizeSound(
        val customizeSoundOn: Boolean = false,
        val leftLevel: Int = 0,
        val rightLevel: Int = 0,
        val tone: Int = 0,
        val conversationBoost: Boolean = false,
        val noiseReductionLevel: Int = 0,
    ) : AckParameter
    data class LockTouchpad(
        val touchpadLock: Boolean = false,
        val tapOn: Boolean = false,
        val doubleTapOn: Boolean = false,
        val tripleTapOn: Boolean = false,
        val touchAndHoldOn: Boolean = false,
        val forCallDoubleTap: Boolean = false,
        val forCallTouchAndHold: Boolean = false,
        val swipeOn: Boolean = false,
        val supportsAdvancedTouchLock: Boolean = false,
        /** Buds4+ only */
        val lighting: Int? = null,
        /** Buds4+ only */
        val quickLaunchAdvanced: Int? = null,
    ) : AckParameter
    /** Raw touch-map bytes; convert with [DeviceSpec.touchMap]. */
    data class SetTouchpadOption(val leftOption: Int, val rightOption: Int) : AckParameter
    data class MuteEarbud(val leftMute: Boolean, val rightMute: Boolean) : AckParameter
}

/**
 * UNIVERSAL_MSG_ID_ACKNOWLEDGEMENT. [rawId] is the acknowledged message id; [id] is its [MsgId] (UNKNOWN_0 for ids
 * missing from the generated enum, e.g. 130 CUSTOMIZE_AMBIENT_SOUND, 131 NOISE_REDUCTION_LEVEL, 133 ADJUST_SOUND_SYNC).
 * [parameters] is null for unhandled ids or when the payload was shorter than expected (as in the C#).
 */
data class Acknowledgement(val rawId: Int, val rawParameters: ByteArray, val parameters: AckParameter?) {
    val id: MsgId get() = MsgId.from(rawId)

    override fun equals(other: Any?) = other is Acknowledgement && rawId == other.rawId &&
        rawParameters.contentEquals(other.rawParameters) && parameters == other.parameters
    override fun hashCode() = 31 * (31 * rawId + rawParameters.contentHashCode()) + parameters.hashCode()

    companion object {
        private val SIMPLE = setOf(
            MissingMsgIds.ADJUST_SOUND_SYNC, MsgId.SET_SIDETONE.id, MsgId.SET_ANC_WITH_ONE_EARBUD.id, MsgId.NECK_POSTURE_SET.id,
            MsgId.EXTRA_CLEAR_SOUND_CALL.id, MsgId.OUTSIDE_DOUBLE_TAP.id, MsgId.EXTRA_HIGH_AMBIENT.id, MsgId.SET_VOICE_WAKE_UP.id,
            MsgId.PASS_THROUGH.id, MsgId.AMBIENT_VOLUME.id, MsgId.NOISE_CONTROLS.id, MissingMsgIds.NOISE_REDUCTION_LEVEL,
            MsgId.SET_NOISE_REDUCTION.id, MsgId.EQUALIZER.id, MsgId.TAP_TEST_MODE.id, MsgId.SET_SPEAK_SEAMLESSLY.id,
            MsgId.SET_DETECT_CONVERSATIONS.id, MsgId.SET_DETECT_CONVERSATIONS_DURATION.id, MsgId.ADAPTIVE_EQ_VOLUME_CONTROL.id,
            MsgId.UASC_SIREN_DETECT.id, MsgId.PAUSE_MEDIA_WHEN_ONE_BUD_REMOVED.id,
        )

        /** [revision] = current extended-status revision, used for NoiseControlModeDualSide (null = assume supported). */
        fun decode(msg: SppMessage, spec: DeviceSpec, revision: Int? = null): Acknowledgement {
            val p = msg.payload
            if (p.isEmpty()) tooShort("ACKNOWLEDGEMENT")
            val rawId = p[0].toInt() and 0xFF
            val raw = p.copyOfRange(1, p.size)
            val r = PayloadReader(p, 1)
            val params: AckParameter? = try {
                when (rawId) {
                    in SIMPLE -> AckParameter.Simple(r.at(1))
                    MsgId.SET_CALL_PATH_CONTROL.id, MsgId.SET_SEAMLESS_CONNECTION.id -> AckParameter.Simple(if (r.at(1) == 0) 1 else 0)
                    MsgId.SET_TOUCH_AND_HOLD_NOISE_CONTROLS.id -> {
                        if (spec.model.ordinal >= Model.Buds3.ordinal) AckParameter.TouchAndHoldNoiseControls()
                        else {
                            var la = false; var lamb = false; var loff = false
                            if (spec.supports(Feature.NoiseControlModeDualSide, revision)) { la = r.bool(); lamb = r.bool(); loff = r.bool() }
                            AckParameter.TouchAndHoldNoiseControls(la, lamb, loff, r.bool(), r.bool(), r.bool())
                        }
                    }
                    MissingMsgIds.CUSTOMIZE_AMBIENT_SOUND -> {
                        // C# swallows EndOfStream inside the parameter: keep the fields read so far
                        val v = IntArray(6); var n = 0
                        while (n < 6 && !r.eof) v[n++] = r.u8()
                        AckParameter.CustomizeSound(v[0] != 0, v[1], v[2], v[3], v[4] != 0, v[5])
                    }
                    MsgId.LOCK_TOUCHPAD.id -> lockAck(r, spec)
                    MsgId.SET_TOUCHPAD_OPTION.id -> AckParameter.SetTouchpadOption(r.u8(), r.u8())
                    MsgId.MUTE_EARBUD.id -> AckParameter.MuteEarbud(r.bool(), r.bool())
                    else -> null
                }
            } catch (e: InvalidPacketException) { null }
            return Acknowledgement(rawId, raw, params)
        }

        private fun lockAck(r: PayloadReader, spec: DeviceSpec): AckParameter.LockTouchpad {
            val v = mutableListOf<Int>()
            fun readAll(n: Int) { while (v.size < n && !r.eof) v += r.u8() }
            fun bo(i: Int) = v.getOrNull(i)?.let { it != 0 } ?: false
            if (spec.model.ordinal >= Model.Buds4.ordinal) {
                // [0] master, [1] single, [2] double, [3] triple, [4] hold, [5] dbl call, [6] hold call, [7] swipe, [8] lighting, [9] quick launch
                readAll(10)
                return AckParameter.LockTouchpad(
                    tapOn = bo(1), doubleTapOn = bo(2), tripleTapOn = bo(3), touchAndHoldOn = bo(4),
                    forCallDoubleTap = bo(5), forCallTouchAndHold = bo(6), swipeOn = bo(7),
                    lighting = v.getOrNull(8), quickLaunchAdvanced = v.getOrNull(9), supportsAdvancedTouchLock = v.size >= 10,
                )
            }
            val lock = r.bool() // C#: outside the try; a missing byte drops the whole parameter
            readAll(6)
            return AckParameter.LockTouchpad(
                touchpadLock = lock, tapOn = bo(0), doubleTapOn = bo(1), tripleTapOn = bo(2), touchAndHoldOn = bo(3),
                forCallDoubleTap = bo(4), forCallTouchAndHold = bo(5), supportsAdvancedTouchLock = v.size >= 6,
            )
        }
    }
}

/** CHECK_THE_FIT_OF_EARBUDS_RESULT (port of FitTestDecoder). */
data class FitTestResult(val left: Result, val right: Result) {
    enum class Result(val id: Int) { Bad(0), Good(1), TestFailed(2);
        companion object { fun from(v: Int) = entries.firstOrNull { it.id == v } ?: TestFailed } }
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): FitTestResult {
            val r = PayloadReader(msg.payload)
            return FitTestResult(Result.from(r.at(0)), Result.from(r.at(1)))
        }
    }
}

/** SELF_TEST: true = check passed (bit clear). */
data class SelfTest(
    val allChecks: Boolean,
    val allLeftAccelerator: Boolean,
    val allRightAccelerator: Boolean,
    val hardwareVersion: Boolean,
    val softwareVersion: Boolean,
    val touchFirmwareVersion: Boolean,
    val leftSerialNo: Boolean,
    val rightSerialNo: Boolean,
    val leftBluetoothAddress: Boolean,
    val rightBluetoothAddress: Boolean,
    val leftAcceleratorX: Boolean,
    val leftAcceleratorY: Boolean,
    val leftAcceleratorZ: Boolean,
    val rightAcceleratorX: Boolean,
    val rightAcceleratorY: Boolean,
    val rightAcceleratorZ: Boolean,
    val leftProximity: Boolean,
    val rightProximity: Boolean,
    val leftThermistor: Boolean,
    val rightThermistor: Boolean,
    val leftAdcSoc: Boolean,
    val leftAdcVCell: Boolean,
    val leftAdcCurrent: Boolean,
    val rightAdcSoc: Boolean,
    val rightAdcVCell: Boolean,
    val rightAdcCurrent: Boolean,
    val leftHall: Boolean,
    val rightHall: Boolean,
) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): SelfTest {
            val data = PayloadReader(msg.payload).s32(0)
            val ok = BooleanArray(25) { data and (1 shl it) == 0 }
            return SelfTest(
                allChecks = ok.all { it },
                allLeftAccelerator = ok[7] && ok[8] && ok[9],
                allRightAccelerator = ok[10] && ok[11] && ok[12],
                hardwareVersion = ok[0], softwareVersion = ok[1], touchFirmwareVersion = ok[2],
                leftSerialNo = ok[3], rightSerialNo = ok[4], leftBluetoothAddress = ok[5], rightBluetoothAddress = ok[6],
                leftAcceleratorX = ok[7], leftAcceleratorY = ok[8], leftAcceleratorZ = ok[9],
                rightAcceleratorX = ok[10], rightAcceleratorY = ok[11], rightAcceleratorZ = ok[12],
                leftProximity = ok[13], rightProximity = ok[14], leftThermistor = ok[15], rightThermistor = ok[16],
                leftAdcSoc = ok[17], leftAdcVCell = ok[18], leftAdcCurrent = ok[19],
                rightAdcSoc = ok[20], rightAdcVCell = ok[21], rightAdcCurrent = ok[22],
                leftHall = ok[23], rightHall = ok[24],
            )
        }
    }
}

/** DEBUG_GET_ALL_DATA. Fields marked "Buds+ and newer" stay 0 on the original Buds. */
data class DebugGetAllData(
    val hardwareVersion: String,
    val softwareVersion: String,
    val localBluetoothAddress: String,
    val peerBluetoothAddress: String,
    val touchSoftwareVersion: String,
    val leftAcceleratorX: Int,
    val leftAcceleratorY: Int,
    val leftAcceleratorZ: Int,
    val rightAcceleratorX: Int,
    val rightAcceleratorY: Int,
    val rightAcceleratorZ: Int,
    val leftProximity: Int,
    val rightProximity: Int,
    /** °C */ val leftThermistor: Double,
    /** °C */ val rightThermistor: Double,
    /** % */ val leftAdcSoc: Double,
    /** V */ val leftAdcVCell: Double,
    /** mA */ val leftAdcCurrent: Double,
    /** % */ val rightAdcSoc: Double,
    /** V */ val rightAdcVCell: Double,
    /** mA */ val rightAdcCurrent: Double,
    val leftHall: String,
    val rightHall: String,
    // Buds+ and newer
    val leftProximityOffset: Int = 0,
    val rightProximityOffset: Int = 0,
    val msgVersion: Int = 0,
    val leftTspAbs: Int = 0,
    val rightTspAbs: Int = 0,
    val leftTspDiff0: Int = 0,
    val leftTspDiff1: Int = 0,
    val leftTspDiff2: Int = 0,
    val rightTspDiff0: Int = 0,
    val rightTspDiff1: Int = 0,
    val rightTspDiff2: Int = 0,
    val leftPr: Int = 0,
    val rightPr: Int = 0,
    val leftWd: Int = 0,
    val rightWd: Int = 0,
    val leftCradleFlag: Int = 0,
    val rightCradleFlag: Int = 0,
    val leftCradleBatt: Int = 0,
    val rightCradleBatt: Int = 0,
) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec): DebugGetAllData = guardDecode("DEBUG_GET_ALL_DATA") {
            val r = PayloadReader(msg.payload)
            val model = spec.model
            val buildPrefix = model.buildPrefix.ifEmpty { "R???" }
            fun hw(i: Int) = "rev" + hexUpper((r.at(i) and 0xF0) shr 4) + "." + hexUpper(r.at(i) and 0x0F)
            /** Returns version string and its length on the wire. */
            fun sw(start: Int): Pair<String, Int> = when (model) {
                Model.Buds -> {
                    val rel = r.at(start + 2)
                    val relStr = if (rel <= 15) hexUpper(rel) else SW_REL_VER[rel - 16]
                    (buildPrefix + "XX" + SW_VER[r.at(start)] + "0A" + SW_YEAR[(r.at(start + 1) and 0xF0) shr 4] +
                        SW_MONTH[r.at(start + 1) and 0x0F] + relStr) to 3
                }
                Model.BudsPlus, Model.BudsLive, Model.BudsPro, Model.Buds2, Model.Buds2Pro, Model.BudsFe, Model.BudsCore -> {
                    val swVar = if (r.at(start) and 1 == 0) "E" else "U"
                    (buildPrefix + "XX" + swVar + "0A" + SW_YEAR[(r.at(start + 1) and 0xF0) shr 4] +
                        SW_MONTH[r.at(start + 1) and 0x0F] + SW_REL_VER[r.at(start + 2)]) to 3
                }
                else -> { // >= Buds3: full 20-byte ASCII firmware string, NULs dropped
                    val bytes = msg.payload.copyOfRange(minOf(start, msg.payload.size), minOf(start + 20, msg.payload.size)).filter { it.toInt() != 0 }.toByteArray()
                    ascii(bytes) to 20
                }
            }
            if (model == Model.Buds) {
                DebugGetAllData(
                    hardwareVersion = hw(0), softwareVersion = sw(1).first,
                    touchSoftwareVersion = "0x" + hexUpper(r.at(4)),
                    localBluetoothAddress = macString(r, 5), peerBluetoothAddress = macString(r, 11),
                    leftAcceleratorX = r.s16(17), leftAcceleratorY = r.s16(19), leftAcceleratorZ = r.s16(21),
                    rightAcceleratorX = r.s16(23), rightAcceleratorY = r.s16(25), rightAcceleratorZ = r.s16(27),
                    leftProximity = r.s16(29), rightProximity = r.s16(31),
                    leftThermistor = r.f64(33), rightThermistor = r.f64(41),
                    leftAdcSoc = r.f64(49), leftAdcVCell = r.f64(57), leftAdcCurrent = r.f64(65),
                    rightAdcSoc = r.f64(73), rightAdcVCell = r.f64(81), rightAdcCurrent = r.f64(89),
                    leftHall = hexLower(r.at(97)) + " " + hexLower(r.at(98)),
                    rightHall = hexLower(r.at(99)) + " " + hexLower(r.at(100)),
                )
            } else {
                val (swVersion, n) = sw(2)
                DebugGetAllData(
                    msgVersion = r.at(0), hardwareVersion = hw(1), softwareVersion = swVersion,
                    touchSoftwareVersion = "0x" + hexUpper(r.at(n + 2)),
                    localBluetoothAddress = macString(r, n + 3), peerBluetoothAddress = macString(r, n + 9),
                    leftAcceleratorX = r.s16(n + 15), leftAcceleratorY = r.s16(n + 17), leftAcceleratorZ = r.s16(n + 19),
                    rightAcceleratorX = r.s16(n + 21), rightAcceleratorY = r.s16(n + 23), rightAcceleratorZ = r.s16(n + 25),
                    leftProximity = r.s16(n + 27), leftProximityOffset = r.s16(n + 29),
                    rightProximity = r.s16(n + 31), rightProximityOffset = r.s16(n + 33),
                    leftThermistor = r.s16(n + 35) * 0.1, rightThermistor = r.s16(n + 37) * 0.1,
                    leftAdcSoc = r.s16(n + 39).toDouble(), leftAdcVCell = r.s16(n + 41) * 0.01, leftAdcCurrent = r.s16(n + 43) * -0.1,
                    rightAdcSoc = r.s16(n + 45).toDouble(), rightAdcVCell = r.s16(n + 47) * 0.01, rightAdcCurrent = r.s16(n + 49) * -0.1,
                    leftTspAbs = r.s16(n + 51), rightTspAbs = r.s16(n + 53),
                    leftTspDiff0 = r.s16(n + 55), leftTspDiff1 = r.s16(n + 57), leftTspDiff2 = r.s16(n + 59),
                    rightTspDiff0 = r.s16(n + 61), rightTspDiff1 = r.s16(n + 63), rightTspDiff2 = r.s16(n + 65),
                    leftHall = hexLower(r.at(n + 67)), rightHall = hexLower(r.at(n + 68)),
                    leftPr = r.s16(n + 69), rightPr = r.s16(n + 71), leftWd = r.s16(n + 73), rightWd = r.s16(n + 75),
                    leftCradleFlag = r.at(n + 77), rightCradleFlag = r.at(n + 78),
                    leftCradleBatt = r.at(n + 79), rightCradleBatt = r.at(n + 80),
                )
            }
        }
    }
}

private fun firstByte(msg: SppMessage, what: String): Int =
    if (msg.payload.isEmpty()) tooShort(what) else msg.payload[0].toInt() and 0xFF

/** AMBIENT_MODE_UPDATED. */
data class AmbientModeUpdate(val enabled: Boolean) {
    companion object { fun decode(msg: SppMessage, spec: DeviceSpec? = null) = AmbientModeUpdate(firstByte(msg, "AMBIENT_MODE_UPDATED") == 1) }
}

/** Legacy AMBIENT_VOICE_FOCUS (raw id 133, Buds only). Note: [MsgId.from] currently maps 133 to UNKNOWN_0. */
data class AmbientVoiceFocus(val voiceFocusEnabled: Boolean) {
    companion object { fun decode(msg: SppMessage, spec: DeviceSpec? = null) = AmbientVoiceFocus(firstByte(msg, "AMBIENT_VOICE_FOCUS") == 1) }
}

/** AMBIENT_VOLUME update. */
data class AmbientVolume(val ambientVolume: Int) {
    companion object { fun decode(msg: SppMessage, spec: DeviceSpec? = null) = AmbientVolume(firstByte(msg, "AMBIENT_VOLUME")) }
}

/** NOISE_REDUCTION_MODE_UPDATE. */
data class NoiseReductionModeUpdate(val enabled: Boolean) {
    companion object { fun decode(msg: SppMessage, spec: DeviceSpec? = null) = NoiseReductionModeUpdate(firstByte(msg, "NOISE_REDUCTION_MODE_UPDATE") == 1) }
}

/** RESET response. */
data class ResetResponse(val resultCode: Int) {
    companion object { fun decode(msg: SppMessage, spec: DeviceSpec? = null) = ResetResponse(firstByte(msg, "RESET")) }
}

/** OVERHEAT. */
data class Overheat(val isOverheating: Boolean) {
    companion object { fun decode(msg: SppMessage, spec: DeviceSpec? = null) = Overheat(firstByte(msg, "OVERHEAT") != 0) }
}

/** TOUCH_UPDATED (touchpad lock toggled on the buds). */
data class TouchUpdate(val touchpadLocked: Boolean) {
    companion object { fun decode(msg: SppMessage, spec: DeviceSpec? = null) = TouchUpdate(firstByte(msg, "TOUCH_UPDATED") != 0) }
}

/** SET_IN_BAND_RINGTONE (Buds+ only). */
data class SetInBandRingtone(val status: Int) {
    companion object { fun decode(msg: SppMessage, spec: DeviceSpec? = null) = SetInBandRingtone(firstByte(msg, "SET_IN_BAND_RINGTONE")) }
}

/** MUTE_EARBUD_STATUS_UPDATED. */
data class MuteUpdate(val leftMuted: Boolean, val rightMuted: Boolean) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): MuteUpdate {
            val r = PayloadReader(msg.payload); return MuteUpdate(r.at(0) != 0, r.at(1) != 0)
        }
    }
}

/** Legacy SPP_ROLE_STATE (raw id 115). Note: [MsgId.from] currently maps 115 to UNKNOWN_0. */
data class SppRoleStateUpdate(val sppRoleState: SppRoleState, val device: Devices) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): SppRoleStateUpdate {
            val r = PayloadReader(msg.payload); return SppRoleStateUpdate(SppRoleState.from(r.at(0)), Devices.from(r.at(1)))
        }
    }
}

/** DEBUG_BUILD_INFO: ASCII build string with NULs removed. */
data class DebugBuildInfo(val buildString: String) {
    companion object { fun decode(msg: SppMessage, spec: DeviceSpec? = null) = DebugBuildInfo(ascii(msg.payload).replace("\u0000", "")) }
}

/** FOTA_DEVICE_INFO_SW_VERSION: ASCII software version. */
data class SoftwareVersionOta(val softwareVersion: String) {
    companion object { fun decode(msg: SppMessage, spec: DeviceSpec? = null) = SoftwareVersionOta(ascii(msg.payload)) }
}

/** UNK_BONDED_DEVICES: ASCII content. */
data class BondedDevices(val content: String) {
    companion object { fun decode(msg: SppMessage, spec: DeviceSpec? = null) = BondedDevices(ascii(msg.payload)) }
}

/** VOICE_WAKE_UP_EVENT. */
data class VoiceWakeupEvent(val resultCode: Int, val confidence: Int) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): VoiceWakeupEvent {
            val r = PayloadReader(msg.payload)
            return VoiceWakeupEvent(r.at(0), if (r.size > 1) r.at(1) else 0)
        }
    }
}

/** NOISE_CONTROLS_UPDATE including the optional wearing state (Messages.kt's NoiseControlUpdate drops it). */
data class NoiseControlUpdateFull(val mode: NoiseControlMode, val wearingState: LegacyWearState?) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): NoiseControlUpdateFull {
            val r = PayloadReader(msg.payload)
            return NoiseControlUpdateFull(NoiseControlMode.from(r.at(0)), if (r.size > 1) LegacyWearState.from(r.at(1)) else null)
        }
    }
}

/** RESP (generic response). [result] is null for codes not in SdkEarbudResult. */
data class GenericResponse(val rawMessageId: Int, val rawResultCode: Int, val extraData: Int?) {
    val messageId: MsgId get() = MsgId.from(rawMessageId)
    val result: SdkEarbudResult? get() = SdkEarbudResult.from(rawResultCode)
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): GenericResponse {
            val r = PayloadReader(msg.payload)
            return GenericResponse(r.at(0), r.at(1), if (r.size > 2) r.at(2) else null)
        }
    }
}

/** SET_TOUCHPAD_OTHER_OPTION: which side's custom action was triggered. */
data class SetOtherOption(val optionType: TouchOption) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec): SetOtherOption {
            val v = firstByte(msg, "SET_TOUCHPAD_OTHER_OPTION")
            return SetOtherOption(when {
                spec.model == Model.Buds3Pro && v == 1 -> TouchOption.OtherL // Buds3 Pro reports the side
                spec.model == Model.Buds3Pro && v == 0 -> TouchOption.OtherR
                else -> spec.touchMap.fromByte(v)
            })
        }
    }
}

/** Legacy AMBIENT_WEARING_STATUS_UPDATED (raw id 137, Buds only). Note: [MsgId.from] currently maps 137 to UNKNOWN_0. */
data class AmbientWearingUpdate(val wearState: LegacyWearState, val leftDetectionCount: Int, val rightDetectionCount: Int) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): AmbientWearingUpdate {
            val r = PayloadReader(msg.payload)
            return AmbientWearingUpdate(LegacyWearState.from(r.at(0)), r.s16(1), r.s16(3))
        }
    }
}

/** SOC_BATTERY_CYCLE: big-endian int64 / 10000 per side; >= 150 cycles = bad. */
data class SocBatteryCycle(val leftCycles: Long, val rightCycles: Long) {
    val isLeftBatteryBad get() = leftCycles >= 150
    val isRightBatteryBad get() = rightCycles >= 150
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): SocBatteryCycle {
            val p = msg.payload
            if (p.size < 8) tooShort("SOC_BATTERY_CYCLE")
            fun be(from: Int) = (0 until 8).fold(0L) { acc, i -> (acc shl 8) or (p[from + i].toLong() and 0xFF) }
            return SocBatteryCycle(be(0) / 10000, be(p.size - 8) / 10000)
        }
    }
}

/** CUSTOM_EQUALIZE_RECV: custom band gains (signed). Never throws; malformed input yields zero bands like the C#. */
data class CustomEqualizerData(val presetCount: Int, val bandCount: Int, val customBands: IntArray) {
    override fun equals(other: Any?) = other is CustomEqualizerData && presetCount == other.presetCount &&
        bandCount == other.bandCount && customBands.contentEquals(other.customBands)
    override fun hashCode() = 31 * (31 * presetCount + bandCount) + customBands.contentHashCode()
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): CustomEqualizerData {
            val p = msg.payload
            val presetCount = if (p.isNotEmpty()) p[0].toInt() and 0xFF else 0
            val bandCount = if (p.size > 1) p[1].toInt() and 0xFF else 0
            val bands = IntArray(bandCount)
            val offset = 2 + (presetCount - 1) * bandCount
            if (!(presetCount < 1 || offset < 2 || offset + bandCount > p.size)) {
                for (i in 0 until bandCount) if (offset + i < p.size) bands[i] = p[offset + i].toInt()
            }
            return CustomEqualizerData(presetCount, bandCount, bands)
        }
    }
}

/** C# TapTestResult. */
enum class TapTestResult(val id: Int) { Success(0), TapHarder(1), WrongSpot(2), OnlyTapOnce(3);
    companion object { fun from(v: Int) = entries.firstOrNull { it.id == v } } }

/** Legacy TAP_TEST_MODE_EVENT (raw id 142). Note: [MsgId.from] currently maps 142 to UNKNOWN_0. [result] null if unknown. */
data class TapTestModeEvent(val rawResult: Int, val isLeft: Boolean, val isRight: Boolean) {
    val result: TapTestResult? get() = TapTestResult.from(rawResult)
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): TapTestModeEvent {
            val r = PayloadReader(msg.payload)
            val side = r.at(1)
            return TapTestModeEvent(r.at(0), (side and 0xF0) shr 4 == 1, side and 0x0F == 1)
        }
    }
}

/** COUPLING_HELPER_READ. */
data class CouplingHelperRead(
    val firmwareVersion: String,
    val localAddress: String,
    val peerAddress: String,
    val hostDevice: DevicesInverted,
    val bridgeStatus: Boolean,
    val rcvGrade: Int,
) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): CouplingHelperRead {
            val r = PayloadReader(msg.payload)
            r.at(34)
            // C# keeps the trailing NULs of the 20-char firmware field
            return CouplingHelperRead(ascii(msg.payload, 0, 20), macString(r, 20), macString(r, 26),
                DevicesInverted.from(r.at(32)), r.at(33) != 0, r.at(34))
        }
    }
}

/** CRADLE_SERIAL_NUMBER: case software version (9 bytes) + serial (11 bytes). Null fields when the payload is short (C# catches). */
data class CradleSerialNumber(val softwareVersion: String?, val serialNumber: String?) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): CradleSerialNumber {
            val p = msg.payload
            val sw = if (p.size >= 9) ascii(p, 0, 9) else null
            val sn = if (sw != null && p.size >= 20) ascii(p, 9, 11) else null
            return CradleSerialNumber(sw, sn)
        }
    }
}

/** DEBUG_SKU: two 14-byte UTF-8 SKUs. */
data class DebugSku(val leftSku: String?, val rightSku: String?) {
    /** Port of ModelFromSku(): last model (in declaration order) whose firmware pattern occurs in the SKU. */
    fun modelFromSku(): Model? {
        val build = leftSku ?: rightSku ?: return null
        return Model.entries.reversed().firstOrNull { it != Model.NULL && build.contains(it.fwPattern) }
    }
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): DebugSku {
            val p = msg.payload
            return DebugSku(
                if (p.size >= 14) String(p, 0, 14, Charsets.UTF_8) else null,
                if (p.size >= 28) String(p, 14, 14, Charsets.UTF_8) else null,
            )
        }
    }
}

/** MULTIPOINT_INFO. */
data class MultipointInfo(
    val revision: Int,
    val supportMultipoint: Boolean,
    /** 0 = HaveDevices, 1 = HaveOneDevice */
    val multipointState: Int,
    /** 0 = AudioFocusForeground, 1 = AudioFocusBackground */
    val audioFocusState: Int,
    /** Flags: 1 A2dpMusicNotCall, 2 HfpCall, 4 CisMusicNotCall, 8 Bis, 16 CisCall */
    val streamingMask: Int,
) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): MultipointInfo {
            val r = PayloadReader(msg.payload)
            return MultipointInfo(r.at(0), r.at(1) == 1, if (r.at(2) == 1) 1 else 0, if (r.at(3) == 1) 1 else 0, r.at(4))
        }
    }
}

/** DEBUG_EVENT (port of GenericEventDecoder). [eventId] names are in [EventIds]. */
data class GenericEvent(val device: Devices, val timestampMs: Long, val eventId: Int, val messageType: MsgType, val eventData: ByteArray) {
    override fun equals(other: Any?) = other is GenericEvent && device == other.device && timestampMs == other.timestampMs &&
        eventId == other.eventId && messageType == other.messageType && eventData.contentEquals(other.eventData)
    override fun hashCode() = eventData.contentHashCode() + 31 * eventId

    object EventIds {
        val names = mapOf(
            0 to "UNKNOWN", 1 to "EARBUD_STATUS", 16 to "EARBUD_GTIME", 17 to "CRADLE_INFO", 18 to "BATTERY_INFO",
            82 to "BRDG_CONGESTED_RELEASE", 145 to "FOTA_BINARY_UPDATE", 146 to "FOTA_HOME_BINARY_UPDATE",
            147 to "FOTA_ROLE_CHANGE_FAILED_A", 148 to "FOTA_ROLE_CHANGE_FAILED_B", 149 to "FOTA_UPDATE_MGR_API_OPEN",
            150 to "FOTA_UPDATE_MGR_API_ABORT", 151 to "FOTA_UPDATE_MGR_API_CLOSE", 152 to "FOTA_UPDATE_MGR_INVALID_EVT",
            153 to "FOTA_EARBUDSTATE_AT_USER_ABORT", 176 to "SH_AMBIENT_EVT", 177 to "SH_AMBIENT_INVALID_WEAR_STATE",
            178 to "SH_WEAR_STATE_CHANGED", 179 to "SESSION_VOLUME",
        )
    }

    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): GenericEvent {
            val r = PayloadReader(msg.payload)
            val ts = r.s32(1).toLong() and 0xFFFFFFFFL
            return GenericEvent(
                if (r.at(0) == 'L'.code) Devices.L else Devices.R, ts, r.at(5),
                if (r.at(6) == 1) MsgType.Response else MsgType.Request,
                msg.payload.copyOfRange(7, msg.payload.size),
            )
        }
    }
}

/** READ_WATER_DETECTION_HISTORY: 20 rows of (int64 LE ms since 1970 as local time, detected). Null history unless payload is exactly 180 bytes. */
data class WaterDetectHistory(val history: List<Entry>?) {
    /** [epochMillis] null when the raw time was 0. */
    data class Entry(val epochMillis: Long?, val detected: Boolean)
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec? = null): WaterDetectHistory {
            if (msg.payload.size != 180) return WaterDetectHistory(null)
            val r = PayloadReader(msg.payload)
            return WaterDetectHistory((0 until 180 step 9).map { i ->
                val t = r.s64(i); Entry(if (t != 0L) t else null, r.at(i + 8) != 0)
            })
        }
    }
}
