package app.budsclient

import app.budsclient.protocol.*

enum class Link { Idle, Connecting, Connected }

/** Read-only details shown on the device info screen; filled in on request. */
data class DeviceInfo(
    val version: VersionInfo? = null,
    val serial: DebugSerialNumber? = null,
    val batteryType: BatteryType? = null,
    val sku: DebugSku? = null,
    val cradle: CradleSerialNumber? = null,
    val buildInfo: String? = null,
)

/** Everything the UI renders. Immutable, so StateFlow only emits real changes. */
data class BudsState(
    val link: Link = Link.Idle,
    val model: Model? = null,
    val spec: DeviceSpec? = null,
    val deviceName: String = "",
    val batteryL: Int? = null,
    val batteryR: Int? = null,
    val batteryCase: Int? = null,
    val placementL: Placement = Placement.Disconnected,
    val placementR: Placement = Placement.Disconnected,
    val chargingCase: Boolean = false,
    val noiseControl: NoiseControlMode? = null,
    /** Full settings snapshot from the earbuds; null until the first extended status arrives. */
    val ext: ExtendedStatusFull? = null,
    val info: DeviceInfo = DeviceInfo(),
    val finding: Boolean = false,
    val mutedL: Boolean = false,
    val mutedR: Boolean = false,
    val fitTest: FitTestResult? = null,
    val fitTestRunning: Boolean = false,
    val selfTest: SelfTest? = null,
    /** Short result of the last one-off action (reset, pairing mode…), shown on the system screen. */
    val notice: String? = null,
    val message: String? = null,
) {
    val connected get() = link == Link.Connected
    /** Feature check against the model and the firmware's status revision, like the original client. */
    fun supports(f: Feature) = spec?.supports(f, ext?.revision) == true
}
