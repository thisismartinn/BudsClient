package app.budsclient.protocol

/** CRC-16/XMODEM (poly 0x1021, init 0), identical to the table used by the C# client. */
object Crc16 {
    private val table = IntArray(256) { i ->
        var c = i shl 8
        repeat(8) { c = if (c and 0x8000 != 0) (c shl 1) xor 0x1021 else c shl 1 }
        c and 0xFFFF
    }

    fun compute(data: ByteArray, from: Int = 0, to: Int = data.size): Int {
        var crc = 0
        for (i in from until to) crc = (table[((crc shr 8) xor (data[i].toInt() and 0xFF)) and 0xFF] xor (crc shl 8)) and 0xFFFF
        return crc
    }

    /** CRC over [msgId] followed by [payload]. */
    fun compute(msgId: Int, payload: ByteArray): Int = compute(byteArrayOf(msgId.toByte()) + payload)
}
