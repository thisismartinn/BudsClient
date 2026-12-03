package app.budsclient.protocol

/** C# TouchOptions (no explicit values in C#: ordinal order is the C# numeric value). */
enum class TouchOption {
    VoiceAssistant,
    QuickAmbientSound,
    Volume,
    AmbientSound,
    Anc,
    NoiseControl,
    SpotifySpotOn,
    /** Custom action (left); wire value 5 on every map. */
    OtherL,
    /** Custom action (right); wire value 6 on every map. */
    OtherR,
}

/** Port of ITouchMap: per-model mapping between [TouchOption] and its wire byte. */
class TouchMap(val name: String, val lookupTable: Map<TouchOption, Int>) {
    /** Options this model supports, in wire order. */
    val options: List<TouchOption> get() = lookupTable.entries.sortedBy { it.value }.map { it.key }

    /** Like C# ToByte: throws [IllegalArgumentException] (C#: KeyNotFoundException) for unsupported options. */
    fun toByte(option: TouchOption): Int = lookupTable[option]
        ?: throw IllegalArgumentException("$option is not supported by $name")

    fun toByteOrNull(option: TouchOption): Int? = lookupTable[option]

    /** Like C# FromByte: unknown values fall back to default(TouchOptions) = [TouchOption.VoiceAssistant]. */
    fun fromByte(b: Int): TouchOption = lookupTable.entries.firstOrNull { it.value == b }?.key ?: TouchOption.VoiceAssistant
}

object TouchMaps {
    val Buds = TouchMap("BudsTouchMap", linkedMapOf(
        TouchOption.VoiceAssistant to 0,
        TouchOption.QuickAmbientSound to 1,
        TouchOption.Volume to 2,
        TouchOption.AmbientSound to 3,
        TouchOption.SpotifySpotOn to 4,
        TouchOption.OtherL to 5,
        TouchOption.OtherR to 6,
    ))
    val BudsPlus = TouchMap("BudsPlusTouchMap", linkedMapOf(
        TouchOption.VoiceAssistant to 1,
        TouchOption.AmbientSound to 2,
        TouchOption.Volume to 3,
        TouchOption.SpotifySpotOn to 4,
        TouchOption.OtherL to 5,
        TouchOption.OtherR to 6,
    ))
    val BudsLive = TouchMap("BudsLiveTouchMap", linkedMapOf(
        TouchOption.VoiceAssistant to 1,
        TouchOption.Anc to 2,
        TouchOption.Volume to 3,
        TouchOption.SpotifySpotOn to 4,
        TouchOption.OtherL to 5,
        TouchOption.OtherR to 6,
    ))
    val Standard = TouchMap("StandardTouchMap", linkedMapOf(
        TouchOption.VoiceAssistant to 1,
        TouchOption.NoiseControl to 2,
        TouchOption.Volume to 3,
        TouchOption.SpotifySpotOn to 4,
        TouchOption.OtherL to 5,
        TouchOption.OtherR to 6,
    ))
    val Stub = TouchMap("StubTouchMap", emptyMap())

    /** Mirrors each C# DeviceSpec's `TouchMap` property. */
    fun forModel(model: Model): TouchMap = when (model) {
        Model.Buds -> Buds
        Model.BudsPlus -> BudsPlus
        Model.BudsLive -> BudsLive
        Model.BudsPro, Model.Buds2, Model.Buds2Pro, Model.BudsFe, Model.BudsCore,
        Model.Buds3, Model.Buds3Pro, Model.Buds3Fe, Model.Buds4, Model.Buds4Pro -> Standard
        Model.NULL -> Stub
    }
}

/** The C# `DeviceSpec.TouchMap` for this spec. */
val DeviceSpec.touchMap: TouchMap get() = TouchMaps.forModel(model)
