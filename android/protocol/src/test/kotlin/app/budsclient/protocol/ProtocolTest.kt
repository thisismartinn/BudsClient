package app.budsclient.protocol

import kotlin.test.*

class ProtocolTest {
    private val modern = DeviceSpecs.byModel(Model.Buds2Pro)!!
    private val legacy = DeviceSpecs.byModel(Model.Buds)!!

    @Test fun crcCheckValue() = assertEquals(0x31C3, Crc16.compute("123456789".toByteArray()))

    @Test fun generatedTables() {
        assertEquals(250, MsgId.entries.size)
        assertEquals(MsgId.EXTENDED_STATUS_UPDATED, MsgId.from(97))
        assertEquals(13, DeviceSpecs.all.size)
        assertTrue(modern.supports(Feature.Anc))
        assertFalse(modern.supports(Feature.SppLegacyMessageHeader))
        assertTrue(legacy.supports(Feature.SppLegacyMessageHeader))
        assertTrue(modern.supports(Feature.HeadTracking, 8)); assertFalse(modern.supports(Feature.HeadTracking, 7))
        assertEquals("Galaxy Buds2 Pro", Model.Buds2Pro.displayName)
    }

    @Test fun modernFrameLayout() {
        val bytes = SppMessage(MsgId.SET_MODE_CHANGE, MsgType.Request, byteArrayOf(1)).encode(modern)
        assertEquals(0xFD, bytes.first().toInt() and 0xFF)
        assertEquals(0xDD, bytes.last().toInt() and 0xFF)
        assertEquals(4, bytes[1].toInt()) // size = id + 1 payload + 2 crc
        assertEquals(0, bytes[2].toInt())
        assertEquals(bytes.size, 4 + 4)
    }

    @Test fun roundTripBothHeaders() {
        for (spec in listOf(modern, legacy)) {
            val msg = SppMessage(MsgId.STATUS_UPDATED, if (spec === legacy) MsgType.Request else MsgType.Request, ByteArray(40) { it.toByte() })
            val encoded = msg.encode(spec)
            if (spec !== legacy) encoded[2] = (encoded[2].toInt() or 0x10).toByte() // device->host frames carry 0x1000
            val (decoded, used) = SppMessage.decode(encoded, spec)
            assertEquals(encoded.size, used)
            assertEquals(msg.id, decoded.id); assertContentEquals(msg.payload, decoded.payload)
        }
    }

    @Test fun rejectsCorruption() {
        val enc = SppMessage(MsgId.GET_MODE, payload = byteArrayOf(1, 2, 3)).encode(modern)
        val bad = enc.copyOf().also { it[5] = 9 }
        assertEquals(InvalidPacketException.Code.Checksum, assertFailsWith<InvalidPacketException> { SppMessage.decode(bad, modern) }.code)
        val noEom = enc.copyOf().also { it[it.size - 1] = 0 }
        assertEquals(InvalidPacketException.Code.Eom, assertFailsWith<InvalidPacketException> { SppMessage.decode(noEom, modern) }.code)
    }

    @Test fun streamParserHandlesSplitMergedAndGarbage() {
        fun frame(p: Int) = SppMessage(MsgId.GET_MODE, payload = byteArrayOf(p.toByte())).encode(modern)
            .also { it[2] = (it[2].toInt() or 0x10).toByte() }
        // a recomputed frame needs no CRC change: flag bits are not covered by the CRC
        val a = frame(1); val b = frame(2)
        val parser = SppStreamParser(modern)
        assertTrue(parser.feed(a.copyOfRange(0, 3)).isEmpty())
        val first = parser.feed(a.copyOfRange(3, a.size) + byteArrayOf(0x00, 0x7F) + b)
        assertEquals(listOf<Byte>(1, 2), first.map { it.payload[0] })
    }
}
