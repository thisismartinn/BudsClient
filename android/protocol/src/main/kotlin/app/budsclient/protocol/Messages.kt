package app.budsclient.protocol

enum class Placement(val id: Int) {
    Disconnected(0), Wearing(1), Idle(2), Case(3), ClosedCase(4), Charging(100);
    companion object { fun from(v: Int) = entries.firstOrNull { it.id == v } ?: Disconnected }
}

enum class NoiseControlMode(val id: Int) {
    Off(0), NoiseReduction(1), AmbientSound(2), Adaptive(3);
    companion object { fun from(v: Int) = entries.firstOrNull { it.id == v } ?: Off }
}

/** Basic status (MsgId.STATUS_UPDATED). Port of StatusUpdateDecoder. Throws [InvalidPacketException] on short payloads. */
data class StatusUpdate(
    val revision: Int,
    val batteryL: Int,
    val batteryR: Int,
    val batteryCase: Int,
    val isCoupled: Boolean,
    val placementL: Placement,
    val placementR: Placement,
    val chargingL: Boolean,
    val chargingR: Boolean,
    val chargingCase: Boolean,
) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec): StatusUpdate {
            val p = msg.payload.map { it.toInt() and 0xFF }
            fun need(n: Int) { if (p.size < n) throw InvalidPacketException(InvalidPacketException.Code.OutOfRange, "status payload too short") }
            need(6)
            var l: Placement; var r: Placement
            var caseBat = 0; var revision = 0
            if (spec.model == Model.Buds) {
                // Legacy wear state: 0 none, 1 right, 16 left, 17 both
                val wear = p[5]
                l = if (wear == 16 || wear == 17) Placement.Wearing else Placement.Idle
                r = if (wear == 1 || wear == 17) Placement.Wearing else Placement.Idle
            } else {
                need(7)
                revision = p[0]
                l = Placement.from((p[5] and 0xF0) shr 4)
                r = Placement.from(p[5] and 0x0F)
                caseBat = p[6]
            }
            var cl = false; var cr = false; var cc = false
            // Charging flags only exist on newer firmware (FeatureRule(11, statusRevision 1)); older firmware
            // sends 7 bytes, so read them only when present instead of rejecting the whole status.
            if (spec.supports(Feature.ChargingState) && p.size >= 8) {
                cl = p[7] and 16 != 0; cr = p[7] and 4 != 0; cc = p[7] and 1 != 0
                if (cl) l = Placement.Charging
                if (cr) r = Placement.Charging
            }
            return StatusUpdate(revision, p[1], p[2], caseBat, p[3] != 0, l, r, cl, cr, cc)
        }
    }
}

data class NoiseControlUpdate(val mode: NoiseControlMode) {
    companion object {
        fun decode(msg: SppMessage): NoiseControlUpdate {
            if (msg.payload.isEmpty()) throw InvalidPacketException(InvalidPacketException.Code.OutOfRange, "empty payload")
            return NoiseControlUpdate(NoiseControlMode.from(msg.payload[0].toInt() and 0xFF))
        }
    }
}

/** Outgoing requests. Each returns a ready-to-encode [SppMessage]. */
object Requests {
    fun setNoiseControl(mode: NoiseControlMode) = SppMessage(MsgId.NOISE_CONTROLS, MsgType.Request, byteArrayOf(mode.id.toByte()))
    fun findMyEarbudsStart() = SppMessage(MsgId.FIND_MY_EARBUDS_START)
    fun findMyEarbudsStop() = SppMessage(MsgId.FIND_MY_EARBUDS_STOP)
}

/**
 * Partial port of ExtendedStatusUpdateDecoder: the fields every model from Buds Live upward shares
 * (battery, placement, EQ preset, noise control). Older models (Buds, Buds+) only fill batteries/placement.
 */
data class ExtendedStatus(
    val revision: Int,
    val batteryL: Int,
    val batteryR: Int,
    val batteryCase: Int,
    val placementL: Placement,
    val placementR: Placement,
    val equalizerMode: Int?,
    val noiseControl: NoiseControlMode?,
) {
    companion object {
        fun decode(msg: SppMessage, spec: DeviceSpec): ExtendedStatus {
            val p = msg.payload.map { it.toInt() and 0xFF }
            fun need(n: Int) { if (p.size < n) throw InvalidPacketException(InvalidPacketException.Code.OutOfRange, "extended status too short") }
            need(7)
            if (spec.model == Model.Buds) return ExtendedStatus(p[0], p[2], p[3], 0, Placement.Idle, Placement.Idle, null, null)
            need(8)
            val l = Placement.from((p[6] and 0xF0) shr 4); val r = Placement.from(p[6] and 0x0F)
            val newer = spec.model != Model.BudsPlus
            if (newer) need(13)
            return ExtendedStatus(
                p[0], p[2], p[3], p[7], l, r,
                if (newer) p[9] else null,
                if (newer && spec.model != Model.BudsLive) NoiseControlMode.from(p[12]) else null,
            )
        }
    }
}

object ManagerInfo {
    /** Reply the official app sends after the first extended status: [1, Samsung client type, SDK int]. */
    fun message(sdkInt: Int) = SppMessage(MsgId.MANAGER_INFO, MsgType.Request, byteArrayOf(1, 1, sdkInt.toByte()))
}
