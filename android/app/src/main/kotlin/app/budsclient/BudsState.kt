package app.budsclient

import app.budsclient.protocol.*

enum class Link { Idle, Connecting, Connected }

/** Everything the UI renders. Immutable, so StateFlow only emits real changes. */
data class BudsState(
    val link: Link = Link.Idle,
    val model: Model? = null,
    val deviceName: String = "",
    val batteryL: Int? = null,
    val batteryR: Int? = null,
    val batteryCase: Int? = null,
    val placementL: Placement = Placement.Disconnected,
    val placementR: Placement = Placement.Disconnected,
    val noiseControl: NoiseControlMode? = null,
    val equalizerMode: Int? = null,
    val message: String? = null,
)
