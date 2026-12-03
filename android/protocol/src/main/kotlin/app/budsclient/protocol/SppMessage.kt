package app.budsclient.protocol

enum class MsgType { Request, Response }

class InvalidPacketException(val code: Code, message: String) : Exception(message) {
    enum class Code { TooSmall, Som, SizeMismatch, Checksum, Eom, OutOfRange }
}

/**
 * One SPP frame. Wire layout: SOM | header | id | payload | crc16 (LE) | EOM.
 * Legacy header (original Buds): type(1) size(1). Modern header: 16-bit LE, size in bits 0-9,
 * 0x1000 = request flag on receive / response flag on send (as in the C# client), 0x2000 = fragment.
 * `size` always counts id + payload + crc.
 */
data class SppMessage(
    val id: MsgId = MsgId.UNKNOWN_0,
    val type: MsgType = MsgType.Request,
    val payload: ByteArray = ByteArray(0),
    val isFragment: Boolean = false,
) {
    val size: Int get() = 1 + payload.size + 2

    fun encode(spec: DeviceSpec, alternative: Boolean = false): ByteArray {
        val som = if (alternative) MsgConstants.SMEP_SOM else spec.startOfMessage
        val eom = if (alternative) MsgConstants.SMEP_EOM else spec.endOfMessage
        val out = java.io.ByteArrayOutputStream(size + 4)
        out.write(som)
        if (spec.supports(Feature.SppLegacyMessageHeader)) {
            out.write(type.ordinal)
            out.write(size)
        } else {
            out.write(size and 0xFF)
            var hi = (size shr 8) and 0xFF
            if (isFragment) hi = hi or 0x20
            if (type == MsgType.Response) hi = hi or 0x10
            out.write(hi)
        }
        out.write(id.id)
        out.write(payload)
        val crc = Crc16.compute(id.id, payload)
        out.write(crc and 0xFF)
        out.write((crc shr 8) and 0xFF)
        out.write(eom)
        return out.toByteArray()
    }

    override fun equals(other: Any?) = other is SppMessage && id == other.id && type == other.type &&
        isFragment == other.isFragment && payload.contentEquals(other.payload)
    override fun hashCode() = 31 * (31 * id.hashCode() + type.hashCode()) + payload.contentHashCode()
    override fun toString() = "SppMessage[$id, $type${if (isFragment) "/fragment" else ""}, payload=${payload.joinToString(" ") { "%02X".format(it) }}]"

    companion object {
        /** Decodes exactly one frame starting at [offset]; returns the message and its total byte length. */
        fun decode(raw: ByteArray, spec: DeviceSpec, alternative: Boolean = false, offset: Int = 0): Pair<SppMessage, Int> {
            val len = raw.size - offset
            if (len < 6) throw InvalidPacketException(InvalidPacketException.Code.TooSmall, "At least 6 bytes are required")
            fun b(i: Int) = raw[offset + i].toInt() and 0xFF
            val som = if (alternative) MsgConstants.SMEP_SOM else spec.startOfMessage
            val eom = if (alternative) MsgConstants.SMEP_EOM else spec.endOfMessage
            if (b(0) != som) throw InvalidPacketException(InvalidPacketException.Code.Som, "Invalid SOM byte")

            val type: MsgType
            val size: Int
            var fragment = false
            if (!alternative && spec.supports(Feature.SppLegacyMessageHeader)) {
                type = if (b(1) == 0) MsgType.Request else MsgType.Response
                size = b(2)
            } else {
                val header = b(1) or (b(2) shl 8)
                fragment = header and 0x2000 != 0
                type = if (header and 0x1000 != 0) MsgType.Request else MsgType.Response
                size = header and 0x3FF
            }
            if (size < 3) throw InvalidPacketException(InvalidPacketException.Code.SizeMismatch, "Invalid size")
            val total = 4 + size
            if (len < total) throw InvalidPacketException(InvalidPacketException.Code.OutOfRange, "Truncated frame")

            val id = b(3)
            val payload = raw.copyOfRange(offset + 4, offset + 3 + size - 2)
            // CRC is sent little-endian; compare against CRC over id+payload.
            val crcCheck = Crc16.compute(raw, offset + 3, offset + 3 + size - 2).let { computed ->
                val wire = b(3 + size - 2) or (b(3 + size - 1) shl 8)
                computed == wire
            }
            if (!crcCheck) throw InvalidPacketException(InvalidPacketException.Code.Checksum, "Invalid checksum")
            if (b(total - 1) != eom) throw InvalidPacketException(InvalidPacketException.Code.Eom, "Invalid EOM byte")
            return SppMessage(MsgId.from(id), type, payload, fragment) to total
        }
    }
}

/** Reassembles frames from an arbitrary byte stream (Bluetooth reads may split or merge packets). */
class SppStreamParser(private val spec: DeviceSpec, private val alternative: Boolean = false) {
    private var buffer = ByteArray(0)

    /** Appends [chunk] and returns every complete, valid message now available. Corrupt data is skipped up to the next SOM. */
    fun feed(chunk: ByteArray, length: Int = chunk.size): List<SppMessage> {
        buffer += chunk.copyOf(length)
        val som = (if (alternative) MsgConstants.SMEP_SOM else spec.startOfMessage).toByte()
        val out = mutableListOf<SppMessage>()
        var pos = 0
        while (pos < buffer.size) {
            if (buffer[pos] != som) { pos++; continue }   // resync / skip zero padding
            if (buffer.size - pos < 6) break              // need more data
            try {
                val (msg, used) = SppMessage.decode(buffer, spec, alternative, pos)
                out += msg; pos += used
            } catch (e: InvalidPacketException) {
                if (e.code == InvalidPacketException.Code.OutOfRange) break // truncated: wait for more bytes
                pos++ // bad frame: drop this SOM and search for the next
            }
        }
        buffer = buffer.copyOfRange(pos, buffer.size)
        return out
    }
}
