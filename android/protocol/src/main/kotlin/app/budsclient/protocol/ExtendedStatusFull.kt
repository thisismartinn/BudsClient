package app.budsclient.protocol

/** Bounds-checked little-endian payload reader. Every out-of-range read throws [InvalidPacketException]. */
internal class PayloadReader(val p: ByteArray, var pos: Int = 0) {
    val size get() = p.size
    val eof get() = pos >= p.size
    fun at(i: Int): Int = if (i >= 0 && i < p.size) p[i].toInt() and 0xFF
        else throw InvalidPacketException(InvalidPacketException.Code.OutOfRange, "payload index $i out of range (size ${p.size})")
    fun s16(i: Int): Int = ((at(i) or (at(i + 1) shl 8)).toShort()).toInt()
    fun s32(i: Int): Int = at(i) or (at(i + 1) shl 8) or (at(i + 2) shl 16) or (at(i + 3) shl 24)
    fun s64(i: Int): Long = (0 until 8).fold(0L) { acc, k -> acc or (at(i + k).toLong() shl (8 * k)) }
    fun f64(i: Int): Double = java.lang.Double.longBitsToDouble(s64(i))
    fun u8(): Int = at(pos).also { pos++ }
    fun bool(): Boolean = u8() != 0
    fun bytes(i: Int, n: Int): ByteArray { at(i + n - 1); at(i); return p.copyOfRange(i, i + n) }
}

/** Converts stray IndexOutOfBounds (e.g. lookup tables) into [InvalidPacketException]. */
internal inline fun <T> guardDecode(what: String, block: () -> T): T = try { block() } catch (e: IndexOutOfBoundsException) {
    throw InvalidPacketException(InvalidPacketException.Code.OutOfRange, "$what: ${e.message}")
} catch (e: IllegalArgumentException) {
    throw InvalidPacketException(InvalidPacketException.Code.OutOfRange, "$what: ${e.message}")
}

/**
 * Complete port of ExtendedStatusUpdateDecoder (MsgId.EXTENDED_STATUS_UPDATED).
 * Defaults are the C# defaults (0 / false, detectConversations = true) for fields the model/revision does not report.
 * [truncated] is true when an optional, revision-dependent tail was shorter than expected: decoding then stopped
 * and the fields read so far are kept (the C# would have thrown or logged a warning).
 */
data class ExtendedStatusFull(
    val revision: Int,
    val earType: Int,
    val batteryL: Int,
    val batteryR: Int,
    val isCoupled: Boolean,
    val mainConnection: DevicesInverted,
    val wearState: LegacyWearState,
    val equalizerMode: Int,
    val touchpadLock: Boolean,
    val touchpadOptionL: TouchOption,
    val touchpadOptionR: TouchOption,
    val seamlessConnectionEnabled: Boolean,
    /** Buds, Buds+ */
    val ambientSoundEnabled: Boolean = false,
    /** All except Buds Live */
    val ambientSoundVolume: Int = 0,
    /** Buds */
    val ambientSoundMode: AmbientType = AmbientType.Default,
    /** Buds */
    val equalizerEnabled: Boolean = false,
    // >= Buds+
    val placementL: Placement = Placement.Disconnected,
    val placementR: Placement = Placement.Disconnected,
    val batteryCase: Int = 0,
    val outsideDoubleTap: Boolean = false,
    val colorL: DeviceColor = DeviceColor.Unknown,
    val colorR: DeviceColor = DeviceColor.Unknown,
    val adjustSoundSync: Boolean = false,
    val sideToneEnabled: Boolean = false,
    val extraHighAmbientEnabled: Boolean = false,
    /** Buds Live */
    val relieveAmbient: Boolean = false,
    val voiceWakeUp: Boolean = false,
    val voiceWakeUpLang: Int = 0,
    val fmmRevision: Int = 0,
    /** Buds Live */
    val noiseCancelling: Boolean = false,
    // >= Buds Pro
    val noiseControlMode: NoiseControlMode = NoiseControlMode.Off,
    val noiseControlTouchOff: Boolean = false,
    val noiseControlTouchAnc: Boolean = false,
    val noiseControlTouchAmbient: Boolean = false,
    /** >= Buds3 */
    val noiseControlTouchAdaptive: Boolean = false,
    val noiseControlTouchLeftOff: Boolean = false,
    val noiseControlTouchLeftAnc: Boolean = false,
    val noiseControlTouchLeftAmbient: Boolean = false,
    /** >= Buds3 */
    val noiseControlTouchLeftAdaptive: Boolean = false,
    val speakSeamlessly: Boolean = false,
    val noiseReductionLevel: Int = 0,
    val autoSwitchAudioOutput: Boolean = false,
    /** Buds Pro, Buds2 Pro (and >= Buds FE). C# default is true. */
    val detectConversations: Boolean = true,
    val detectConversationsDuration: Int = 0,
    val spatialAudio: Boolean = false,
    val hearingEnhancements: Int = 0,
    // >= Buds2
    val singleTapOn: Boolean = false,
    val doubleTapOn: Boolean = false,
    val tripleTapOn: Boolean = false,
    val touchHoldOn: Boolean = false,
    val doubleTapForCallOn: Boolean = false,
    val touchHoldOnForCallOn: Boolean = false,
    /** >= Buds3 */
    val swipeOn: Boolean = false,
    val touchType: Int = 0,
    val noiseControlsWithOneEarbud: Boolean = false,
    val ambientCustomVolumeOn: Boolean = false,
    val ambientCustomVolumeLeft: Int = 0,
    val ambientCustomVolumeRight: Int = 0,
    val ambientCustomSoundTone: Int = 0,
    val callPathControl: Boolean = false,
    val isLeftCharging: Boolean = false,
    val isRightCharging: Boolean = false,
    val isCaseCharging: Boolean = false,
    // >= Buds2 Pro
    val hearingTestValue: Int = 0,
    val bixbyKeyword: Int = 0,
    val neckStretchCalibration: Boolean = false,
    val customizeNoiseReductionLevel: Int = 0,
    val customizeConversationBoost: Boolean = false,
    /** Exposed on Buds2 Pro; also consumed (but not meant for display) on Buds3+ */
    val extraClearCallSound: Boolean = false,
    val spatialAudioHeadTracking: Boolean = false,
    val autoAdjustSound: Boolean = false,
    // >= Buds3
    val autoPauseResume: Boolean = false,
    val hotCommandEnabled: Boolean = false,
    val hotCommandLanguage: Int = 0,
    val hotCommandVersion: String? = null,
    val peqMod: Int = 0,
    val adaptiveVolumeEnabled: Boolean = false,
    val adaptSoundEnabled: Boolean = false,
    // >= Buds3 Pro
    val lightingControl: Int = 0,
    val doublePinchAndHoldAdvanced: Int = 0,
    val sirenDetect: Boolean = false,
    // >= Buds4
    val adaptiveEqEnabled: Boolean = false,
    val quickLaunchAdvanced: Int = 0,
    /** Not in C#: true if an optional tail section was cut short and decoding stopped early. */
    val truncated: Boolean = false,
) {
    /** C# DeviceColor: right colour if coupled (falling back to left), else the main-connection side's colour. */
    val deviceColor: DeviceColor get() =
        if (isCoupled) (if (colorR != DeviceColor.Unknown) colorR else colorL)
        else if (mainConnection == DevicesInverted.R) colorR else colorL

    companion object {
        private fun bit(b: Int, i: Int) = b and (1 shl i) != 0

        fun decode(msg: SppMessage, spec: DeviceSpec): ExtendedStatusFull = guardDecode("EXTENDED_STATUS_UPDATED") { decodeInner(msg, spec) }

        private fun decodeInner(msg: SppMessage, spec: DeviceSpec): ExtendedStatusFull {
            val r = PayloadReader(msg.payload)
            fun b(i: Int) = r.at(i)
            fun need(n: Int) { if (r.size < n) throw InvalidPacketException(InvalidPacketException.Code.OutOfRange, "extended status too short (${r.size} < $n)") }
            val model = spec.model
            val tm = spec.touchMap

            need(6)
            val revision = b(0)
            fun supports(f: Feature) = spec.supports(f, revision)
            val earType = b(1)
            val batteryL = b(2)
            val batteryR = b(3)
            val isCoupled = b(4) != 0
            val mainConnection = DevicesInverted.from(b(5))

            var wearState = LegacyWearState.None
            var equalizerMode = 0
            var touchpadLock = false
            var touchpadOptionL = TouchOption.VoiceAssistant
            var touchpadOptionR = TouchOption.VoiceAssistant
            var seamlessConnectionEnabled = false
            var ambientSoundEnabled = false
            var ambientSoundVolume = 0
            var ambientSoundMode = AmbientType.Default
            var equalizerEnabled = false
            var placementL = Placement.Disconnected
            var placementR = Placement.Disconnected
            var batteryCase = 0
            var outsideDoubleTap = false
            var colorL = DeviceColor.Unknown
            var colorR = DeviceColor.Unknown
            var adjustSoundSync = false
            var sideToneEnabled = false
            var extraHighAmbientEnabled = false
            var relieveAmbient = false
            var voiceWakeUp = false
            var voiceWakeUpLang = 0
            var fmmRevision = 0
            var noiseCancelling = false
            var noiseControlMode = NoiseControlMode.Off
            var ncTouchOff = false; var ncTouchAnc = false; var ncTouchAmbient = false; var ncTouchAdaptive = false
            var ncTouchLeftOff = false; var ncTouchLeftAnc = false; var ncTouchLeftAmbient = false; var ncTouchLeftAdaptive = false
            var speakSeamlessly = false
            var noiseReductionLevel = 0
            var autoSwitchAudioOutput = false
            var detectConversations = true
            var detectConversationsDuration = 0
            var spatialAudio = false
            var hearingEnhancements = 0
            var singleTapOn = false; var doubleTapOn = false; var tripleTapOn = false; var touchHoldOn = false
            var doubleTapForCallOn = false; var touchHoldOnForCallOn = false; var swipeOn = false
            var touchType = 0
            var noiseControlsWithOneEarbud = false
            var ambientCustomVolumeOn = false
            var ambientCustomVolumeLeft = 0; var ambientCustomVolumeRight = 0; var ambientCustomSoundTone = 0
            var callPathControl = false
            var isLeftCharging = false; var isRightCharging = false; var isCaseCharging = false
            var hearingTestValue = 0
            var bixbyKeyword = 0
            var neckStretchCalibration = false
            var customizeNoiseReductionLevel = 0
            var customizeConversationBoost = false
            var extraClearCallSound = false
            var spatialAudioHeadTracking = false
            var autoAdjustSound = false
            var autoPauseResume = false
            var hotCommandEnabled = false
            var hotCommandLanguage = 0
            var hotCommandVersion: String? = null
            var peqMod = 0
            var adaptiveVolumeEnabled = false
            var adaptSoundEnabled = false
            var lightingControl = 0
            var doublePinchAndHoldAdvanced = 0
            var sirenDetect = false
            var adaptiveEqEnabled = false
            var quickLaunchAdvanced = 0
            var truncated = false

            fun charging(c: Int) { isLeftCharging = bit(c, 4); isRightCharging = bit(c, 2); isCaseCharging = bit(c, 0) }
            fun clampDuration(v: Int) = if (v > 2) 1 else v
            /** Optional tail: on truncation keep what was decoded so far. */
            fun soft(block: () -> Unit) {
                try { block() } catch (e: InvalidPacketException) { truncated = true }
            }

            if (model == Model.Buds) {
                need(12)
                wearState = LegacyWearState.from(b(6))
                ambientSoundEnabled = b(7) != 0
                ambientSoundMode = AmbientType.from(b(8))
                ambientSoundVolume = b(9)
                equalizerEnabled = b(10) != 0
                equalizerMode = b(11)
                soft {
                    // C# tests msg.Size (= payload + 3) > 13
                    if (msg.payload.size + 3 > 13) {
                        touchpadLock = b(12) != 0
                        touchpadOptionL = tm.fromByte((b(13) and 0xF0) shr 4)
                        touchpadOptionR = tm.fromByte(b(13) and 0x0F)
                        if (revision >= 3) seamlessConnectionEnabled = b(14) == 0
                    } else {
                        touchpadLock = ((b(12) and 0xF0) shr 4) != 0
                        touchpadOptionL = tm.fromByte(b(12) and 0x0F)
                        touchpadOptionR = tm.fromByte(b(12) and 0x0F)
                        if (revision >= 3) seamlessConnectionEnabled = b(13) == 0
                    }
                }
                when (wearState) {
                    LegacyWearState.Both -> { placementL = Placement.Wearing; placementR = Placement.Wearing }
                    LegacyWearState.L -> { placementL = Placement.Wearing; placementR = Placement.Idle }
                    LegacyWearState.R -> { placementL = Placement.Idle; placementR = Placement.Wearing }
                    else -> { placementL = Placement.Idle; placementR = Placement.Idle }
                }
            } else { // >= Buds+
                need(8)
                placementL = Placement.from((b(6) and 0xF0) shr 4)
                placementR = Placement.from(b(6) and 0x0F)
                wearState = when {
                    placementL == Placement.Wearing && placementR == Placement.Wearing -> LegacyWearState.Both
                    placementL == Placement.Wearing -> LegacyWearState.L
                    placementR == Placement.Wearing -> LegacyWearState.R
                    else -> LegacyWearState.None
                }
                batteryCase = b(7)

                if (model == Model.BudsPlus) {
                    need(19)
                    ambientSoundEnabled = b(8) != 0
                    ambientSoundVolume = b(9)
                    adjustSoundSync = b(10) == 1
                    equalizerMode = b(11)
                    touchpadLock = b(12) != 0
                    touchpadOptionL = tm.fromByte((b(13) and 0xF0) shr 4)
                    touchpadOptionR = tm.fromByte(b(13) and 0x0F)
                    outsideDoubleTap = b(14) == 1
                    colorL = DeviceColor.from(r.s16(15))
                    colorR = DeviceColor.from(r.s16(17))
                    soft {
                        if (revision >= 8) sideToneEnabled = b(19) == 1
                        if (revision >= 9) extraHighAmbientEnabled = b(20) == 1
                        if (revision >= 11) seamlessConnectionEnabled = b(21) == 0
                        if (revision >= 12) fmmRevision = b(22)
                        if (revision >= 13) callPathControl = b(23) == 0
                    }
                } else { // >= Buds Live
                    need(19)
                    adjustSoundSync = b(8) == 1
                    equalizerMode = b(9)
                    touchpadLock = b(10) != 0
                    val t = b(10)
                    if (!supports(Feature.AdvancedTouchLock)) { // <= Buds Pro
                        touchpadLock = t == 1
                    } else if (model == Model.Buds4 || model == Model.Buds4Pro) {
                        // bit3 single, bit2 double, bit1 triple, bit0 hold, bit4/5 calls, bit6 swipe; no lock flag
                        touchpadLock = false
                        singleTapOn = bit(t, 3); doubleTapOn = bit(t, 2); tripleTapOn = bit(t, 1); touchHoldOn = bit(t, 0)
                        swipeOn = bit(t, 6)
                        if (supports(Feature.AdvancedTouchLockForCalls)) {
                            doubleTapForCallOn = bit(t, 4); touchHoldOnForCallOn = bit(t, 5)
                        }
                    } else {
                        touchHoldOn = bit(t, 0); tripleTapOn = bit(t, 1); doubleTapOn = bit(t, 2); singleTapOn = bit(t, 3)
                        touchpadLock = !bit(t, 7)
                        if (supports(Feature.AdvancedTouchLockForCalls)) {
                            touchHoldOnForCallOn = bit(t, 5); doubleTapForCallOn = bit(t, 4)
                        }
                        if (supports(Feature.AdvancedTouchLockSwipe)) swipeOn = bit(t, 6)
                    }

                    touchpadOptionL = tm.fromByte((b(11) and 0xF0) shr 4)
                    touchpadOptionR = tm.fromByte(b(11) and 0x0F)

                    if (model == Model.BudsLive) noiseCancelling = b(12) == 1
                    else noiseControlMode = NoiseControlMode.from(b(12))

                    voiceWakeUp = b(13) == 1
                    colorL = DeviceColor.from(r.s16(14))
                    colorR = DeviceColor.from(r.s16(16))
                    voiceWakeUpLang = b(18)

                    soft {
                        if (supports(Feature.SeamlessConnection)) seamlessConnectionEnabled = b(19) == 0
                        if (supports(Feature.SmartThingsFind)) fmmRevision = b(20)

                        if (model == Model.BudsLive) {
                            if (revision >= 5) relieveAmbient = b(21) == 1
                            if (revision >= 7) hearingEnhancements = b(22)
                            if (revision >= 8) callPathControl = b(23) == 0
                            if (revision >= 9) spatialAudio = b(24) == 1
                        } else { // >= Buds Pro
                            val nc = b(21)
                            if (supports(Feature.NoiseControlAdaptive)) { // >= Buds3
                                ncTouchAmbient = bit(nc, 0); ncTouchAdaptive = bit(nc, 1); ncTouchOff = bit(nc, 2); ncTouchAnc = bit(nc, 3)
                                ncTouchLeftAmbient = bit(nc, 4); ncTouchLeftAdaptive = bit(nc, 5); ncTouchLeftOff = bit(nc, 6); ncTouchLeftAnc = bit(nc, 7)
                            } else {
                                ncTouchOff = bit(nc, 0); ncTouchAmbient = bit(nc, 1); ncTouchAnc = bit(nc, 2)
                                if (supports(Feature.NoiseControlModeDualSide)) {
                                    ncTouchLeftOff = bit(nc, 4); ncTouchLeftAmbient = bit(nc, 5); ncTouchLeftAnc = bit(nc, 6)
                                }
                            }

                            if (model == Model.BudsPro && revision < 3) extraHighAmbientEnabled = b(22) == 1
                            else speakSeamlessly = b(22) == 1

                            ambientSoundVolume = b(23)
                            noiseReductionLevel = b(24)

                            when (model) {
                                Model.BudsPro -> {
                                    autoSwitchAudioOutput = b(25) == 1
                                    detectConversations = b(26) == 1
                                    detectConversationsDuration = clampDuration(b(27))
                                    if (revision > 1) spatialAudio = b(28) == 1
                                    if (revision >= 5) hearingEnhancements = b(29)
                                    if (revision >= 6) extraHighAmbientEnabled = b(30) == 1
                                    if (revision >= 7) outsideDoubleTap = b(31) == 1
                                    if (revision >= 8) {
                                        noiseControlsWithOneEarbud = b(32) == 1
                                        ambientCustomVolumeOn = b(33) == 1
                                        ambientCustomVolumeLeft = (b(34) and 0xF0) shr 4
                                        ambientCustomVolumeRight = b(34) and 0x0F
                                        ambientCustomSoundTone = b(35)
                                    }
                                    if (revision >= 9) sideToneEnabled = b(36) == 1
                                    if (revision >= 10) callPathControl = b(37) == 0
                                }
                                Model.Buds2 -> {
                                    hearingEnhancements = b(25)
                                    extraHighAmbientEnabled = b(26) == 1
                                    if (revision >= 2) touchType = b(27)
                                    if (revision >= 3) noiseControlsWithOneEarbud = b(28) == 1
                                    if (revision >= 5) {
                                        ambientCustomVolumeOn = b(29) == 1
                                        ambientCustomVolumeLeft = (b(30) and 0xF0) shr 4
                                        ambientCustomVolumeRight = b(30) and 0x0F
                                        ambientCustomSoundTone = b(31)
                                        outsideDoubleTap = b(32) == 1
                                    }
                                    if (revision >= 6) sideToneEnabled = b(33) == 1
                                    if (revision >= 7) callPathControl = b(34) == 0
                                    if (revision >= 8) spatialAudio = b(35) == 1
                                    if (revision >= 10) charging(b(36))
                                }
                                else -> { // Buds2 Pro and >= Buds FE share bytes 25..33
                                    hearingEnhancements = b(25)
                                    detectConversations = b(26) == 1
                                    detectConversationsDuration = clampDuration(b(27))
                                    noiseControlsWithOneEarbud = b(28) == 1
                                    ambientCustomVolumeOn = b(29) == 1
                                    ambientCustomVolumeLeft = (b(30) and 0xF0) shr 4
                                    ambientCustomVolumeRight = b(30) and 0x0F
                                    ambientCustomSoundTone = b(31)
                                    outsideDoubleTap = b(32) == 1
                                    sideToneEnabled = b(33) == 1
                                    r.pos = 34

                                    if (model == Model.Buds2Pro) {
                                        if (revision >= 1) {
                                            callPathControl = r.u8() == 0
                                            spatialAudio = r.bool()
                                            customizeConversationBoost = r.bool()
                                            customizeNoiseReductionLevel = r.u8()
                                            neckStretchCalibration = r.bool()
                                            bixbyKeyword = r.u8()
                                            hearingTestValue = r.u8()
                                        }
                                        autoAdjustSound = if (revision >= 3) r.bool() else hearingTestValue !in 0..1
                                        if (revision >= 8) spatialAudioHeadTracking = r.bool()
                                        if (revision >= 11) charging(r.u8())
                                        if (revision >= 13) {
                                            extraClearCallSound = r.bool()
                                            if (!r.eof) extraHighAmbientEnabled = r.bool()
                                        }
                                    } else { // >= Buds FE
                                        callPathControl = r.u8() == 0
                                        spatialAudio = r.bool()
                                        customizeConversationBoost = r.bool()
                                        customizeNoiseReductionLevel = r.u8()
                                        neckStretchCalibration = r.bool()
                                        bixbyKeyword = r.u8()
                                        hearingTestValue = r.u8() // also noiseReductionAmplify (Buds3 Pro)
                                        autoAdjustSound = hearingTestValue !in 0..1

                                        when (model) {
                                            Model.BudsFe, Model.BudsCore, Model.Buds3Fe -> {
                                                r.u8() // unused amplifyAmbientSound
                                                spatialAudioHeadTracking = r.bool()
                                                charging(r.u8())
                                            }
                                            Model.Buds4, Model.Buds4Pro -> {
                                                autoAdjustSound = r.bool() // [41]
                                                spatialAudioHeadTracking = r.bool() // [42]
                                                charging(r.u8()) // [43]
                                                extraClearCallSound = r.bool() // [44]
                                                if (!r.eof) extraHighAmbientEnabled = r.bool() // [45]
                                                if (!r.eof) autoPauseResume = r.bool() // [46]
                                                hotCommandEnabled = r.bool() // [47]
                                                hotCommandLanguage = r.u8() // [48]
                                                adaptiveEqEnabled = r.u8() == 1 // [49]
                                                adaptiveVolumeEnabled = r.bool() // [50]
                                                quickLaunchAdvanced = r.u8() // [51]
                                                sirenDetect = r.bool() // [52]
                                                adaptSoundEnabled = r.bool() // [53]
                                                if (supports(Feature.HotCommandLanguageUpdate))
                                                    hotCommandVersion = "${r.u8()}.${r.u8()}.${r.u8()}" // [54-56]
                                            }
                                            else -> { // >= Buds3
                                                spatialAudioHeadTracking = r.bool()
                                                charging(r.u8())
                                                extraClearCallSound = r.bool()
                                                if (!r.eof) extraHighAmbientEnabled = r.bool()
                                                if (!r.eof) autoPauseResume = r.bool()
                                                hotCommandEnabled = r.bool()
                                                hotCommandLanguage = r.u8()
                                                peqMod = r.u8()
                                                adaptiveVolumeEnabled = r.bool()
                                                if (model == Model.Buds3) {
                                                    adaptSoundEnabled = r.bool()
                                                } else { // >= Buds3 Pro
                                                    lightingControl = r.u8()
                                                    doublePinchAndHoldAdvanced = r.u8()
                                                    sirenDetect = r.bool()
                                                    adaptSoundEnabled = r.bool()
                                                }
                                                if (supports(Feature.HotCommandLanguageUpdate))
                                                    hotCommandVersion = "${r.u8()}.${r.u8()}.${r.u8()}"
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (spec.supports(Feature.ChargingState, revision)) {
                if (isLeftCharging) placementL = Placement.Charging
                if (isRightCharging) placementR = Placement.Charging
            }

            return ExtendedStatusFull(
                revision = revision, earType = earType, batteryL = batteryL, batteryR = batteryR, isCoupled = isCoupled,
                mainConnection = mainConnection, wearState = wearState, equalizerMode = equalizerMode,
                touchpadLock = touchpadLock, touchpadOptionL = touchpadOptionL, touchpadOptionR = touchpadOptionR,
                seamlessConnectionEnabled = seamlessConnectionEnabled, ambientSoundEnabled = ambientSoundEnabled,
                ambientSoundVolume = ambientSoundVolume, ambientSoundMode = ambientSoundMode, equalizerEnabled = equalizerEnabled,
                placementL = placementL, placementR = placementR, batteryCase = batteryCase, outsideDoubleTap = outsideDoubleTap,
                colorL = colorL, colorR = colorR, adjustSoundSync = adjustSoundSync, sideToneEnabled = sideToneEnabled,
                extraHighAmbientEnabled = extraHighAmbientEnabled, relieveAmbient = relieveAmbient, voiceWakeUp = voiceWakeUp,
                voiceWakeUpLang = voiceWakeUpLang, fmmRevision = fmmRevision, noiseCancelling = noiseCancelling,
                noiseControlMode = noiseControlMode,
                noiseControlTouchOff = ncTouchOff, noiseControlTouchAnc = ncTouchAnc, noiseControlTouchAmbient = ncTouchAmbient,
                noiseControlTouchAdaptive = ncTouchAdaptive, noiseControlTouchLeftOff = ncTouchLeftOff,
                noiseControlTouchLeftAnc = ncTouchLeftAnc, noiseControlTouchLeftAmbient = ncTouchLeftAmbient,
                noiseControlTouchLeftAdaptive = ncTouchLeftAdaptive, speakSeamlessly = speakSeamlessly,
                noiseReductionLevel = noiseReductionLevel, autoSwitchAudioOutput = autoSwitchAudioOutput,
                detectConversations = detectConversations, detectConversationsDuration = detectConversationsDuration,
                spatialAudio = spatialAudio, hearingEnhancements = hearingEnhancements,
                singleTapOn = singleTapOn, doubleTapOn = doubleTapOn, tripleTapOn = tripleTapOn, touchHoldOn = touchHoldOn,
                doubleTapForCallOn = doubleTapForCallOn, touchHoldOnForCallOn = touchHoldOnForCallOn, swipeOn = swipeOn,
                touchType = touchType, noiseControlsWithOneEarbud = noiseControlsWithOneEarbud,
                ambientCustomVolumeOn = ambientCustomVolumeOn, ambientCustomVolumeLeft = ambientCustomVolumeLeft,
                ambientCustomVolumeRight = ambientCustomVolumeRight, ambientCustomSoundTone = ambientCustomSoundTone,
                callPathControl = callPathControl, isLeftCharging = isLeftCharging, isRightCharging = isRightCharging,
                isCaseCharging = isCaseCharging, hearingTestValue = hearingTestValue, bixbyKeyword = bixbyKeyword,
                neckStretchCalibration = neckStretchCalibration, customizeNoiseReductionLevel = customizeNoiseReductionLevel,
                customizeConversationBoost = customizeConversationBoost, extraClearCallSound = extraClearCallSound,
                spatialAudioHeadTracking = spatialAudioHeadTracking, autoAdjustSound = autoAdjustSound,
                autoPauseResume = autoPauseResume, hotCommandEnabled = hotCommandEnabled, hotCommandLanguage = hotCommandLanguage,
                hotCommandVersion = hotCommandVersion, peqMod = peqMod, adaptiveVolumeEnabled = adaptiveVolumeEnabled,
                adaptSoundEnabled = adaptSoundEnabled, lightingControl = lightingControl,
                doublePinchAndHoldAdvanced = doublePinchAndHoldAdvanced, sirenDetect = sirenDetect,
                adaptiveEqEnabled = adaptiveEqEnabled, quickLaunchAdvanced = quickLaunchAdvanced, truncated = truncated,
            )
        }
    }
}
