package app.budsclient.protocol

import java.io.ByteArrayOutputStream
import kotlin.test.*

class FotaTest {
    private val spec = DeviceSpecs.byModel(Model.Buds2Pro)!!

    // ---------------------------------------------------------------------------------------------------------------
    // Synthetic binary helpers
    // ---------------------------------------------------------------------------------------------------------------

    private class Seg(val id: Int, val data: ByteArray, val crc: Int = crcOf(data), val posOverride: Int? = null, val sizeOverride: Int? = null)

    companion object {
        fun crcOf(d: ByteArray) = java.util.zip.CRC32().apply { update(d) }.value.toInt()
        fun le(out: ByteArrayOutputStream, v: Int) { out.write(v); out.write(v shr 8); out.write(v shr 16); out.write(v ushr 24) }
        fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    }

    /** magic | totalSize | count | count x (id, crc, pos, size) | segment data... | crc32 (last 4 bytes). */
    private fun buildBinary(segs: List<Seg>, magic: Int = 0xCAFECAFE.toInt(), totalSize: Int? = null, fileCrc: Int = 0x11223344): ByteArray {
        val headerLen = 12 + 16 * segs.size
        var pos = headerLen
        val positions = segs.map { s -> (s.posOverride ?: pos).also { pos += s.data.size } }
        val dataLen = segs.sumOf { it.data.size }
        val total = totalSize ?: (headerLen + dataLen + 4)
        val out = ByteArrayOutputStream()
        le(out, magic); le(out, total); le(out, segs.size)
        segs.forEachIndexed { i, s -> le(out, s.id); le(out, s.crc); le(out, positions[i]); le(out, s.sizeOverride ?: s.data.size) }
        segs.forEach { out.write(it.data) }
        le(out, fileCrc)
        return out.toByteArray()
    }

    private val seg1Data = ByteArray(20) { (it + 1).toByte() }
    private val seg2Data = "xx SM-R510 yy".toByteArray(Charsets.US_ASCII)
    private fun sampleBinary() = FirmwareBinary(buildBinary(listOf(Seg(1, seg1Data), Seg(2, seg2Data))), "R510XXU0AZD1")

    // ---------------------------------------------------------------------------------------------------------------
    // Parsing
    // ---------------------------------------------------------------------------------------------------------------

    @Test fun parsesSyntheticBinary() {
        val raw = buildBinary(listOf(Seg(1, seg1Data), Seg(2, seg2Data)))
        val b = FirmwareBinary(raw, "R510XXU0AZD1")
        assertEquals(FirmwareBinary.FOTA_BIN_MAGIC, b.magic)
        assertEquals(raw.size.toLong(), b.totalSize)
        assertEquals(2L, b.segmentsCount)
        assertEquals(0x11223344, b.crc32)
        assertEquals("R510XXU0AZD1", b.buildName)
        assertEquals(Model.Buds2Pro, b.detectedModel)
        assertTrue(b.isCompatibleWith(Model.Buds2Pro)); assertFalse(b.isCompatibleWith(Model.Buds3))

        val s1 = b.getSegmentById(1)!!
        assertEquals(44L, s1.position); assertEquals(20L, s1.size); assertContentEquals(seg1Data, s1.rawData)
        assertEquals(crcOf(seg1Data).toLong(), s1.crc32) // signed widening like C#
        assertContentEquals(seg2Data, b.getSegmentById(2)!!.rawData)
        assertNull(b.getSegmentById(3))
        assertTrue(b.verifySegmentCrcs().isEmpty())

        // SerializeTable: crc32 | count(u8) | (id u8, size i32, crc i32)*
        val t = b.serializeTable()
        val exp = ByteArrayOutputStream()
        le(exp, 0x11223344); exp.write(2)
        exp.write(1); le(exp, 20); le(exp, crcOf(seg1Data))
        exp.write(2); le(exp, seg2Data.size); le(exp, crcOf(seg2Data))
        assertContentEquals(exp.toByteArray(), t)
        assertEquals(5 + 9 * 2, t.size)

        assertEquals("Magic=CAFECAFE, TotalSize=${raw.size}, SegmentCount=2, CRC32=0x11223344", b.toString())
        val neg = FirmwareBinary(buildBinary(listOf(Seg(7, seg1Data, crc = 0xC90DC1F5.toInt()))), "x")
        assertEquals("ID=7, Offset=0x001C, Size=20, CRC32=0xFFFFFFFFC90DC1F5", neg.segments[0].toString())
        assertEquals(listOf(7L), neg.verifySegmentCrcs())
        assertNull(neg.detectedModel)
    }

    @Test fun parseErrors() {
        fun code(data: ByteArray) = assertFailsWith<FirmwareParseException> { FirmwareBinary(data, "x") }.errorCode
        assertEquals(FirmwareParseException.Code.InvalidMagic, code(buildBinary(listOf(Seg(1, seg1Data)), magic = 0x42434F4D)))
        assertEquals(FirmwareParseException.Code.SizeZero, code(buildBinary(listOf(Seg(1, seg1Data)), totalSize = 0)))
        assertEquals(FirmwareParseException.Code.NoSegmentsFound, code(buildBinary(emptyList())))
        assertEquals(FirmwareParseException.Code.Unknown, code(bytes(0xFE, 0xCA)))                      // EOF in magic
        assertEquals(FirmwareParseException.Code.Unknown, code(buildBinary(listOf(Seg(1, seg1Data))).copyOf(20))) // EOF in table
        val negCount = buildBinary(listOf(Seg(1, seg1Data))).also { it[8] = 0xFF.toByte(); it[9] = 0xFF.toByte(); it[10] = 0xFF.toByte(); it[11] = 0xFF.toByte() }
        assertEquals(FirmwareParseException.Code.Unknown, code(negCount))
        // Positive position + negative size: ReadBytes(-1) -> ArgumentOutOfRange -> Unknown
        assertEquals(FirmwareParseException.Code.Unknown, code(buildBinary(listOf(Seg(1, seg1Data, sizeOverride = -1)))))
        val e = assertFailsWith<FirmwareParseException> { FirmwareBinary(bytes(1, 2, 3, 4), "x") }
        assertEquals("InvalidMagic: ${FirmwareParseException.MSG_NO_MAGIC}", e.message)
        val te = FirmwareTransferException(e)
        assertEquals(FirmwareTransferException.Code.ParseFail, te.errorCode)
        assertEquals("InvalidMagic", te.errorName)
    }

    @Test fun lenientSegmentReads() {
        // Negative position: Seek fails with IOException -> empty data, parsing continues
        val a = FirmwareBinary(buildBinary(listOf(Seg(1, seg1Data, posOverride = -5))), "x")
        assertEquals(0, a.segments[0].rawData.size); assertEquals(20L, a.segments[0].size)
        // Segment running past EOF: truncated
        val b = FirmwareBinary(buildBinary(listOf(Seg(1, seg1Data, sizeOverride = 1000))), "x")
        assertEquals(20 + 4, b.segments[0].rawData.size)
        // Position beyond EOF: empty
        val c = FirmwareBinary(buildBinary(listOf(Seg(1, seg1Data, posOverride = 5000))), "x")
        assertEquals(0, c.segments[0].rawData.size)
    }

    @Test fun nestedBinaryOnlyWithFullAnalysis() {
        val inner = buildBinary(listOf(Seg(9, "SM-R630".toByteArray())))
        val raw = buildBinary(listOf(Seg(1, inner)))
        assertNull(FirmwareBinary(raw, "x").segments[0].nestedBinary)
        val nested = FirmwareBinary(raw, "x", fullAnalysis = true).segments[0].nestedBinary!!
        assertEquals("0x001C (nested)", nested.buildName)
        assertEquals(9L, nested.segments[0].id)
        // Model detection is reverse-ordered: Buds3Pro (SM-R630) found in the outer binary too
        assertEquals(Model.Buds3Pro, FirmwareBinary(raw, "x").detectedModel)
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Encoders / decoders
    // ---------------------------------------------------------------------------------------------------------------

    @Test fun controlEncoderLayout() {
        val m = FotaEncoders.control(FirmwareConstants.ControlId.SendMtu, 512)
        assertEquals(MsgId.FOTA_CONTROL, m.id); assertEquals(MsgType.Response, m.type); assertFalse(m.isFragment)
        assertContentEquals(bytes(0, 0x00, 0x02), m.payload)
        assertContentEquals(bytes(0, 0x8A, 0x02), FotaEncoders.control(FirmwareConstants.ControlId.SendMtu, 900).payload) // 650
        assertContentEquals(bytes(1, 0x84, 0x03), FotaEncoders.control(FirmwareConstants.ControlId.ReadyToDownload, 900).payload) // no clamp
        assertContentEquals(bytes(0, 0xFF, 0xFF), FotaEncoders.control(FirmwareConstants.ControlId.SendMtu, -1).payload)
        // Frame: modern header, response flag 0x10
        val frame = m.encode(spec)
        assertContentEquals(bytes(0xFD, 6, 0x10, 188, 0, 0, 2), frame.copyOf(7))
    }

    @Test fun downloadDataEncoderLayout() {
        val b = sampleBinary()
        // Not last: header bit 31 set, mtu bytes
        val m1 = FotaEncoders.downloadData(b, 1, 0, 8)
        assertEquals(MsgId.FOTA_DOWNLOAD_DATA, m1.id); assertEquals(MsgType.Response, m1.type); assertTrue(m1.isFragment)
        assertContentEquals(bytes(0, 0, 0, 0x80) + seg1Data.copyOfRange(0, 8), m1.payload)
        assertFalse(FotaEncoders.isLastFragment(b, 1, 0, 8))
        val m2 = FotaEncoders.downloadData(b, 1, 8, 8)
        assertContentEquals(bytes(8, 0, 0, 0x80) + seg1Data.copyOfRange(8, 16), m2.payload)
        // Last: remaining bytes, bit 31 clear
        assertTrue(FotaEncoders.isLastFragment(b, 1, 16, 8))
        assertContentEquals(bytes(16, 0, 0, 0) + seg1Data.copyOfRange(16, 20), FotaEncoders.downloadData(b, 1, 16, 8).payload)
        // Exactly at boundary (offset + mtu == size) is last
        assertContentEquals(bytes(12, 0, 0, 0) + seg1Data.copyOfRange(12, 20), FotaEncoders.downloadData(b, 1, 12, 8).payload)
        // Past end / unknown segment: empty fragment
        assertEquals(0, FotaEncoders.downloadData(b, 1, 24, 8).payload.size)
        assertEquals(0, FotaEncoders.downloadData(b, 5, 0, 8).payload.size)
        assertTrue(FotaEncoders.isLastFragment(b, 5, 0, 8))
        // Frame header has fragment (0x20) and response (0x10) flags
        val frame = m1.encode(spec)
        assertEquals(1 + 12 + 2, frame[1].toInt()); assertEquals(0x30, frame[2].toInt())
        assertEquals(0x7FFFFFFF, FotaEncoders.makeFragmentHeader(true, 0xFFFFFFFFL))
        // MTU 0 (download before MTU): header only
        assertContentEquals(bytes(0, 0, 0, 0x80), FotaEncoders.downloadData(b, 1, 0, 0).payload)
    }

    @Test fun truncatedSegmentThrowsInsteadOfSendingGarbage() {
        val b = FirmwareBinary(buildBinary(listOf(Seg(1, seg1Data, sizeOverride = 1000))), "x")
        assertFailsWith<IndexOutOfBoundsException> { FotaEncoders.downloadData(b, 1, 16, 16) }
    }

    @Test fun decoders() {
        fun msg(id: MsgId, vararg p: Int) = SppMessage(id, MsgType.Request, bytes(*p))
        assertEquals(3, FotaSession.decode(msg(MsgId.FOTA_OPEN, 3)).resultCode)
        assertEquals(FotaControl(0, 0, 650), FotaControl.decode(msg(MsgId.FOTA_CONTROL, 0, 0x00, 0x04)))
        assertEquals(FotaControl(0, 0, 512), FotaControl.decode(msg(MsgId.FOTA_CONTROL, 0, 0x00, 0x02)))
        assertEquals(FotaControl(1, 2, 0), FotaControl.decode(msg(MsgId.FOTA_CONTROL, 1, 2, 0)))
        assertEquals(FotaControl(1, -1, 0), FotaControl.decode(msg(MsgId.FOTA_CONTROL, 1, 0xFF, 0xFF)))
        assertEquals(FirmwareConstants.ControlId.Unknown, FotaControl.decode(msg(MsgId.FOTA_CONTROL, 7)).controlId)
        assertEquals(FotaDownloadDataRequest(true, 0x7F030201, 5), FotaDownloadDataRequest.decode(msg(MsgId.FOTA_DOWNLOAD_DATA, 1, 2, 3, 0xFF, 5)))
        assertEquals(FotaDownloadDataRequest(false, 0x100, 255), FotaDownloadDataRequest.decode(msg(MsgId.FOTA_DOWNLOAD_DATA, 0, 1, 0, 0, 255)))
        assertEquals(FotaUpdate(0, 42, 0, 9), FotaUpdate.decode(msg(MsgId.FOTA_UPDATE, 0, 42, 9)))
        assertEquals(FotaUpdate(1, 0, 3, 4), FotaUpdate.decode(msg(MsgId.FOTA_UPDATE, 1, 3, 4)))
        assertEquals(FotaResult(1, 2), FotaResult.decode(msg(MsgId.FOTA_RESULT, 1, 2)))
        // Too short -> InvalidPacketException (C#: decoder throws, message dropped)
        assertFailsWith<InvalidPacketException> { FotaUpdate.decode(msg(MsgId.FOTA_UPDATE, 0, 42)) }
        assertFailsWith<InvalidPacketException> { FotaControl.decode(msg(MsgId.FOTA_CONTROL, 0, 1)) }
        assertFailsWith<InvalidPacketException> { FotaDownloadDataRequest.decode(msg(MsgId.FOTA_DOWNLOAD_DATA, 0, 0, 0, 0)) }
        assertFailsWith<InvalidPacketException> { FotaSession.decode(msg(MsgId.FOTA_OPEN)) }
    }

    @Test fun progressEstimateMatchesCSharpFloatMath() {
        assertEquals(0L, estimateBytes(6407748, 0))
        assertEquals(6407748L, estimateBytes(6407748, 100))
        // float(6407748) * 0.5f = 3203874 exactly
        assertEquals(3203874L, estimateBytes(6407748, 50))
        assertEquals(Math.rint((6407748f * (33 / 100f)).toDouble()).toLong(), estimateBytes(6407748, 33))
        assertEquals(2L, estimateBytes(5, 50)) // 2.5 -> banker's rounding -> 2
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Transfer state machine
    // ---------------------------------------------------------------------------------------------------------------

    private class FakeScheduler : FotaScheduler {
        inner class Task(val delay: Long, val run: () -> Unit) { var cancelled = false }
        val tasks = mutableListOf<Task>()
        val pending get() = tasks.filter { !it.cancelled }
        override fun schedule(delayMs: Long, task: () -> Unit): FotaTimerHandle {
            val t = Task(delayMs, task); tasks += t
            return FotaTimerHandle { t.cancelled = true }
        }
        fun fireAll() { pending.forEach { it.cancelled = true; it.run() } }
    }

    private class Recorder : FirmwareTransferListener {
        val events = mutableListOf<String>()
        val errors = mutableListOf<FirmwareTransferException>()
        val progress = mutableListOf<FirmwareProgress>()
        val blocks = mutableListOf<FirmwareBlockChanged>()
        override fun onStateChanged(state: FirmwareTransfer.State) { events += "state:$state" }
        override fun onProgress(progress: FirmwareProgress) { this.progress += progress; events += "progress:${progress.percent}" }
        override fun onMtuChanged(mtu: Int) { events += "mtu:$mtu" }
        override fun onCurrentSegmentIdChanged(segmentId: Int) { events += "segment:$segmentId" }
        override fun onCurrentBlockChanged(block: FirmwareBlockChanged) { blocks += block; events += "block" }
        override fun onError(error: FirmwareTransferException) { errors += error; events += "error:${error.errorCode}" }
        override fun onFinished() { events += "finished" }
        override fun onReconnectRequested() { events += "reconnect" }
    }

    private fun dev(id: MsgId, vararg p: Int) = SppMessage(id, MsgType.Request, bytes(*p))

    private fun setup(binary: FirmwareBinary = sampleBinary()): Triple<FirmwareTransfer, MutableList<SppMessage>, Pair<FakeScheduler, Recorder>> {
        val sent = mutableListOf<SppMessage>()
        val sched = FakeScheduler()
        val rec = Recorder()
        val t = FirmwareTransfer(spec, binary, { sent += it }, sched)
        t.addListener(rec)
        return Triple(t, sent, sched to rec)
    }

    @Test fun fullHandshake() {
        val binary = sampleBinary()
        val (t, sent, sr) = setup(binary)
        val (sched, rec) = sr

        // Ignored before start
        t.onMessage(dev(MsgId.FOTA_OPEN, 0))
        assertTrue(sent.isEmpty()); assertTrue(rec.events.isEmpty())

        t.start()
        assertEquals(FirmwareTransfer.State.InitializingSession, t.state)
        assertEquals(1, sent.size)
        assertEquals(SppMessage(MsgId.FOTA_OPEN, MsgType.Request, binary.serializeTable()), sent[0])
        assertEquals(listOf(20_000L), sched.pending.map { it.delay }) // session timeout armed

        // Session opened -> session timeout stopped, control timeout armed
        t.onMessage(dev(MsgId.FOTA_OPEN, 0))
        assertEquals(1, sched.pending.size); assertEquals(2, sched.tasks.size); assertTrue(sched.tasks[0].cancelled)

        // MTU: device asks 8 -> echo, control timeout stopped
        t.onMessage(dev(MsgId.FOTA_CONTROL, 0, 8, 0))
        assertEquals(8, t.mtuSize)
        assertEquals(FotaEncoders.control(0, 8), sent.last())
        assertTrue(sched.pending.isEmpty())

        // Ready to download segment 1 -> echo
        t.onMessage(dev(MsgId.FOTA_CONTROL, 1, 1, 0))
        assertEquals(1, t.currentSegment)
        assertEquals(SppMessage(MsgId.FOTA_CONTROL, MsgType.Response, bytes(1, 1, 0)), sent.last())

        // Device requests 3 packets from offset 0 -> 8 + 8 + 4 (last) bytes
        val before = sent.size
        t.onMessage(dev(MsgId.FOTA_DOWNLOAD_DATA, 0, 0, 0, 0, 3))
        assertEquals(FirmwareTransfer.State.Uploading, t.state)
        val data = sent.subList(before, sent.size)
        assertEquals(3, data.size)
        assertTrue(data.all { it.id == MsgId.FOTA_DOWNLOAD_DATA && it.isFragment && it.type == MsgType.Response })
        assertContentEquals(bytes(0, 0, 0, 0x80) + seg1Data.copyOfRange(0, 8), data[0].payload)
        assertContentEquals(bytes(8, 0, 0, 0x80) + seg1Data.copyOfRange(8, 16), data[1].payload)
        assertContentEquals(bytes(16, 0, 0, 0) + seg1Data.copyOfRange(16, 20), data[2].payload)
        assertTrue(t.lastFragment); assertEquals(16L, t.lastSegmentOffset)
        assertEquals(FirmwareBlockChanged(1, 0, 24, 3, 20, crcOf(seg1Data)), rec.blocks.single())

        // Segment 2, re-request (NAK bit set) from offset 8
        t.onMessage(dev(MsgId.FOTA_CONTROL, 1, 2, 0))
        t.onMessage(dev(MsgId.FOTA_DOWNLOAD_DATA, 8, 0, 0, 0x80, 1))
        assertContentEquals(bytes(8, 0, 0, 0) + seg2Data.copyOfRange(8, seg2Data.size), sent.last().payload)

        // Copy progress
        t.onMessage(dev(MsgId.FOTA_UPDATE, 0, 50, 0))
        assertEquals(FirmwareProgress(50, estimateBytes(binary.totalSize, 50), binary.totalSize), rec.progress.single())
        // Short percent update is dropped (C# decoder reads byte 2)
        t.onMessage(dev(MsgId.FOTA_UPDATE, 0, 60))
        assertEquals(1, rec.progress.size)

        // Result OK -> response [1], finished, then reset
        t.onMessage(dev(MsgId.FOTA_RESULT, 0, 0))
        assertEquals(SppMessage(MsgId.FOTA_RESULT, MsgType.Response, bytes(1)), sent.last())
        assertEquals(FirmwareTransfer.State.Ready, t.state)
        assertFalse(t.isInProgress())
        assertTrue(rec.errors.isEmpty())
        val tail = rec.events.takeLast(3)
        assertEquals(listOf("finished", "state:Ready", "reconnect"), tail)
        assertEquals(listOf("state:InitializingSession", "mtu:8", "segment:1", "state:Uploading", "block", "segment:2", "block", "progress:50"),
            rec.events.dropLast(3))

        // Further messages ignored
        val n = sent.size
        t.onMessage(dev(MsgId.FOTA_CONTROL, 0, 8, 0))
        assertEquals(n, sent.size)
    }

    @Test fun stateChangeCompletionAndCopyFail() {
        val (t, sent, sr) = setup()
        t.start(); t.onMessage(dev(MsgId.FOTA_OPEN, 0))
        t.onMessage(dev(MsgId.FOTA_UPDATE, 1, 0, 0))
        assertEquals(SppMessage(MsgId.FOTA_UPDATE, MsgType.Response, bytes(1)), sent.last())
        assertTrue("finished" in sr.second.events)
        assertEquals(FirmwareTransfer.State.Ready, t.state)

        val (t2, sent2, sr2) = setup()
        t2.start(); t2.onMessage(dev(MsgId.FOTA_UPDATE, 1, 2, 7))
        assertEquals(SppMessage(MsgId.FOTA_UPDATE, MsgType.Response, bytes(1)), sent2.last())
        val e = sr2.second.errors.single()
        assertEquals(FirmwareTransferException.Code.CopyFail, e.errorCode)
        assertEquals(FirmwareTransferException.MSG_COPY.format(7), e.errorMessage)
        // C# order: Cancel (state Ready + reconnect) runs before the UI's error handler
        assertEquals(listOf("state:Ready", "reconnect", "error:CopyFail"), sr2.second.events.takeLast(3))
        assertTrue(sr2.first.pending.isEmpty())
    }

    @Test fun sessionAndVerifyFailures() {
        val (t, _, sr) = setup()
        t.start(); t.onMessage(dev(MsgId.FOTA_OPEN, 2))
        assertEquals(FirmwareTransferException.Code.SessionFail, sr.second.errors.single().errorCode)
        assertEquals("Failed to open a new session. The device returned an error code (2)", sr.second.errors.single().errorMessage)
        assertFalse(t.isInProgress())
        assertTrue(sr.first.pending.isEmpty())

        val (t2, sent2, sr2) = setup()
        t2.start(); t2.onMessage(dev(MsgId.FOTA_RESULT, 1, 9))
        assertEquals(SppMessage(MsgId.FOTA_RESULT, MsgType.Response, bytes(1)), sent2.last())
        assertEquals(FirmwareTransferException.Code.VerifyFail, sr2.second.errors.single().errorCode)
    }

    @Test fun timeouts() {
        val (t, _, sr) = setup()
        t.start()
        sr.first.fireAll()
        assertEquals(FirmwareTransferException.Code.SessionTimeout, sr.second.errors.single().errorCode)
        assertEquals(FirmwareTransfer.State.Ready, t.state)

        val (t2, _, sr2) = setup()
        t2.start(); t2.onMessage(dev(MsgId.FOTA_OPEN, 0))
        t2.onMessage(dev(MsgId.FOTA_CONTROL, 1, 1, 0)) // ReadyToDownload does NOT stop the control timeout (as in C#)
        sr2.first.fireAll()
        assertEquals(FirmwareTransferException.Code.ControlTimeout, sr2.second.errors.single().errorCode)

        // A stale timer callback after cancel does nothing
        val (t3, _, sr3) = setup()
        t3.start()
        val task = sr3.first.tasks.single()
        t3.cancel()
        task.run()
        assertTrue(sr3.second.errors.isEmpty())
    }

    @Test fun startWhileRunningCancelsLikeCSharp() {
        val (t, sent, sr) = setup()
        t.start()
        t.start()
        assertEquals(FirmwareTransferException.Code.InProgress, sr.second.errors.single().errorCode)
        assertEquals(FirmwareTransfer.State.Ready, t.state)
        assertEquals(1, sent.size)
        // Can be restarted afterwards
        t.start()
        assertEquals(2, sent.size); assertTrue(t.isInProgress())
    }

    @Test fun disconnectAndSendFailure() {
        val (t, _, sr) = setup()
        t.onDisconnected()
        assertTrue(sr.second.errors.isEmpty())
        t.start(); t.onDisconnected()
        assertEquals(FirmwareTransferException.Code.Disconnected, sr.second.errors.single().errorCode)

        val rec = Recorder()
        var calls = 0
        val t2 = FirmwareTransfer(spec, sampleBinary(), { calls++; if (calls > 1) throw java.io.IOException("socket closed") }, FakeScheduler())
        t2.addListener(rec)
        t2.start()
        t2.onMessage(dev(MsgId.FOTA_CONTROL, 0, 8, 0))
        assertEquals(FirmwareTransferException.Code.Disconnected, rec.errors.single().errorCode)
        assertFalse(t2.isInProgress())
    }

    @Test fun truncatedSegmentFailsTransfer() {
        val b = FirmwareBinary(buildBinary(listOf(Seg(1, seg1Data, sizeOverride = 1000))), "x")
        val (t, sent, sr) = setup(b)
        t.start(); t.onMessage(dev(MsgId.FOTA_CONTROL, 0, 16, 0)); t.onMessage(dev(MsgId.FOTA_CONTROL, 1, 1, 0))
        val n = sent.size
        t.onMessage(dev(MsgId.FOTA_DOWNLOAD_DATA, 0, 0, 0, 0, 3))
        assertEquals(n + 1, sent.size) // first 16 bytes exist, second packet cannot be built
        assertEquals(FirmwareTransferException.Code.Unknown, sr.second.errors.single().errorCode)
    }

    @Test fun rejectsUnsupportedDevices() {
        assertFailsWith<IllegalArgumentException> { FirmwareTransfer(DeviceSpecs.byModel(Model.Buds)!!, sampleBinary(), {}) }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Remote
    // ---------------------------------------------------------------------------------------------------------------

    @Test fun remoteIndexParsingAndFilters() {
        val json = """[{"model":"Buds2Pro","modelString":"R510","buildName":"R510XXU0AZD1","region":"XX","bootloaderVersion":"U0",
            "reservedField":"A","year":2026,"month":4,"revision":1},
            {"Model":"buds3","BuildName":"R530XXU0AZB2","year":null,"extra":[1,2.5,{"a":"A\n"}],"ok":true},
            {"model":"FutureBuds","buildName":"R999XXU0AAA1"}]"""
        val list = FirmwareRemoteClient.parseIndex(json)
        assertEquals(3, list.size)
        assertEquals(FirmwareRemoteBinary("R510XXU0AZD1", Model.Buds2Pro, "XX", "U0", "A", 2026, 4, 1), list[0])
        assertEquals(Model.Buds3, list[1].model); assertNull(list[1].year); assertNull(list[1].region)
        assertNull(list[2].model)

        val item = list[0]
        assertTrue(FirmwareRemoteFilters.filterByModel(item, Model.Buds2Pro))
        assertFalse(FirmwareRemoteFilters.filterByModel(item, Model.Buds3))
        assertTrue(FirmwareRemoteFilters.filterByVersion(item, "R510XXU0AZC4"))
        assertTrue(FirmwareRemoteFilters.filterByVersion(item, "R510XXU0AYF1"))
        assertFalse(FirmwareRemoteFilters.filterByVersion(item, "R510XXU0AZD1")) // equal
        assertFalse(FirmwareRemoteFilters.filterByVersion(item, "R510XXU0AZE1")) // older
        assertFalse(FirmwareRemoteFilters.filterByVersion(item, "R510XXU0AZD"))  // wrong length
        assertFalse(FirmwareRemoteFilters.filterByVersion(item, null))
        assertFailsWith<IllegalArgumentException> { FirmwareRemoteClient.parseIndex("{") }
    }
}
