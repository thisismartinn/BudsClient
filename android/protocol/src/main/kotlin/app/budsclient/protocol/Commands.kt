package app.budsclient.protocol

import java.io.ByteArrayOutputStream

/**
 * Ports of GalaxyBudsClient/Message/Encoder/ (except Fota*, LogCoredump*, LogTrace*, HiddenCmd*; ManagerInfo lives in
 * Messages.kt). Byte layouts are identical to the C#. Where the C# consulted the global DeviceSpec, a [DeviceSpec]
 * (and, for revision-gated features, the current extended-status [revision]; null = assume supported) is passed in.
 */
object Commands {
    private fun req(id: MsgId, payload: ByteArray) = SppMessage(id, MsgType.Request, payload)
    private fun b(v: Boolean): Int = if (v) 1 else 0
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    private fun atLeast(spec: DeviceSpec, model: Model) = spec.model.ordinal >= model.ordinal

    fun setBool(id: MsgId, value: Boolean) = SppMessage(id, MsgType.Request, byteArrayOf(if (value) 1 else 0))
    fun setByte(id: MsgId, value: Int) = SppMessage(id, MsgType.Request, byteArrayOf(value.toByte()))

    /** SetEqualizerEncoder. [preset] is the C# EqPresets index (0..4, see [EqPreset]). */
    fun setEqualizer(spec: DeviceSpec, enabled: Boolean, preset: Int): SppMessage {
        val payload = if (spec.model == Model.Buds) {
            bytes(b(enabled), preset + 5) // DolbyMode is always false in the C#: preset + 5
        } else {
            bytes(if (!enabled) 0 else preset + 1)
        }
        return req(MsgId.EQUALIZER, payload)
    }
    fun setEqualizer(spec: DeviceSpec, enabled: Boolean, preset: EqPreset) = setEqualizer(spec, enabled, preset.id)

    /** SetCustomEqualizerEncoder payload: [bandCount][signed gains -10..+10]. */
    fun setCustomEqualizerPayload(bandGains: IntArray = IntArray(9)): ByteArray {
        val out = ByteArray(bandGains.size + 1)
        out[0] = bandGains.size.toByte()
        bandGains.forEachIndexed { i, g -> out[i + 1] = g.toByte() }
        return out
    }
    /**
     * SetCustomEqualizerEncoder (CUSTOM_EQUALIZE_SEND = 137). Throws [UnsupportedOperationException] until the
     * generated MsgId enum contains CUSTOM_EQUALIZE_SEND (see [MissingMsgIds]).
     */
    fun setCustomEqualizer(bandGains: IntArray = IntArray(9)) =
        req(MsgIdCompat.require("CUSTOM_EQUALIZE_SEND", MissingMsgIds.CUSTOM_EQUALIZE_SEND), setCustomEqualizerPayload(bandGains))

    /** SetTouchOptionsEncoder. Throws [IllegalArgumentException] if an option is not in the model's touch map (C#: KeyNotFound). */
    fun setTouchOptions(spec: DeviceSpec, left: TouchOption, right: TouchOption): SppMessage {
        val tm = spec.touchMap
        return req(MsgId.SET_TOUCHPAD_OPTION, bytes(tm.toByte(left), tm.toByte(right)))
    }

    /**
     * LockTouchpadEncoder. Buds4/Buds4 Pro use a 12-byte "earbuds control" layout and need [lighting] and
     * [quickLaunchAdvanced] echoed back unchanged (from [ExtendedStatusFull.lightingControl]/[ExtendedStatusFull.quickLaunchAdvanced]
     * or the LOCK_TOUCHPAD ack); older models: [!lockAll, tap, double, triple, hold] (+ [doubleCall, holdCall] if
     * AdvancedTouchLockForCalls).
     */
    fun lockTouchpad(
        spec: DeviceSpec,
        revision: Int? = null,
        lockAll: Boolean,
        tapOn: Boolean,
        doubleTapOn: Boolean,
        tripleTapOn: Boolean,
        holdTapOn: Boolean,
        doubleTapCallOn: Boolean = false,
        holdTapCallOn: Boolean = false,
        swipeOn: Boolean = false,
        lighting: Int = 0,
        quickLaunchAdvanced: Int = 0,
    ): SppMessage {
        if (atLeast(spec, Model.Buds4)) {
            return req(MsgId.LOCK_TOUCHPAD, bytes(
                0, 1, b(tapOn), b(doubleTapOn), b(tripleTapOn), b(holdTapOn),
                b(doubleTapCallOn), b(holdTapCallOn), b(swipeOn), b(doubleTapCallOn), lighting, quickLaunchAdvanced,
            ))
        }
        val out = ByteArrayOutputStream()
        out.write(b(!lockAll)); out.write(b(tapOn)); out.write(b(doubleTapOn)); out.write(b(tripleTapOn)); out.write(b(holdTapOn))
        if (spec.supports(Feature.AdvancedTouchLockForCalls, revision)) {
            out.write(b(doubleTapCallOn)); out.write(b(holdTapCallOn))
        }
        return req(MsgId.LOCK_TOUCHPAD, out.toByteArray())
    }

    /** TouchAndHoldNoiseControls encoder. */
    fun touchAndHoldNoiseControls(
        spec: DeviceSpec,
        cycleMode: NoiseControlCycleMode,
        cycleModeRight: NoiseControlCycleMode = cycleMode,
        revision: Int? = null,
    ): SppMessage {
        if (atLeast(spec, Model.Buds4)) {
            return req(MsgId.SET_TOUCH_AND_HOLD_NOISE_CONTROLS, bytes(cycleMode.id, cycleModeRight.id))
        }
        fun values(mode: NoiseControlCycleMode): IntArray = if (atLeast(spec, Model.Buds3)) {
            when (mode) {
                NoiseControlCycleMode.AncOff -> intArrayOf(8 + 4)
                NoiseControlCycleMode.AmbOff -> intArrayOf(0 + 4)
                NoiseControlCycleMode.AncAmb -> intArrayOf(8 + 0)
                else -> intArrayOf(0, 0)
            }
        } else {
            when (mode) {
                NoiseControlCycleMode.AncOff -> intArrayOf(1, 0, 1)
                NoiseControlCycleMode.AmbOff -> intArrayOf(0, 1, 1)
                NoiseControlCycleMode.AncAmb -> intArrayOf(1, 1, 0)
                else -> intArrayOf(0, 0, 0)
            }
        }
        var states = values(cycleMode)
        if (spec.supports(Feature.NoiseControlModeDualSide, revision)) states += values(cycleModeRight)
        return req(MsgId.SET_TOUCH_AND_HOLD_NOISE_CONTROLS, bytes(*states))
    }

    /** CustomizeAmbientEncoder payload: [enabled, volumeLeft, volumeRight, tone]. */
    fun customizeAmbientPayload(enabled: Boolean, volumeLeft: Int, volumeRight: Int, tone: Int) =
        bytes(b(enabled), volumeLeft, volumeRight, tone)
    /**
     * CustomizeAmbientEncoder (CUSTOMIZE_AMBIENT_SOUND = 130). Throws [UnsupportedOperationException] until the
     * generated MsgId enum contains CUSTOMIZE_AMBIENT_SOUND (see [MissingMsgIds]).
     */
    fun customizeAmbient(enabled: Boolean, volumeLeft: Int, volumeRight: Int, tone: Int) =
        req(MsgIdCompat.require("CUSTOMIZE_AMBIENT_SOUND", MissingMsgIds.CUSTOMIZE_AMBIENT_SOUND),
            customizeAmbientPayload(enabled, volumeLeft, volumeRight, tone))

    /** FmgMuteEarbudEncoder. */
    fun fmgMuteEarbud(leftMuted: Boolean, rightMuted: Boolean) = req(MsgId.MUTE_EARBUD, bytes(b(leftMuted), b(rightMuted)))

    /**
     * UpdateTimeEncoder: 12 bytes, [0..7] = int64 LE local wall-clock milliseconds since 1970 (C#: DateTime.Now - epoch).
     * The C# never copies the offset (its Array.Copy arguments are swapped), so bytes [8..11] stay 0; pass
     * [writeOffset] = true to write [offsetMs] as int32 LE there instead.
     */
    fun updateTime(
        timestampMs: Long = System.currentTimeMillis().let { it + java.util.TimeZone.getDefault().getOffset(it) },
        offsetMs: Int = java.util.TimeZone.getDefault().rawOffset,
        writeOffset: Boolean = false,
    ): SppMessage {
        val p = ByteArray(12)
        for (i in 0 until 8) p[i] = (timestampMs ushr (8 * i)).toByte()
        if (writeOffset) for (i in 0 until 4) p[8 + i] = (offsetMs ushr (8 * i)).toByte()
        return req(MsgId.UPDATE_TIME, p)
    }

    /** One earbud's settings for [setFmmConfig]; strings are Base64 like in the C#. Null = "not set" (0xFF filler). */
    data class FmmEarbudConfig(
        val findingSupport: Boolean? = null,
        val e2e: Boolean? = null,
        val secretKey: String? = null,
        val maxN: Int = -1,
        val region: Int = 0xFF,
        val fmmToken: String? = null,
        val iv: String? = null,
        val lostModeState: Boolean? = null,
        val lostModePrefix: String? = null,
        val lostModeLink: String? = null,
    )

    /**
     * SetFmmConfigEncoder. Like the C#, a serialization error on the left side is swallowed (partial output kept),
     * while one on the right side propagates (IllegalArgumentException for bad Base64).
     */
    fun setFmmConfig(revision: Int, left: FmmEarbudConfig?, right: FmmEarbudConfig?): SppMessage {
        val out = ByteArrayOutputStream()
        out.write(revision)
        out.write(((if (left != null) 1 else 0) shl 4) or (if (right != null) 1 else 0))
        if (left != null) {
            try { writeFmm(out, revision, left) } catch (_: Exception) { }
        }
        if (right != null) writeFmm(out, revision, right)
        return req(MsgId.SET_FMM_CONFIG, out.toByteArray())
    }

    private fun writeFmm(out: ByteArrayOutputStream, revision: Int, c: FmmEarbudConfig) {
        fun tri(v: Boolean?) = if (v == null) 0xFF else b(v)
        fun xor(a: ByteArray) = ByteArray(a.size) { (a[it].toInt() xor 0xFD).toByte() }
        fun b64(s: String) = java.util.Base64.getDecoder().decode(s)
        fun filled(n: Int) = ByteArray(n) { 0xFF.toByte() }

        out.write(tri(c.findingSupport))
        out.write(tri(c.e2e))
        val secretKey = if (c.secretKey.isNullOrEmpty()) filled(16) else b64(c.secretKey)
        out.write(if (revision < 3) secretKey else xor(secretKey))
        val maxN = if (c.maxN != -1) c.maxN else 0
        for (i in 0 until 4) out.write((maxN ushr (8 * i)) and 0xFF)
        out.write(c.region and 0xFF)

        val token = filled(31)
        if (!c.fmmToken.isNullOrEmpty()) {
            val raw = b64(c.fmmToken)
            raw.copyInto(token, 0, 0, minOf(raw.size, 31))
        }
        if (revision < 2) {
            out.write(26)
            out.write(token, 0, 26)
            return
        }
        out.write(if (!c.fmmToken.isNullOrEmpty()) 31 else 0xFF)
        out.write(token, 0, 31)
        val iv = if (!c.iv.isNullOrEmpty()) b64(c.iv) else filled(16)
        if (revision < 3) { out.write(iv); return }
        out.write(xor(iv))
        if (revision > 3) {
            out.write(tri(c.lostModeState))
            val prefix = if (c.lostModePrefix.isNullOrEmpty()) filled(42) else b64(c.lostModePrefix)
            out.write(if (!c.lostModePrefix.isNullOrEmpty()) minOf(prefix.size, 42) else 0xFF)
            out.write(prefix, 0, minOf(prefix.size, 42))
            val link = if (c.lostModeLink.isNullOrEmpty()) filled(120) else b64(c.lostModeLink)
            out.write(if (!c.lostModeLink.isNullOrEmpty()) minOf(link.size, 120) else 0xFF)
            out.write(link, 0, minOf(link.size, 120))
        }
    }
}
