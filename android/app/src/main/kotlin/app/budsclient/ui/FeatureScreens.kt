package app.budsclient.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.budsclient.BudsRepository as R
import app.budsclient.BudsState
import app.budsclient.protocol.*

/*
 * Feature pages ported from the original client's pages (NoiseControl, AmbientCustomize, Equalizer, Touchpad,
 * FindMyBuds, Advanced, System, SystemInfo, FitTest). Every row is shown only when the model and firmware
 * revision support it, exactly like the original's `DeviceSpec.Supports` checks.
 */

@Composable
private fun Scrollable(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), content = content)

@Composable
private fun NotConnected(state: BudsState) {
    if (!state.connected || state.ext == null)
        Text(if (!state.connected) "Connect your earbuds to change these settings." else "Reading settings from the earbuds…",
            Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
}

// ---------------------------------------------------------------- Noise control

@Composable
fun NoiseControlScreen(state: BudsState, onBack: () -> Unit) = SubScreen("Noise control", onBack) {
    val e = state.ext
    val on = state.connected && e != null
    Scrollable {
        NotConnected(state)
        if (state.supports(Feature.NoiseControl)) {
            val modes = buildList {
                add(NoiseControlMode.NoiseReduction)
                if (state.supports(Feature.NoiseControlAdaptive)) add(NoiseControlMode.Adaptive)
                add(NoiseControlMode.AmbientSound); add(NoiseControlMode.Off)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceAround) {
                for (m in modes) ModeButton(m, m == state.noiseControl, on) { R.setNoiseControl(m) }
            }
        } else if (e != null) {
            SettingsCard {
                if (state.supports(Feature.Anc))
                    ToggleRow("Noise cancelling", checked = e.noiseCancelling, enabled = on) { v ->
                        R.setBool(MsgId.SET_NOISE_REDUCTION, v) { it.copy(noiseCancelling = v) }
                    }
                if (state.supports(Feature.AmbientSound))
                    ToggleRow("Ambient sound", checked = e.ambientSoundEnabled, enabled = on) { v ->
                        R.setBool(MsgId.SET_AMBIENT_MODE, v) { it.copy(ambientSoundEnabled = v) }
                    }
            }
        }
        if (e == null) return@Scrollable

        if (state.supports(Feature.AncNoiseReductionLevels)) {
            SectionLabel("Noise cancelling level")
            Segmented(listOf(0, 1), e.noiseReductionLevel.coerceIn(0, 1), { if (it == 1) "High" else "Low" }, on) { v ->
                R.setBool(MsgId.NOISE_REDUCTION_LEVEL, v == 1) { it.copy(noiseReductionLevel = v) }
            }
        }

        val spec = state.spec!!
        if (state.supports(Feature.AmbientSoundVolume) || state.supports(Feature.AmbientExtraLoud) || state.supports(Feature.AmbientVoiceFocus)) {
            SectionLabel("Ambient sound")
            SettingsCard {
                if (state.supports(Feature.AmbientSoundVolume)) {
                    val extra = state.supports(Feature.AmbientExtraLoud) && e.extraHighAmbientEnabled
                    val max = spec.maximumAmbientVolume + if (extra) 1 else 0
                    StepSlider("Volume", e.ambientSoundVolume.coerceIn(0, max), 0..max, on, { "${it + 1} / ${max + 1}" }) { v ->
                        R.setByte(MsgId.AMBIENT_VOLUME, v) { it.copy(ambientSoundVolume = v) }
                    }
                }
                if (state.supports(Feature.AmbientExtraLoud))
                    ToggleRow("Extra loud", "Adds one more ambient volume step", e.extraHighAmbientEnabled, on) { v ->
                        R.setBool(MsgId.EXTRA_HIGH_AMBIENT, v) { it.copy(extraHighAmbientEnabled = v) }
                        if (!v && e.ambientSoundVolume > spec.maximumAmbientVolume)
                            R.setByte(MsgId.AMBIENT_VOLUME, spec.maximumAmbientVolume) { it.copy(ambientSoundVolume = spec.maximumAmbientVolume) }
                    }
                if (state.supports(Feature.AmbientVoiceFocus))
                    ToggleRow("Voice focus", "Emphasise voices in ambient mode", e.ambientSoundMode == AmbientType.VoiceFocus, on) { v ->
                        // Same wire id as ADJUST_SOUND_SYNC on newer models (was AMBIENT_VOICE_FOCUS).
                        R.setBool(MsgId.ADJUST_SOUND_SYNC, v) { it.copy(ambientSoundMode = if (v) AmbientType.VoiceFocus else AmbientType.Default) }
                    }
            }
        }

        if (state.supports(Feature.AmbientCustomize)) AmbientCustomize(state, e, on)

        val rows = listOf(Feature.NoiseControlsWithOneEarbud, Feature.DetectConversations, Feature.AdaptiveVolume,
            Feature.SirenDetect, Feature.AutoPauseResume)
        if (rows.any(state::supports)) {
            SectionLabel("More")
            SettingsCard {
                if (state.supports(Feature.NoiseControlsWithOneEarbud))
                    ToggleRow("Noise control with one earbud", checked = e.noiseControlsWithOneEarbud, enabled = on) { v ->
                        R.setBool(MsgId.SET_ANC_WITH_ONE_EARBUD, v) { it.copy(noiseControlsWithOneEarbud = v) }
                    }
                if (state.supports(Feature.DetectConversations)) {
                    ToggleRow("Voice detect", "Switch to ambient sound when you start talking", e.detectConversations, on) { v ->
                        R.setBool(MsgId.SET_DETECT_CONVERSATIONS, v) { it.copy(detectConversations = v) }
                    }
                    if (e.detectConversations) {
                        Text("Return to previous mode after", Modifier.padding(top = 4.dp, bottom = 8.dp), fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Segmented(listOf(0, 1, 2), e.detectConversationsDuration.coerceIn(0, 2), { "${5 + it * 5} s" }, on) { v ->
                            R.setByte(MsgId.SET_DETECT_CONVERSATIONS_DURATION, v) { it.copy(detectConversationsDuration = v) }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
                if (state.supports(Feature.AdaptiveVolume))
                    ToggleRow("Adaptive volume", "Adjusts volume to your surroundings", e.adaptiveVolumeEnabled, on) { v ->
                        R.setBool(MsgId.ADAPTIVE_EQ_VOLUME_CONTROL, v) { it.copy(adaptiveVolumeEnabled = v) }
                    }
                if (state.supports(Feature.SirenDetect))
                    ToggleRow("Siren detect", "Switch to ambient sound when a siren is heard", e.sirenDetect, on) { v ->
                        R.setBool(MsgId.UASC_SIREN_DETECT, v) { it.copy(sirenDetect = v) }
                    }
                if (state.supports(Feature.AutoPauseResume))
                    ToggleRow("Auto pause", "Pause media when one earbud is removed", e.autoPauseResume, on) { v ->
                        R.setBool(MsgId.PAUSE_MEDIA_WHEN_ONE_BUD_REMOVED, v) { it.copy(autoPauseResume = v) }
                    }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private val TONES = listOf("Soft", "Slightly soft", "Neutral", "Slightly clear", "Clear")

@Composable
private fun AmbientCustomize(state: BudsState, e: ExtendedStatusFull, on: Boolean) {
    val maxSide = if (state.supports(Feature.AmbientCustomizeLegacy) || (state.supports(Feature.AmbientExtraLoud) && e.extraHighAmbientEnabled)) 4 else 2
    fun send(enabled: Boolean = e.ambientCustomVolumeOn, l: Int = e.ambientCustomVolumeLeft, r: Int = e.ambientCustomVolumeRight, t: Int = e.ambientCustomSoundTone) =
        R.apply(Commands.customizeAmbient(enabled, l, r, t)) {
            it.copy(ambientCustomVolumeOn = enabled, ambientCustomVolumeLeft = l, ambientCustomVolumeRight = r, ambientCustomSoundTone = t)
        }
    SectionLabel("Customise ambient sound")
    SettingsCard {
        ToggleRow("Customise", "Separate left/right volume and tone", e.ambientCustomVolumeOn, on) { send(enabled = it) }
        if (e.ambientCustomVolumeOn) {
            StepSlider("Left volume", e.ambientCustomVolumeLeft.coerceIn(0, maxSide), 0..maxSide, on) { send(l = it) }
            StepSlider("Right volume", e.ambientCustomVolumeRight.coerceIn(0, maxSide), 0..maxSide, on) { send(r = it) }
            StepSlider("Tone", e.ambientCustomSoundTone.coerceIn(0, 4), 0..4, on, { TONES[it] }) { send(t = it) }
        }
    }
}

// ---------------------------------------------------------------- Equalizer

val EqPreset.label get() = when (this) {
    EqPreset.BassBoost -> "Bass boost"; EqPreset.Soft -> "Soft"; EqPreset.Dynamic -> "Dynamic"
    EqPreset.Clear -> "Clear"; EqPreset.TrebleBoost -> "Treble boost"
}

const val CUSTOM = 6

/** (enabled, preset index 0..4, or [CUSTOM]) from the extended status, as in EqualizerPageViewModel. */
fun eqOf(state: BudsState): Pair<Boolean, Int>? {
    val e = state.ext ?: return null
    return if (state.model == Model.Buds) e.equalizerEnabled to (if (e.equalizerMode > 4) e.equalizerMode - 5 else e.equalizerMode)
    else (e.equalizerMode != 0) to (if (e.equalizerMode in 1..5) e.equalizerMode - 1 else if (e.equalizerMode == R.CUSTOM_EQ_MODE) CUSTOM else 2)
}

@Composable
fun EqualizerScreen(state: BudsState, onBack: () -> Unit) = SubScreen("Equalizer", onBack) {
    val e = state.ext
    val on = state.connected && e != null
    val (enabled, preset) = eqOf(state) ?: (false to 2)
    val spec = state.spec
    fun set(en: Boolean, p: Int) {
        if (spec == null) return
        if (p == CUSTOM && en) { R.setCustomEq(R.customBands); return }
        R.customEqOff()
        R.apply(Commands.setEqualizer(spec, en, p)) {
            if (spec.model == Model.Buds) it.copy(equalizerEnabled = en, equalizerMode = p) else it.copy(equalizerMode = if (en) p + 1 else 0)
        }
    }
    Scrollable {
        NotConnected(state)
        SettingsCard {
            ToggleRow("Equalizer", checked = enabled, enabled = on) { set(it, preset) }
            if (enabled) {
                for (p in EqPreset.entries) PickRow(p.label, p.id == preset, on) { set(true, p.id) }
                if (state.supports(Feature.CustomEqualizer)) PickRow("Custom", preset == CUSTOM, on) { set(true, CUSTOM) }
            }
        }
        if (enabled && preset == CUSTOM) CustomEq(on)
        if (e != null && state.supports(Feature.StereoPan)) {
            SectionLabel("Balance")
            SettingsCard {
                StepSlider("Left / right", e.hearingEnhancements.coerceIn(0, 32), 0..32, on, {
                    when { it == 16 -> "Centre"; it < 16 -> "L ${16 - it}"; else -> "R ${it - 16}" }
                }) { v -> R.setByte(MsgId.SET_HEARING_ENHANCEMENTS, v) { it.copy(hearingEnhancements = v) } }
            }
        }
        if (e != null && state.supports(Feature.AdaptiveEq)) {
            SectionLabel("More")
            SettingsCard {
                ToggleRow("Adaptive sound", "Tunes the sound to your ears and fit", e.adaptiveEqEnabled, on) { v ->
                    R.setBool(MsgId.ADAPTIVE_EQ_CONTROL, v) { it.copy(adaptiveEqEnabled = v) }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private val BANDS = listOf("63", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

/** Nine bands, −10…+10 dB each. Sent when a slider is released. */
@Composable
private fun CustomEq(on: Boolean) {
    var bands by remember { mutableStateOf(R.customBands) }
    SectionLabel("Custom")
    SettingsCard {
        BANDS.forEachIndexed { i, f ->
            StepSlider("$f Hz", bands[i], -10..10, on, { if (it > 0) "+$it dB" else "$it dB" }) { v ->
                bands = bands.copyOf().also { it[i] = v }; R.setCustomEq(bands)
            }
        }
        PickRow("Reset to flat", false, on) { bands = IntArray(9); R.setCustomEq(bands) }
    }
}

// ---------------------------------------------------------------- Touch controls

val TouchOption.label get() = when (this) {
    TouchOption.VoiceAssistant -> "Voice assistant"; TouchOption.QuickAmbientSound -> "Quick ambient sound"
    TouchOption.Volume -> "Volume"; TouchOption.AmbientSound -> "Ambient sound"; TouchOption.Anc -> "Noise cancelling"
    TouchOption.NoiseControl -> "Switch noise controls"; TouchOption.SpotifySpotOn -> "Spotify"
    TouchOption.OtherL, TouchOption.OtherR -> "Custom action"
}

private fun NoiseControlCycleMode.label() = when (this) {
    NoiseControlCycleMode.AncOff -> "Noise cancelling ↔ Off"; NoiseControlCycleMode.AncAmb -> "Noise cancelling ↔ Ambient"
    NoiseControlCycleMode.AmbOff -> "Ambient ↔ Off"; NoiseControlCycleMode.AncAdaptive -> "Noise cancelling ↔ Adaptive"
    NoiseControlCycleMode.AmbAdaptive -> "Ambient ↔ Adaptive"; NoiseControlCycleMode.AdaptiveOff -> "Adaptive ↔ Off"
    NoiseControlCycleMode.AncAmbOff -> "Noise cancelling, Ambient, Off"; NoiseControlCycleMode.AncAdaptiveAmb -> "Noise cancelling, Adaptive, Ambient"
    NoiseControlCycleMode.AncAdaptiveOff -> "Noise cancelling, Adaptive, Off"; NoiseControlCycleMode.AmbAdaptiveOff -> "Ambient, Adaptive, Off"
    NoiseControlCycleMode.All -> "All modes"; NoiseControlCycleMode.Unknown -> "Not set"
}

private fun cycleOf(anc: Boolean, amb: Boolean, adaptive: Boolean, off: Boolean): NoiseControlCycleMode {
    val mask = (if (anc) 8 else 0) or (if (amb) 1 else 0) or (if (adaptive) 2 else 0) or (if (off) 4 else 0)
    return NoiseControlCycleMode.entries.firstOrNull { it.id == mask } ?: NoiseControlCycleMode.Unknown
}

/** Cycle modes offered by the original (two or more modes; adaptive ones only where supported). */
private fun cycleChoices(state: BudsState): List<NoiseControlCycleMode> {
    val base = listOf(NoiseControlCycleMode.AncOff, NoiseControlCycleMode.AncAmb, NoiseControlCycleMode.AmbOff)
    if (!state.supports(Feature.NoiseControlAdaptive)) return base
    return base + listOf(NoiseControlCycleMode.AncAdaptive, NoiseControlCycleMode.AmbAdaptive, NoiseControlCycleMode.AdaptiveOff,
        NoiseControlCycleMode.AncAmbOff, NoiseControlCycleMode.AncAdaptiveAmb, NoiseControlCycleMode.AncAdaptiveOff,
        NoiseControlCycleMode.AmbAdaptiveOff, NoiseControlCycleMode.All)
}

private fun withCycle(e: ExtendedStatusFull, left: NoiseControlCycleMode, right: NoiseControlCycleMode, dual: Boolean): ExtendedStatusFull {
    fun has(m: NoiseControlCycleMode, bit: Int) = m.id and bit != 0
    val r = if (dual) right else left
    var x = e.copy(noiseControlTouchAnc = has(r, 8), noiseControlTouchAmbient = has(r, 1), noiseControlTouchAdaptive = has(r, 2), noiseControlTouchOff = has(r, 4))
    if (dual) x = x.copy(noiseControlTouchLeftAnc = has(left, 8), noiseControlTouchLeftAmbient = has(left, 1),
        noiseControlTouchLeftAdaptive = has(left, 2), noiseControlTouchLeftOff = has(left, 4))
    return x
}

@Composable
fun TouchScreen(state: BudsState, onBack: () -> Unit) = SubScreen("Touch controls", onBack) {
    val e = state.ext
    val spec = state.spec
    val on = state.connected && e != null
    Scrollable {
        NotConnected(state)
        if (e == null || spec == null) return@Scrollable
        val advanced = state.supports(Feature.AdvancedTouchLock)

        fun sendLock(x: ExtendedStatusFull) = R.apply(Commands.lockTouchpad(spec, x.revision, x.touchpadLock, x.singleTapOn, x.doubleTapOn,
            x.tripleTapOn, x.touchHoldOn, x.doubleTapForCallOn, x.touchHoldOnForCallOn, x.swipeOn, x.lightingControl, x.quickLaunchAdvanced)) { x }

        SettingsCard {
            if (state.supports(Feature.TouchpadLock)) ToggleRow("Block touches", checked = e.touchpadLock, enabled = on) { v ->
                if (advanced) sendLock(e.copy(touchpadLock = v)) else R.setBool(MsgId.LOCK_TOUCHPAD, v) { it.copy(touchpadLock = v) }
            }
            if (state.supports(Feature.DoubleTapVolume)) ToggleRow("Double tap earbud edge", "Adjust volume by tapping the outer edge", e.outsideDoubleTap, on) { v ->
                R.setBool(MsgId.OUTSIDE_DOUBLE_TAP, v) { it.copy(outsideDoubleTap = v) }
            }
        }

        if (advanced) {
            SectionLabel("Gestures")
            SettingsCard {
                val g = on && !e.touchpadLock
                ToggleRow("Single tap", "Play or pause", e.singleTapOn, g) { sendLock(e.copy(singleTapOn = it)) }
                ToggleRow("Double tap", "Next track, answer or end calls", e.doubleTapOn, g) { sendLock(e.copy(doubleTapOn = it)) }
                ToggleRow("Triple tap", "Previous track", e.tripleTapOn, g) { sendLock(e.copy(tripleTapOn = it)) }
                ToggleRow("Touch and hold", "Run the action chosen below", e.touchHoldOn, g) { sendLock(e.copy(touchHoldOn = it)) }
                if (state.supports(Feature.AdvancedTouchLockSwipe))
                    ToggleRow("Swipe", "Change volume by swiping", e.swipeOn, g) { sendLock(e.copy(swipeOn = it)) }
                if (state.supports(Feature.AdvancedTouchLockForCalls)) {
                    ToggleRow("Double tap for calls", checked = e.doubleTapForCallOn, enabled = g) { sendLock(e.copy(doubleTapForCallOn = it)) }
                    ToggleRow("Touch and hold for calls", "Decline calls", e.touchHoldOnForCallOn, g) { sendLock(e.copy(touchHoldOnForCallOn = it)) }
                }
            }
        }

        // Custom actions only work with the desktop app running, so they aren't offered here (same as the original on mobile).
        val options = spec.touchMap.options.filter { it != TouchOption.OtherL && it != TouchOption.OtherR }
        val dual = state.supports(Feature.NoiseControlModeDualSide)
        val left = if (dual) cycleOf(e.noiseControlTouchLeftAnc, e.noiseControlTouchLeftAmbient, e.noiseControlTouchLeftAdaptive, e.noiseControlTouchLeftOff)
            else cycleOf(e.noiseControlTouchAnc, e.noiseControlTouchAmbient, false, e.noiseControlTouchOff)
        val right = if (dual) cycleOf(e.noiseControlTouchAnc, e.noiseControlTouchAmbient, e.noiseControlTouchAdaptive, e.noiseControlTouchOff) else left
        val holdOn = on && (!advanced || e.touchHoldOn) && !e.touchpadLock
        var isLeft by remember { mutableStateOf(true) }
        SectionLabel("Touch and hold")
        Segmented(listOf(true, false), isLeft, { if (it) "Left earbud" else "Right earbud" }) { isLeft = it }
        Spacer(Modifier.height(8.dp))
        val current = if (isLeft) e.touchpadOptionL else e.touchpadOptionR
        SettingsCard {
            for (o in options) PickRow(o.label, o == current, holdOn) {
                val l = if (isLeft) o else e.touchpadOptionL
                val r = if (isLeft) e.touchpadOptionR else o
                R.apply(Commands.setTouchOptions(spec, l, r)) { it.copy(touchpadOptionL = l, touchpadOptionR = r) }
            }
        }
        // Without dual-side support both earbuds share one cycle setting.
        if (current == TouchOption.NoiseControl) {
            SectionLabel(if (dual) "Switch between" else "Switch between · both earbuds")
            SettingsCard {
                val mine = if (isLeft || !dual) left else right
                for (c in cycleChoices(state)) PickRow(c.label(), c == mine, holdOn) {
                    val nl = if (isLeft || !dual) c else left
                    val nr = if (!isLeft || !dual) c else right
                    R.apply(Commands.touchAndHoldNoiseControls(spec, nl, nr, e.revision)) { withCycle(it, nl, nr, dual) }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- Find my earbuds

@Composable
fun FindScreen(state: BudsState, onBack: () -> Unit) = SubScreen("Find my earbuds", onBack) {
    // Never leave the earbuds beeping when the page is closed (the original stops on page exit too).
    DisposableEffect(Unit) { onDispose { if (R.state.value.finding) R.setFinding(false) } }
    Scrollable {
        NotConnected(state)
        Text(
            if (state.finding) "Beeping… Tap stop when you have found them."
            else "Your earbuds will beep loudly. Take them out of your ears first.",
            Modifier.padding(bottom = 16.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.finding) OutlinedButton({ R.setFinding(false) }, Modifier.fillMaxWidth().height(52.dp), enabled = state.connected) { Text("Stop") }
        else Button({ R.setFinding(true) }, Modifier.fillMaxWidth().height(52.dp), enabled = state.connected) { Text("Start beeping") }
        if (state.finding) {
            SectionLabel("Mute")
            SettingsCard {
                ToggleRow("Mute left", checked = state.mutedL, enabled = state.connected) { R.setMute(it, state.mutedR) }
                ToggleRow("Mute right", checked = state.mutedR, enabled = state.connected) { R.setMute(state.mutedL, it) }
            }
        }
    }
}

// ---------------------------------------------------------------- Advanced

@Composable
fun AdvancedScreen(state: BudsState, onBack: () -> Unit) = SubScreen("Advanced", onBack) {
    val e = state.ext
    val on = state.connected && e != null
    Scrollable {
        NotConnected(state)
        if (e == null) return@Scrollable
        SettingsCard {
            if (state.supports(Feature.SeamlessConnection))
                ToggleRow("Seamless earbud connection", "Switch between your Samsung devices automatically", e.seamlessConnectionEnabled, on) { v ->
                    R.setBool(MsgId.SET_SEAMLESS_CONNECTION, !v) { it.copy(seamlessConnectionEnabled = v) } // inverted on the wire
                }
            if (state.supports(Feature.AmbientPassthrough))
                ToggleRow("Ambient sound during calls", "Hear your own voice more naturally", e.relieveAmbient, on) { v ->
                    R.setBool(MsgId.PASS_THROUGH, v) { it.copy(relieveAmbient = v) }
                }
            if (state.supports(Feature.AmbientSidetone))
                ToggleRow("Sidetone", "Ambient sound while on a call", e.sideToneEnabled, on) { v ->
                    R.setBool(MsgId.SET_SIDETONE, v) { it.copy(sideToneEnabled = v) }
                }
            if (state.supports(Feature.CallPathControl))
                ToggleRow("Call path control", "Keep calls on the earbuds when you take them out", e.callPathControl, on) { v ->
                    R.setBool(MsgId.SET_CALL_PATH_CONTROL, !v) { it.copy(callPathControl = v) } // inverted on the wire
                }
            if (state.supports(Feature.ExtraClearCallSound))
                ToggleRow("Extra clear call sound", checked = e.extraClearCallSound, enabled = on) { v ->
                    R.setBool(MsgId.EXTRA_CLEAR_SOUND_CALL, v) { it.copy(extraClearCallSound = v) }
                }
            if (state.supports(Feature.AdjustSoundSync))
                ToggleRow("Adjust sound sync", "Reduce audio delay in videos", e.adjustSoundSync, on) { v ->
                    R.setBool(MsgId.ADJUST_SOUND_SYNC, v) { it.copy(adjustSoundSync = v) }
                }
            if (state.supports(Feature.BixbyWakeup))
                ToggleRow("Voice wake-up", "Wake Bixby by saying \"Hi, Bixby\"", e.voiceWakeUp, on) { v ->
                    R.setBool(MsgId.SET_VOICE_WAKE_UP, v) { it.copy(voiceWakeUp = v) }
                }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ---------------------------------------------------------------- System & device info

@Composable
fun SystemScreen(state: BudsState, onChangeDevice: () -> Unit, onOpen: (String) -> Unit, onBack: () -> Unit) = SubScreen("About earbuds", onBack) {
    LaunchedEffect(state.connected) { if (state.connected) R.requestInfo() }
    DisposableEffect(Unit) { onDispose { if (R.state.value.fitTestRunning) R.startFitTest(false); R.notice(null) } }
    val on = state.connected
    val i = state.info
    Scrollable {
        state.notice?.let { Text(it, Modifier.padding(bottom = 8.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.primary) }
        SectionLabel("About")
        SettingsCard {
            ValueRow("Name", state.deviceName.ifEmpty { "–" })
            ValueRow("Model", state.model?.displayName ?: "–")
            ValueRow("Firmware", i.version?.let { if (it.leftSoftwareVersion == it.rightSoftwareVersion) it.leftSoftwareVersion else "${it.leftSoftwareVersion} / ${it.rightSoftwareVersion}" } ?: "–")
            i.version?.let { ValueRow("Hardware", "${it.leftHardwareVersion} / ${it.rightHardwareVersion}") }
            i.version?.let { ValueRow("Touch firmware", "${it.leftTouchSoftwareVersion} / ${it.rightTouchSoftwareVersion}") }
            i.serial?.let { ValueRow("Serial (L)", it.leftSerialNumber); ValueRow("Serial (R)", it.rightSerialNumber) }
            i.cradle?.serialNumber?.let { ValueRow("Case serial", it) }
            i.cradle?.softwareVersion?.let { ValueRow("Case firmware", it) }
            i.batteryType?.let { ValueRow("Battery type", "${it.leftBatteryType} / ${it.rightBatteryType}") }
            i.sku?.let { ValueRow("SKU", listOfNotNull(it.leftSku, it.rightSku).distinct().joinToString(" / ").ifEmpty { "–" }) }
            i.buildInfo?.takeIf { it.isNotBlank() }?.let { ValueRow("Build", it) }
        }

        Spacer(Modifier.height(18.dp))
        SettingsCard { ChevronRow("Usage history", "Battery over the last 30 days") { onOpen("history") } }

        if (state.supports(Feature.GearFitTest)) {
            SectionLabel("Earbud fit test")
            SettingsCard {
                val f = state.fitTest
                if (state.fitTestRunning) Text("Testing… keep both earbuds in and stay quiet.", Modifier.padding(vertical = 12.dp), fontSize = 14.sp)
                else if (f != null) { ValueRow("Left", fitLabel(f.left)); ValueRow("Right", fitLabel(f.right)) }
                ChevronRow(if (state.fitTestRunning) "Cancel" else "Start fit test", "Checks whether the ear tips seal well", on) { R.startFitTest(!state.fitTestRunning) }
            }
        }

        SectionLabel("Diagnostics")
        SettingsCard {
            ChevronRow("Self test", "Take both earbuds out of the case and leave them uncovered first", on) { R.runSelfTest() }
            state.selfTest?.let { t ->
                ValueRow("Result", if (t.allChecks) "All checks passed" else "Some checks failed")
                if (!t.allChecks) {
                    val failed = selfTestFailures(t)
                    Text(failed.joinToString(", "), Modifier.padding(bottom = if (proximityOnly(t)) 4.dp else 10.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.error)
                    if (proximityOnly(t)) Text("Proximity fails when the earbuds are in the case, in your ears or covered. Take them out, lay them down and test again.",
                        Modifier.padding(bottom = 10.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        MessageLog()

        SectionLabel("Connection")
        SettingsCard {
            if (state.supports(Feature.FirmwareUpdates)) ChevronRow("Firmware", "Update or downgrade", on) { onOpen("firmware") }
            if (state.supports(Feature.Rename)) ChevronRow("Rename", "Change the name shown in Bluetooth settings", on) { onOpen("rename") }
            ChevronRow("Change earbuds", "Pick another paired device") { onChangeDevice() }
            if (state.supports(Feature.PairingMode))
                ChevronRow("Pairing mode", "Make the earbuds visible to other devices", on) { R.pairingMode() }
            ConfirmRow("Factory reset", "Restore the earbuds' default settings", "Reset all settings?") { R.factoryReset() }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun fitLabel(r: FitTestResult.Result) = when (r) {
    FitTestResult.Result.Good -> "Good seal"; FitTestResult.Result.Bad -> "Adjust or try another tip size"
    FitTestResult.Result.TestFailed -> "Test failed, try again"
}

private fun selfTestFailures(t: SelfTest) = buildList {
    if (!t.hardwareVersion) add("hardware version"); if (!t.softwareVersion) add("software version")
    if (!t.touchFirmwareVersion) add("touch firmware")
    if (!t.leftSerialNo) add("left serial"); if (!t.rightSerialNo) add("right serial")
    if (!t.leftBluetoothAddress) add("left address"); if (!t.rightBluetoothAddress) add("right address")
    if (!t.allLeftAccelerator) add("left accelerometer"); if (!t.allRightAccelerator) add("right accelerometer")
    if (!t.leftProximity) add("left proximity"); if (!t.rightProximity) add("right proximity")
    if (!t.leftThermistor) add("left thermistor"); if (!t.rightThermistor) add("right thermistor")
    if (!(t.leftAdcSoc && t.leftAdcVCell && t.leftAdcCurrent)) add("left battery sensor")
    if (!(t.rightAdcSoc && t.rightAdcVCell && t.rightAdcCurrent)) add("right battery sensor")
    if (!t.leftHall) add("left hall sensor"); if (!t.rightHall) add("right hall sensor")
}

/** True when the only failures are proximity checks, which usually means the sensors were covered. */
private fun proximityOnly(t: SelfTest) = !(t.leftProximity && t.rightProximity) &&
    selfTestFailures(t).all { it.endsWith("proximity") }

@Composable
private fun MessageLog() {
    var open by remember { mutableStateOf(false) }
    SectionLabel("Message log")
    SettingsCard {
        ChevronRow(if (open) "Hide" else "Show messages from the earbuds", "Useful when something isn't detected") { open = !open }
        if (open) {
            val log by R.messageLog.collectAsState()
            val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
            val ctx = androidx.compose.ui.platform.LocalContext.current
            androidx.compose.material3.OutlinedButton({
                clipboard.setText(androidx.compose.ui.text.AnnotatedString(log.joinToString("\n")))
                android.widget.Toast.makeText(ctx, "Log copied", android.widget.Toast.LENGTH_SHORT).show()
            }, Modifier.padding(bottom = 10.dp), enabled = log.isNotEmpty()) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.ContentCopy, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Copy log")
            }
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(log.joinToString("\n").ifEmpty { "Nothing received yet" }, Modifier.padding(bottom = 12.dp), fontSize = 11.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
