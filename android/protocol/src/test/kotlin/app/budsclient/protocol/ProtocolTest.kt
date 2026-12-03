package app.budsclient.protocol

import kotlin.test.*

class ProtocolTest {
    private val modern = DeviceSpecs.byModel(Model.Buds2Pro)!!
    private val legacy = DeviceSpecs.byModel(Model.Buds)!!

    @Test fun crcCheckValue() = assertEquals(0x31C3, Crc16.compute("123456789".toByteArray()))

    @Test fun generatedTables() {
        assertEquals(256, MsgId.entries.size)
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

class MessagesTest {
    private val spec = DeviceSpecs.byModel(Model.Buds2Pro)!!

    @Test fun statusUpdate() {
        // rev 1, L 80, R 75, coupled, main L, L wearing / R in case, case 60, charging flags: case
        val msg = SppMessage(MsgId.STATUS_UPDATED, payload = byteArrayOf(1, 80, 75, 1, 1, 0x13, 60, 1))
        val s = StatusUpdate.decode(msg, spec)
        assertEquals(80, s.batteryL); assertEquals(75, s.batteryR); assertEquals(60, s.batteryCase)
        assertEquals(Placement.Wearing, s.placementL); assertEquals(Placement.Case, s.placementR)
        assertTrue(s.chargingCase); assertFalse(s.chargingL)
    }

    @Test fun sevenByteStatusFromOlderFirmware() {
        val s = StatusUpdate.decode(SppMessage(MsgId.STATUS_UPDATED, payload = byteArrayOf(1, 80, 75, 1, 1, 0x11, 60)), spec)
        assertEquals(60, s.batteryCase); assertFalse(s.chargingL)
    }

    @Test fun shortStatusPayloadIsRejectedNotCrashed() {
        assertFailsWith<InvalidPacketException> { StatusUpdate.decode(SppMessage(MsgId.STATUS_UPDATED, payload = byteArrayOf(1, 2)), spec) }
    }

    @Test fun noiseControl() {
        assertEquals(NoiseControlMode.AmbientSound, NoiseControlUpdate.decode(SppMessage(MsgId.NOISE_CONTROLS_UPDATE, payload = byteArrayOf(2))).mode)
        assertContentEquals(byteArrayOf(1), Requests.setNoiseControl(NoiseControlMode.NoiseReduction).payload)
    }
}

class ExtendedStatusTest {
    @Test fun buds2ProNoiseControl() {
        val spec = DeviceSpecs.byModel(Model.Buds2Pro)!!
        val p = ByteArray(24); p[0] = 5; p[2] = 90; p[3] = 88; p[6] = 0x11; p[7] = 40; p[9] = 3; p[12] = 2
        val s = ExtendedStatus.decode(SppMessage(MsgId.EXTENDED_STATUS_UPDATED, payload = p), spec)
        assertEquals(90, s.batteryL); assertEquals(40, s.batteryCase); assertEquals(NoiseControlMode.AmbientSound, s.noiseControl)
        assertEquals(Placement.Wearing, s.placementL)
        assertContentEquals(byteArrayOf(1, 1, 34), ManagerInfo.message(34).payload)
    }
}

class ModelDetectorTest {
    private fun id(hex: String) = java.util.UUID.fromString("d908aab5-7a90-4cbe-8641-86a553db$hex")

    @Test fun defaultNamesForEveryModel() {
        val names = mapOf(
            "Galaxy Buds (1A2B)" to Model.Buds, "Galaxy Buds+ (1A2B)" to Model.BudsPlus, "Galaxy Buds Live (1A2B)" to Model.BudsLive,
            "Galaxy Buds Pro (1A2B)" to Model.BudsPro, "Galaxy Buds2 (1A2B)" to Model.Buds2, "Galaxy Buds2 Pro (1A2B)" to Model.Buds2Pro,
            "Galaxy Buds FE (1A2B)" to Model.BudsFe, "Galaxy Buds Core (1A2B)" to Model.BudsCore, "Galaxy Buds3 (1A2B)" to Model.Buds3,
            "Galaxy Buds3 Pro (1A2B)" to Model.Buds3Pro, "Galaxy Buds3 FE (1A2B)" to Model.Buds3Fe, "Galaxy Buds4 (1A2B)" to Model.Buds4,
            "Galaxy Buds4 Pro (1A2B)" to Model.Buds4Pro,
        )
        for ((n, m) in names) assertEquals(m, ModelDetector.detect(n, null), n)
    }

    @Test fun deviceIdSurvivesRenaming() {
        assertEquals(Model.Buds2Pro, ModelDetector.detect("Pradeep's earbuds", listOf(id("0147"))))   // 0x147 = 327 (big-endian)
        assertEquals(Model.Buds2Pro, ModelDetector.detect("Pradeep's earbuds", listOf(id("4701"))))   // same id, little-endian
        assertEquals(Model.Buds3Pro, ModelDetector.detect("x", listOf(id("0154"))))                   // 340
        assertEquals(Model.Buds4Pro, ModelDetector.detect("x", listOf(id("0168"))))                   // 360
    }

    @Test fun signatureFallbackAndUnknown() {
        val spp = Uuids.SppNew
        val hf = java.util.UUID.fromString("0000111e-0000-1000-8000-00805f9b34fb")
        val le = java.util.UUID.fromString("0000184e-0000-1000-8000-00805f9b34fb")
        assertEquals(Model.Buds2Pro, ModelDetector.detect("renamed", listOf(spp, hf, le)))
        assertEquals(Model.Buds2, ModelDetector.detect("renamed", listOf(spp)))
        assertNull(ModelDetector.detect("JBL Speaker", listOf(hf)))
    }

    @Test fun everyDeviceIdMapsToASpec() = DeviceIds.modelById.values.forEach { assertNotNull(DeviceSpecs.byModel(it), "$it") }
}
