package app.budsclient.protocol

import kotlin.test.*

/** Expected frames computed independently from the C# layout (SOM 0xFC, LE size header, id, payload, CRC LE, EOM 0xCC). */
class AltModeTest {
    private val spec = DeviceSpecs.byModel(Model.Buds2Pro)!!

    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()
    private fun ByteArray.hex() = joinToString(" ") { "%02X".format(it) }

    @Test fun enumValues() {
        assertEquals(256, AltProperty.SUPPORTED_FEATURES.code)
        assertEquals(281, AltProperty.FEATURE_CHANGE_DEVICE_NAME.code)
        assertEquals(550, AltProperty.STATE_CURRENT_NAME.code)
        assertEquals(775, AltProperty.CMD_PERSONALIZED_NAME_TIMESTAMP.code)
        assertEquals(776, AltProperty.CMD_PERSONALIZED_NAME_VALUE.code)
        assertEquals(1282, AltProperty.REPLY_RELAY_CALL_ANSWER.code)
        assertEquals(93, AltProperty.entries.size) // same count as the C# enum
        assertNull(AltProperty.from(286))
    }

    @Test fun readPropertyFrames() {
        assertEquals("FC 06 00 01 44 00 01 F8 A7 CC", Rename.readCharLimitRequest.encode(spec, alternative = true).hex())
        assertEquals("FC 06 00 01 44 00 02 9B 97 CC", Rename.readCurrentNameRequest.encode(spec, alternative = true).hex())
    }

    @Test fun renameFrame() {
        val msg = Rename.renameMessage("Buds", 1_700_000_000L)
        assertEquals(MsgId.UNK_SPP_ALT, msg.id)
        assertEquals(
            "43 07 03 0A 00 00 00 F1 53 65 00 00 00 00 08 03 06 00 00 42 75 64 73",
            msg.payload.hex(),
        )
        assertEquals(
            "FC 1A 00 01 43 07 03 0A 00 00 00 F1 53 65 00 00 00 00 08 03 06 00 00 42 75 64 73 C3 77 CC",
            msg.encode(spec, alternative = true).hex(),
        )
    }

    @Test fun roundTripAlternativeFraming() {
        val msg = Rename.renameMessage("Ünïcødé 🎧", 1_234_567_890L)
        val bytes = msg.encode(spec, alternative = true)
        val (decoded, used) = SppMessage.decode(bytes, spec, alternative = true)
        assertEquals(bytes.size, used)
        assertEquals(MsgId.UNK_SPP_ALT, decoded.id)
        assertContentEquals(msg.payload, decoded.payload)
        // Normal framing must reject SMEP frames and vice versa.
        assertFailsWith<InvalidPacketException> { SppMessage.decode(bytes, spec, alternative = false) }
        assertFailsWith<InvalidPacketException> { SppMessage.decode(msg.encode(spec), spec, alternative = true) }

        val alt = AltMessage.from(decoded)!!
        assertEquals(MsgId.WRITE_PROPERTY, alt.id)
        val props = Property.decodeList(alt.payload)
        assertEquals(listOf(AltProperty.CMD_PERSONALIZED_NAME_TIMESTAMP, AltProperty.CMD_PERSONALIZED_NAME_VALUE), props.map { it.type })
        assertEquals("Ünïcødé 🎧", props[1].value.copyOfRange(2, props[1].value.size).toString(Charsets.UTF_8))
        assertEquals(1_234_567_890L, java.nio.ByteBuffer.wrap(props[0].value, 2, 8).order(java.nio.ByteOrder.LITTLE_ENDIAN).long)
    }

    @Test fun parseDeviceReplies() {
        val parser = SppStreamParser(spec, alternative = true)
        val stream = hex("00 FC 0E 10 01 44 00 01 01 01 01 01 19 01 01 20 34 25 CC") +
            hex("FC 22 10 01 44 00 02 0B 02 01 64 26 02 15 47 61 6C 61 78 79 20 42 75 64 73 32 20 50 72 6F 20 28 C3 96 29 7F D9 CC") +
            hex("FC 04 10 01 42 B7 5B CC")
        // Feed in awkward chunks to exercise reassembly.
        val msgs = stream.toList().chunked(7).flatMap { parser.feed(it.toByteArray()) }
        assertEquals(3, msgs.size)

        assertEquals(32, Rename.parseCharLimit(msgs[0]))
        assertNull(Rename.parseCurrentName(msgs[0]))
        assertEquals("Galaxy Buds2 Pro (Ö)", Rename.parseCurrentName(msgs[1]))
        assertNull(Rename.parseCharLimit(msgs[1]))
        assertFalse(Rename.isAck(msgs[1]))
        assertTrue(Rename.isAck(msgs[2]))

        val rp = ReadProperty.decode(msgs[0])!!
        assertEquals(AltProperty.SUPPORTED_FEATURES, rp.type)
        assertEquals(listOf(Property(AltProperty.FEATURE_BATTERY, byteArrayOf(1)), Property(AltProperty.FEATURE_CHANGE_DEVICE_NAME, byteArrayOf(0x20))), rp.properties)
    }

    @Test fun propertyDecodeClampsOverlongLength() {
        // DESCRIPTION_EIR_MANU_DATA claims 0xFF bytes but only 2 follow.
        val props = Property.decodeList(hex("01 04 FF AA BB"))
        assertEquals(1, props.size)
        assertEquals(AltProperty.DESCRIPTION_EIR_MANU_DATA, props[0].type)
        assertContentEquals(hex("AA BB"), props[0].value)
        assertEquals("01 04 02 AA BB", props[0].encode().hex())
        // Truncated header is dropped; unknown keys survive.
        assertEquals(listOf(Property(0xC100, ByteArray(0))), Property.decodeList(hex("00 C1 00 05 01")))
    }

    @Test fun writePropertiesConcatenates() {
        val m = writeProperties(Property(AltProperty.STATE_GAME_MODE, byteArrayOf(1)), Property(AltProperty.CMD_SUBSCRIBE, ByteArray(0)))
        assertEquals("43 14 02 01 01 01 03 00", m.payload.hex())
    }

    @Test fun nameValidation() {
        assertFalse(Rename.isValid("Buds", null))
        assertFalse(Rename.isValid("", 32))
        assertTrue(Rename.isValid("a".repeat(31), 32))
        assertFalse(Rename.isValid("a".repeat(32), 32))
        assertFalse(Rename.isValid("Ö".repeat(16), 32)) // 32 UTF-8 bytes
        assertTrue(Rename.isValid("Ö".repeat(15), 32))
    }
}
