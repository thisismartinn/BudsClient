package app.budsclient.protocol

import kotlin.random.Random
import kotlin.test.*

class PortTest {
    private fun spec(m: Model) = DeviceSpecs.byModel(m)!!
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    private fun ext(vararg v: Int) = SppMessage(MsgId.EXTENDED_STATUS_UPDATED, MsgType.Response, bytes(*v))
    private fun assertBytes(expected: ByteArray, msg: SppMessage) =
        assertContentEquals(expected.toList(), msg.payload.toList(), "payload of ${msg.id}")

    // Buds2 Pro, revision 13: full layout through extraHighAmbient [45]
    private val buds2ProPayload = intArrayOf(
        13, 0, 80, 75, 1, 0, 0x12, 50,       // rev, earType, batL, batR, coupled, main=R, placement L=Wearing R=Idle, case
        1, 3, 0xBF, 0x23, 1, 1,              // adjustSoundSync, eq, touch bits, touch options, NC=ANC, voiceWakeUp
        0x46, 0x01, 0x47, 0x01, 2,           // colorL 326, colorR 327, voice lang
        0, 1, 0x77, 1, 2, 1,                 // seamless(0=on), fmmRev, NC touch bits, speakSeamlessly, ambVol, NR level
        3, 1, 5, 1, 1, 0x34, 2, 1, 1,        // hearingEnh, detectConv, duration(5->1), ncOneBud, ambCustomOn, L/R, tone, outsideDT, sidetone
        0, 1, 1, 2, 0, 1, 0,                 // [34..40] callPath(0=on), spatial, convBoost, customNR, neck, bixby, hearingTest
        1, 1, 0x10, 1, 1,                    // [41] autoAdjust, headTracking, charging(L), extraClear, extraHighAmbient
    )

    @Test fun extendedStatusBuds2Pro() {
        val s = ExtendedStatusFull.decode(ext(*buds2ProPayload), spec(Model.Buds2Pro))
        assertEquals(13, s.revision); assertEquals(80, s.batteryL); assertEquals(75, s.batteryR); assertEquals(50, s.batteryCase)
        assertTrue(s.isCoupled); assertEquals(DevicesInverted.R, s.mainConnection)
        assertEquals(Placement.Charging, s.placementL) // charging override (ChargingState rev 11)
        assertEquals(Placement.Idle, s.placementR)
        assertEquals(LegacyWearState.L, s.wearState)
        assertTrue(s.adjustSoundSync); assertEquals(3, s.equalizerMode)
        assertFalse(s.touchpadLock)
        assertTrue(s.singleTapOn && s.doubleTapOn && s.tripleTapOn && s.touchHoldOn && s.doubleTapForCallOn && s.touchHoldOnForCallOn)
        assertEquals(TouchOption.NoiseControl, s.touchpadOptionL); assertEquals(TouchOption.Volume, s.touchpadOptionR)
        assertEquals(NoiseControlMode.NoiseReduction, s.noiseControlMode)
        assertTrue(s.voiceWakeUp); assertEquals(2, s.voiceWakeUpLang)
        assertEquals(DeviceColor.Buds2ProGrey, s.colorL); assertEquals(DeviceColor.Buds2ProWhite, s.colorR)
        assertEquals(DeviceColor.Buds2ProWhite, s.deviceColor)
        assertTrue(s.seamlessConnectionEnabled); assertEquals(1, s.fmmRevision)
        assertTrue(s.noiseControlTouchOff && s.noiseControlTouchAmbient && s.noiseControlTouchAnc)
        assertTrue(s.noiseControlTouchLeftOff && s.noiseControlTouchLeftAmbient && s.noiseControlTouchLeftAnc)
        assertFalse(s.noiseControlTouchAdaptive)
        assertTrue(s.speakSeamlessly); assertEquals(2, s.ambientSoundVolume); assertEquals(1, s.noiseReductionLevel)
        assertEquals(3, s.hearingEnhancements); assertTrue(s.detectConversations); assertEquals(1, s.detectConversationsDuration)
        assertTrue(s.noiseControlsWithOneEarbud); assertTrue(s.ambientCustomVolumeOn)
        assertEquals(3, s.ambientCustomVolumeLeft); assertEquals(4, s.ambientCustomVolumeRight); assertEquals(2, s.ambientCustomSoundTone)
        assertTrue(s.outsideDoubleTap); assertTrue(s.sideToneEnabled)
        assertTrue(s.callPathControl); assertTrue(s.spatialAudio); assertTrue(s.customizeConversationBoost)
        assertEquals(2, s.customizeNoiseReductionLevel); assertFalse(s.neckStretchCalibration); assertEquals(1, s.bixbyKeyword)
        assertEquals(0, s.hearingTestValue); assertTrue(s.autoAdjustSound); assertTrue(s.spatialAudioHeadTracking)
        assertTrue(s.isLeftCharging); assertFalse(s.isRightCharging); assertFalse(s.isCaseCharging)
        assertTrue(s.extraClearCallSound); assertTrue(s.extraHighAmbientEnabled)
        assertFalse(s.truncated)
    }

    @Test fun extendedStatusBuds2ProTruncatedTail() {
        val s = ExtendedStatusFull.decode(ext(*buds2ProPayload.copyOf(38)), spec(Model.Buds2Pro))
        assertTrue(s.truncated)
        assertTrue(s.callPathControl); assertTrue(s.spatialAudio); assertTrue(s.customizeConversationBoost)
        assertEquals(2, s.customizeNoiseReductionLevel)
        assertEquals(0, s.bixbyKeyword); assertFalse(s.isLeftCharging)
        assertEquals(Placement.Wearing, s.placementL)
        assertEquals(NoiseControlMode.NoiseReduction, s.noiseControlMode)
    }

    @Test fun extendedStatusLegacyBuds() {
        val s = ExtendedStatusFull.decode(ext(3, 0, 70, 60, 1, 0, 16, 1, 1, 3, 1, 2, 1, 0x13, 0), spec(Model.Buds))
        assertEquals(3, s.revision); assertEquals(70, s.batteryL); assertEquals(60, s.batteryR)
        assertEquals(LegacyWearState.L, s.wearState)
        assertEquals(Placement.Wearing, s.placementL); assertEquals(Placement.Idle, s.placementR)
        assertTrue(s.ambientSoundEnabled); assertEquals(AmbientType.VoiceFocus, s.ambientSoundMode); assertEquals(3, s.ambientSoundVolume)
        assertTrue(s.equalizerEnabled); assertEquals(2, s.equalizerMode)
        assertTrue(s.touchpadLock)
        assertEquals(TouchOption.QuickAmbientSound, s.touchpadOptionL); assertEquals(TouchOption.AmbientSound, s.touchpadOptionR)
        assertTrue(s.seamlessConnectionEnabled); assertFalse(s.truncated)
        assertEquals(0, s.batteryCase)
    }

    @Test fun extendedStatusBudsPlus() {
        val s = ExtendedStatusFull.decode(ext(
            13, 0, 90, 85, 1, 1, 0x11, 40, 1, 2, 1, 4, 0, 0x24, 1, 0x04, 0x01, 0x05, 0x01, 1, 1, 0, 2, 0,
        ), spec(Model.BudsPlus))
        assertEquals(DevicesInverted.L, s.mainConnection)
        assertEquals(Placement.Wearing, s.placementL); assertEquals(Placement.Wearing, s.placementR); assertEquals(LegacyWearState.Both, s.wearState)
        assertEquals(40, s.batteryCase); assertTrue(s.ambientSoundEnabled); assertEquals(2, s.ambientSoundVolume)
        assertTrue(s.adjustSoundSync); assertEquals(4, s.equalizerMode); assertFalse(s.touchpadLock)
        assertEquals(TouchOption.AmbientSound, s.touchpadOptionL); assertEquals(TouchOption.SpotifySpotOn, s.touchpadOptionR)
        assertTrue(s.outsideDoubleTap)
        assertEquals(DeviceColor.BudsPlusBlack, s.colorL); assertEquals(DeviceColor.BudsPlusWhite, s.colorR)
        assertEquals(DeviceColor.BudsPlusWhite, s.deviceColor)
        assertTrue(s.sideToneEnabled); assertTrue(s.extraHighAmbientEnabled); assertTrue(s.seamlessConnectionEnabled)
        assertEquals(2, s.fmmRevision); assertTrue(s.callPathControl); assertFalse(s.truncated)
        assertEquals(NoiseControlMode.Off, s.noiseControlMode)
    }

    @Test fun extendedStatusShortHeaderThrowsInvalidPacket() {
        assertFailsWith<InvalidPacketException> { ExtendedStatusFull.decode(ext(*buds2ProPayload.copyOf(10)), spec(Model.Buds2Pro)) }
        assertFailsWith<InvalidPacketException> { ExtendedStatusFull.decode(ext(), spec(Model.Buds)) }
    }

    /** Every prefix length and random garbage, every model: only InvalidPacketException may escape. */
    @Test fun extendedStatusNeverThrowsAnythingElse() {
        val rnd = Random(42)
        for (s in DeviceSpecs.all) for (len in 0..70) repeat(20) {
            val p = ByteArray(len).also { rnd.nextBytes(it) }
            try { ExtendedStatusFull.decode(SppMessage(MsgId.EXTENDED_STATUS_UPDATED, MsgType.Response, p), s) }
            catch (_: InvalidPacketException) { }
        }
    }

    @Test fun simpleDecodersNeverThrowAnythingElse() {
        val rnd = Random(7)
        val decoders: List<(SppMessage, DeviceSpec) -> Any> = listOf(
            VersionInfo::decode, DebugSerialNumber::decode, BatteryType::decode, { m, s -> Acknowledgement.decode(m, s) },
            FitTestResult::decode, SelfTest::decode, DebugGetAllData::decode, AmbientModeUpdate::decode, AmbientVoiceFocus::decode,
            AmbientVolume::decode, NoiseReductionModeUpdate::decode, ResetResponse::decode, Overheat::decode, TouchUpdate::decode,
            SetInBandRingtone::decode, MuteUpdate::decode, SppRoleStateUpdate::decode, DebugBuildInfo::decode,
            SoftwareVersionOta::decode, BondedDevices::decode, VoiceWakeupEvent::decode, NoiseControlUpdateFull::decode,
            GenericResponse::decode, SetOtherOption::decode, AmbientWearingUpdate::decode, SocBatteryCycle::decode,
            CustomEqualizerData::decode, TapTestModeEvent::decode, CouplingHelperRead::decode, CradleSerialNumber::decode,
            DebugSku::decode, MultipointInfo::decode, GenericEvent::decode, WaterDetectHistory::decode,
        )
        for (s in DeviceSpecs.all) for (d in decoders) for (len in listOf(0, 1, 2, 3, 5, 9, 12, 22, 40, 90, 120, 180)) repeat(5) {
            val p = ByteArray(len).also { rnd.nextBytes(it) }
            try { d(SppMessage(MsgId.UNKNOWN_0, MsgType.Response, p), s) } catch (_: InvalidPacketException) { }
        }
    }

    @Test fun setEqualizerBytes() {
        assertBytes(bytes(3), Commands.setEqualizer(spec(Model.Buds2Pro), true, 2))
        assertBytes(bytes(0), Commands.setEqualizer(spec(Model.Buds2Pro), false, 2))
        assertBytes(bytes(1, 7), Commands.setEqualizer(spec(Model.Buds), true, EqPreset.Dynamic))
        assertBytes(bytes(0, 5), Commands.setEqualizer(spec(Model.Buds), false, 0))
        assertEquals(MsgId.EQUALIZER, Commands.setEqualizer(spec(Model.Buds2), true, 0).id)
        assertEquals(MsgType.Request, Commands.setEqualizer(spec(Model.Buds2), true, 0).type)
    }

    @Test fun lockTouchpadBytes() {
        val m = Commands.lockTouchpad(spec(Model.Buds2Pro), 1, lockAll = false, tapOn = true, doubleTapOn = false,
            tripleTapOn = true, holdTapOn = true, doubleTapCallOn = true, holdTapCallOn = false)
        assertEquals(MsgId.LOCK_TOUCHPAD, m.id)
        assertBytes(bytes(1, 1, 0, 1, 1, 1, 0), m)
        // Buds2 below revision 7: no call gestures
        assertBytes(bytes(0, 1, 1, 1, 1), Commands.lockTouchpad(spec(Model.Buds2), 6, lockAll = true, tapOn = true,
            doubleTapOn = true, tripleTapOn = true, holdTapOn = true, doubleTapCallOn = true, holdTapCallOn = true))
        assertBytes(bytes(0, 1, 1, 0, 1, 0, 1, 1, 1, 1, 3, 9), Commands.lockTouchpad(spec(Model.Buds4), null, lockAll = false,
            tapOn = true, doubleTapOn = false, tripleTapOn = true, holdTapOn = false, doubleTapCallOn = true,
            holdTapCallOn = true, swipeOn = true, lighting = 3, quickLaunchAdvanced = 9))
    }

    @Test fun setTouchOptionsBytes() {
        assertBytes(bytes(2, 3), Commands.setTouchOptions(spec(Model.Buds2Pro), TouchOption.NoiseControl, TouchOption.Volume))
        assertBytes(bytes(0, 3), Commands.setTouchOptions(spec(Model.Buds), TouchOption.VoiceAssistant, TouchOption.AmbientSound))
        assertBytes(bytes(2, 6), Commands.setTouchOptions(spec(Model.BudsLive), TouchOption.Anc, TouchOption.OtherR))
        assertEquals(MsgId.SET_TOUCHPAD_OPTION, Commands.setTouchOptions(spec(Model.Buds2), TouchOption.Volume, TouchOption.Volume).id)
        assertFailsWith<IllegalArgumentException> { Commands.setTouchOptions(spec(Model.Buds2Pro), TouchOption.Anc, TouchOption.Volume) }
        assertEquals(TouchOption.VoiceAssistant, spec(Model.Buds2Pro).touchMap.fromByte(15))
    }

    @Test fun touchAndHoldNoiseControlsBytes() {
        val pro = spec(Model.BudsPro)
        assertBytes(bytes(1, 0, 1, 0, 1, 1), Commands.touchAndHoldNoiseControls(pro, NoiseControlCycleMode.AncOff, NoiseControlCycleMode.AmbOff, revision = 8))
        assertBytes(bytes(1, 1, 0), Commands.touchAndHoldNoiseControls(pro, NoiseControlCycleMode.AncAmb, NoiseControlCycleMode.AmbOff, revision = 7))
        assertBytes(bytes(12, 4), Commands.touchAndHoldNoiseControls(spec(Model.Buds3), NoiseControlCycleMode.AncOff, NoiseControlCycleMode.AmbOff))
        assertBytes(bytes(0, 0, 8), Commands.touchAndHoldNoiseControls(spec(Model.Buds3), NoiseControlCycleMode.All, NoiseControlCycleMode.AncAmb))
        assertBytes(bytes(15, 6), Commands.touchAndHoldNoiseControls(spec(Model.Buds4), NoiseControlCycleMode.All, NoiseControlCycleMode.AdaptiveOff))
        assertEquals(MsgId.SET_TOUCH_AND_HOLD_NOISE_CONTROLS, Commands.touchAndHoldNoiseControls(pro, NoiseControlCycleMode.AncOff).id)
    }

    @Test fun otherEncoders() {
        assertBytes(bytes(1, 0), Commands.fmgMuteEarbud(true, false))
        assertBytes(bytes(1), Commands.setBool(MsgId.SET_SIDETONE, true))
        assertBytes(bytes(200), Commands.setByte(MsgId.AMBIENT_VOLUME, 200))
        assertContentEquals(bytes(1, 3, 4, 2).toList(), Commands.customizeAmbientPayload(true, 3, 4, 2).toList())
        assertContentEquals(bytes(3, -10, 0, 10).toList(), Commands.setCustomEqualizerPayload(intArrayOf(-10, 0, 10)).toList())
        val t = Commands.updateTime(0x0102030405060708L, 3600000)
        assertBytes(bytes(8, 7, 6, 5, 4, 3, 2, 1, 0, 0, 0, 0), t)
        val fmm = Commands.setFmmConfig(1, Commands.FmmEarbudConfig(findingSupport = true), null)
        assertEquals(2 + 2 + 16 + 4 + 1 + 1 + 26, fmm.payload.size)
        assertEquals(0x10, fmm.payload[1].toInt())
    }

    @Test fun acknowledgementAndSmallDecoders() {
        val s = spec(Model.Buds2Pro)
        fun m(vararg v: Int) = SppMessage(MsgId.UNIVERSAL_MSG_ID_ACKNOWLEDGEMENT, MsgType.Response, bytes(*v))
        assertEquals(AckParameter.Simple(1), Acknowledgement.decode(m(MsgId.SET_SIDETONE.id, 1), s).parameters)
        assertEquals(AckParameter.Simple(1), Acknowledgement.decode(m(MsgId.SET_SEAMLESS_CONNECTION.id, 0), s).parameters)
        assertEquals(AckParameter.Simple(2), Acknowledgement.decode(m(MissingMsgIds.ADJUST_SOUND_SYNC, 2), s).parameters)
        assertNull(Acknowledgement.decode(m(MsgId.SET_SIDETONE.id), s).parameters)
        val lock = Acknowledgement.decode(m(MsgId.LOCK_TOUCHPAD.id, 1, 1, 0, 1, 1, 0, 1), s).parameters as AckParameter.LockTouchpad
        assertTrue(lock.touchpadLock); assertTrue(lock.tapOn); assertFalse(lock.doubleTapOn); assertTrue(lock.forCallTouchAndHold)
        assertTrue(lock.supportsAdvancedTouchLock)
        assertEquals(AckParameter.MuteEarbud(true, false), Acknowledgement.decode(m(MsgId.MUTE_EARBUD.id, 1, 0), s).parameters)

        val fit = FitTestResult.decode(SppMessage(MsgId.CHECK_THE_FIT_OF_EARBUDS_RESULT, MsgType.Response, bytes(1, 0)))
        assertEquals(FitTestResult.Result.Good, fit.left); assertEquals(FitTestResult.Result.Bad, fit.right)
        val st = SelfTest.decode(SppMessage(MsgId.SELF_TEST, MsgType.Response, bytes(0, 0, 0, 0)))
        assertTrue(st.allChecks)
        val st2 = SelfTest.decode(SppMessage(MsgId.SELF_TEST, MsgType.Response, bytes(0x80, 0, 0, 0)))
        assertFalse(st2.allChecks); assertFalse(st2.leftAcceleratorX); assertFalse(st2.allLeftAccelerator)

        val v = VersionInfo.decode(SppMessage(MsgId.VERSION_INFO, MsgType.Response, bytes(0x12, 0x12, 1, 0x72, 3, 1, 0x72, 3, 0xa, 0xb)), s)
        assertEquals("rev1.2", v.leftHardwareVersion); assertEquals("R510XXU0AVC3", v.leftSoftwareVersion); assertEquals("a", v.leftTouchSoftwareVersion)
        val sn = DebugSerialNumber.decode(SppMessage(MsgId.DEBUG_SERIAL_NUMBER, MsgType.Response, "R1234567890L1234567890".toByteArray()))
        assertEquals("R1234567890", sn.leftSerialNumber); assertEquals("L1234567890", sn.rightSerialNumber)
    }
}
