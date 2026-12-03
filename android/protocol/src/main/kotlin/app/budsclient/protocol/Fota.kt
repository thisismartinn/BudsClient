package app.budsclient.protocol

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException

/*
 * Port of GalaxyBudsClient/Model/Firmware/ (FirmwareBinary, FirmwareSegment, FirmwareConstants, exceptions, event args)
 * and of Message/Encoder/Fota*.cs + Message/Decoder/Fota*.cs.
 *
 * All integers on the wire / in the binary are little-endian, exactly like .NET's BinaryReader/BinaryWriter/BitConverter.
 */

// ---------------------------------------------------------------------------------------------------------------------
// Constants (FirmwareConstants.cs)
// ---------------------------------------------------------------------------------------------------------------------

object FirmwareConstants {
    /** SessionResultCodes (informational only; the C# only checks `ResultCode != 0`). */
    enum class SessionResultCode(val id: Int) {
        Closed(0), Opening(1), OpenedAndPending(2), Opened(3), OpenedAndDownloadComplete(4),
        Closing(5), Aborting(6), AbortingAndWaitingWriteEvent(7);
        companion object { fun from(id: Int) = entries.firstOrNull { it.id == id } }
    }

    /** ControlIds. Raw values other than 0/1 are "unknown" (C# casts any byte into the enum). */
    enum class ControlId(val id: Int) {
        SendMtu(0), ReadyToDownload(1), Unknown(2);
        companion object { fun from(id: Int) = entries.firstOrNull { it.id == id } ?: Unknown }
    }

    /** UpdateIds. Raw values other than 0/1 are "unknown". */
    enum class UpdateId(val id: Int) {
        Percent(0), StateChange(1), Unknown(2);
        companion object { fun from(id: Int) = entries.firstOrNull { it.id == id } ?: Unknown }
    }

    /** FotaControlDecoder/FotaControlEncoder clamp the MTU to this value. */
    const val MAX_MTU = 650
}

// ---------------------------------------------------------------------------------------------------------------------
// Exceptions / event args
// ---------------------------------------------------------------------------------------------------------------------

/** Port of FirmwareParseException. [message] is "$code: $errorMessage" like the C#. */
class FirmwareParseException(val errorCode: Code, val errorMessage: String, cause: Throwable? = null) :
    Exception("$errorCode: $errorMessage", cause) {
    enum class Code { InvalidMagic, SizeZero, NoSegmentsFound, Unknown }
    val errorName: String get() = errorCode.name

    companion object {
        // English strings from GalaxyBudsClient/i18n/en.axaml
        const val MSG_NO_MAGIC = "This is not a valid firmware binary. Invalid magic value found in file header."
        const val MSG_SIZE_NULL = "This firmware binary has its size set to zero and cannot be used for flashing. Please choose another one."
        const val MSG_NO_SEGMENTS = "This firmware binary does not contain any binary segments and is empty. Please choose another one."
        const val MSG_UNKNOWN = "Unexpected error while decoding the firmware binary. This firmware archive might be corrupted.\n\nDetails:"
    }
}

/** Port of FirmwareTransferException. */
class FirmwareTransferException private constructor(
    val errorCode: Code,
    val errorName: String,
    val errorMessage: String,
    cause: Throwable?,
) : Exception("${if (cause is FirmwareParseException) cause.errorCode.name else errorCode.name}: $errorMessage", cause) {

    enum class Code {
        SessionTimeout, ControlTimeout, CopyTimeout,
        ParseFail, SessionFail, CopyFail, VerifyFail,
        BatteryLow, InProgress, Disconnected, Unknown
    }

    constructor(code: Code, message: String, cause: Throwable? = null) : this(code, code.name, message, cause)
    constructor(ex: FirmwareParseException) : this(Code.ParseFail, ex.errorName, ex.errorMessage, ex)

    companion object {
        // English strings from GalaxyBudsClient/i18n/en.axaml
        const val MSG_CONNECTION = "Lost connection to the device. The firmware transfer has been cancelled."
        const val MSG_SESSION = "Failed to open a new session. The device returned an error code (%d)"
        const val MSG_COPY = "Failed to copy firmware binary. Please reconnect and try again. Error code returned by device: %d"
        const val MSG_VERIFY = "Failed to verify/install firmware binary. Please reconnect and try again. Error code returned by device: %d"
        const val MSG_CONNECTION_PRECHECK = "The device is currently not connected. Please check your Bluetooth system settings and reconnect."
        const val MSG_PENDING = "Another firmware transfer is already in progress. Please cancel it properly first."
        const val MSG_LOW_BATTERY = "Battery too low. Please charge your earbuds over 15% first."
        const val MSG_SESSION_TIMEOUT = "Timed out while waiting for the device to open a new session"
        const val MSG_CONTROL_TIMEOUT = "Timed out while waiting for the device to return a control block"
    }
}

/** Port of FirmwareProgressEventArgs. */
data class FirmwareProgress(val percent: Int, val currentEstimatedByteCount: Long, val totalByteCount: Long)

/** Port of FirmwareBlockChangedEventArgs. [packetCount] is the unsigned byte value (0..255). */
data class FirmwareBlockChanged(
    val segmentId: Int,
    val offset: Int,
    val offsetEnd: Int,
    val packetCount: Int,
    val segmentSize: Int,
    val segmentCrc32: Int,
)

// ---------------------------------------------------------------------------------------------------------------------
// Binary parsing (FirmwareBinary.cs / FirmwareSegment.cs)
// ---------------------------------------------------------------------------------------------------------------------

/** Minimal stand-in for .NET's BinaryReader over a MemoryStream (little-endian, EOF -> [EOFException]). */
internal class LeReader(val data: ByteArray) {
    var position: Long = 0

    fun readInt32(): Int {
        if (position < 0 || position + 4 > data.size) throw EOFException("Unable to read beyond the end of the stream.")
        val p = position.toInt()
        position += 4
        return (data[p].toInt() and 0xFF) or ((data[p + 1].toInt() and 0xFF) shl 8) or
            ((data[p + 2].toInt() and 0xFF) shl 16) or ((data[p + 3].toInt() and 0xFF) shl 24)
    }

    fun readUInt32(): Long = readInt32().toLong() and 0xFFFFFFFFL

    /** MemoryStream.Seek(offset, Begin): negative -> IOException; beyond the end is allowed. */
    fun seekBegin(offset: Long) {
        if (offset < 0) throw IOException("An attempt was made to move the position before the beginning of the stream.")
        position = offset
    }

    /** BinaryReader.ReadBytes(count): negative -> ArgumentOutOfRange; returns fewer bytes at end of stream. */
    fun readBytes(count: Int): ByteArray {
        require(count >= 0) { "Non-negative number required. (Parameter 'count')" }
        if (position >= data.size) return ByteArray(0)
        val start = position.toInt()
        val end = minOf(data.size.toLong(), position + count).toInt()
        position = end.toLong()
        return data.copyOfRange(start, end)
    }
}

/**
 * Port of FirmwareSegment. Numeric fields are read as signed Int32 and widened to Long (exactly like the C#), so a
 * CRC with the top bit set is negative here too.
 */
class FirmwareSegment internal constructor(reader: LeReader, fullAnalysis: Boolean) {
    val id: Long = reader.readInt32().toLong()
    val crc32: Long = reader.readInt32().toLong()
    val position: Long = reader.readInt32().toLong()
    val size: Long = reader.readInt32().toLong()

    /**
     * Segment payload. Empty if [position] is negative (C#: IOException from Seek, caught). Truncated (shorter than
     * [size]) if the segment extends beyond the end of the file (C#: BinaryReader.ReadBytes returns fewer bytes).
     */
    val rawData: ByteArray
    val nestedBinary: FirmwareBinary?

    init {
        var raw: ByteArray
        try {
            val prev = reader.position
            reader.seekBegin(position) // ScopedSeek: restore position afterwards
            try {
                raw = reader.readBytes(size.toInt()) // negative size -> IllegalArgumentException (not caught here)
            } finally {
                reader.position = prev
            }
        } catch (e: IOException) {
            raw = ByteArray(0)
        }
        rawData = raw

        nestedBinary = if (fullAnalysis && rawData.size >= 4 && LeReader(rawData).readUInt32() == FirmwareBinary.FOTA_BIN_MAGIC) {
            FirmwareBinary(rawData, "0x" + "%04X".format(position) + " (nested)", true)
        } else null
    }

    override fun toString(): String =
        "ID=$id, Offset=0x${"%04X".format(position)}, Size=$size, CRC32=0x${"%04X".format(crc32)}"
}

/**
 * Port of FirmwareBinary. Throws [FirmwareParseException] (any non-parse exception is wrapped as
 * [FirmwareParseException.Code.Unknown], like the C#).
 *
 * The C# performs no CRC verification of the segments or the file: [crc32] is simply the last 4 bytes of the file and each
 * segment's CRC is copied from the segment table into the FOTA_OPEN table, where the *device* verifies it. This port
 * does the same. [verifySegmentCrcs] is an optional extra (not used by the C#).
 *
 * [buildName] is not extracted from the binary: as in FirmwarePageViewModel, the caller passes the remote
 * `FirmwareRemoteBinary.buildName` (or "Unknown build name" if null) or, for side-loaded files, the file name.
 */
class FirmwareBinary(data: ByteArray, val buildName: String, fullAnalysis: Boolean = false) {
    val magic: Long
    val totalSize: Long
    val segmentsCount: Long
    val crc32: Int
    val segments: List<FirmwareSegment>
    val detectedModel: Model?

    init {
        val reader = LeReader(data)
        try {
            magic = reader.readUInt32()
            // C#: magic == FOTA_BIN_MAGIC_COMBINATION or ASCII ":02000004FE00FC" prefix (internal BCOM debug firmware) only
            // triggers a Sentry report + fatal log; parsing then fails on the magic check below anyway.
            if (magic != FOTA_BIN_MAGIC) {
                throw FirmwareParseException(FirmwareParseException.Code.InvalidMagic, FirmwareParseException.MSG_NO_MAGIC)
            }

            totalSize = reader.readInt32().toLong()
            if (totalSize == 0L) {
                throw FirmwareParseException(FirmwareParseException.Code.SizeZero, FirmwareParseException.MSG_SIZE_NULL)
            }

            segmentsCount = reader.readInt32().toLong()
            if (segmentsCount == 0L) {
                throw FirmwareParseException(FirmwareParseException.Code.NoSegmentsFound, FirmwareParseException.MSG_NO_SEGMENTS)
            }
            // C#: new FirmwareSegment[negative] -> OverflowException -> Unknown
            require(segmentsCount > 0) { "Arithmetic operation resulted in an overflow." }

            val list = ArrayList<FirmwareSegment>()
            for (i in 0 until segmentsCount) {
                list += FirmwareSegment(reader, fullAnalysis) // EOF on a huge count -> Unknown (C#: OOM/EOF -> Unknown)
            }
            segments = list

            reader.position = data.size - 4L // Seek(-4, SeekOrigin.End)
            crc32 = reader.readInt32()

            detectedModel = detectModel(data)
        } catch (e: FirmwareParseException) {
            throw e
        } catch (e: Exception) {
            throw FirmwareParseException(FirmwareParseException.Code.Unknown, "${FirmwareParseException.MSG_UNKNOWN}\n$e", e)
        }
    }

    /**
     * SerializeTable(): payload of FOTA_OPEN.
     * Layout: crc32 (int32 LE) | segmentCount (u8) | per segment: id (u8) | size (int32 LE) | crc32 (int32 LE).
     */
    fun serializeTable(): ByteArray {
        val out = ByteArrayOutputStream(5 + 9 * segments.size)
        writeInt32(out, crc32)
        out.write(segmentsCount.toInt() and 0xFF)
        for (s in segments) {
            out.write(s.id.toInt() and 0xFF)
            writeInt32(out, s.size.toInt())
            writeInt32(out, s.crc32.toInt())
        }
        return out.toByteArray()
    }

    fun getSegmentById(id: Int): FirmwareSegment? = segments.firstOrNull { it.id == id.toLong() }

    /**
     * Not part of the C#: checks each segment's stored CRC32 (zlib/IEEE) against its data. Returns the ids of segments
     * that do not match (empty = all OK). Truncated segments never match.
     */
    fun verifySegmentCrcs(): List<Long> = segments.filter { s ->
        if (s.rawData.size.toLong() != s.size) return@filter true
        val crc = java.util.zip.CRC32().apply { update(s.rawData) }.value
        crc != (s.crc32 and 0xFFFFFFFFL)
    }.map { it.id }

    /**
     * Safety check from FirmwarePageViewModel.PrepareInstallation: the C# refuses to flash if the model detected in the
     * binary differs from the connected model (taken from DEBUG_SKU via [DebugSku.modelFromSku] if available, else the
     * current model). A binary without a detectable model is allowed (C# logs a warning and continues).
     */
    fun isCompatibleWith(connectedModel: Model): Boolean = detectedModel == null || detectedModel == connectedModel

    override fun toString(): String =
        "Magic=${"%02X".format(magic)}, TotalSize=$totalSize, SegmentCount=$segmentsCount, CRC32=0x${"%02X".format(crc32)}"

    companion object {
        const val FOTA_BIN_MAGIC = 0xCAFECAFEL
        const val FOTA_BIN_MAGIC_COMBINATION = 0x42434F4DL

        /**
         * DetectModel(): iterates models in reverse declaration order (skipping NULL) and returns the first whose
         * firmware pattern (ASCII) occurs anywhere in [data]. Like the C# Boyer-Moore helper, throws if a pattern is
         * longer than [data].
         */
        fun detectModel(data: ByteArray): Model? {
            for (model in Model.entries.reversed()) {
                if (model == Model.NULL) continue
                val pattern = model.fwPattern.toByteArray(Charsets.US_ASCII)
                if (pattern.size > data.size) throw IllegalStateException("Search Pattern length exceeds search array length.")
                if (indexOf(data, pattern) >= 0) return model
            }
            return null
        }

        private fun indexOf(data: ByteArray, pattern: ByteArray): Int {
            if (pattern.isEmpty()) return 0
            outer@ for (i in 0..data.size - pattern.size) {
                for (j in pattern.indices) if (data[i + j] != pattern[j]) continue@outer
                return i
            }
            return -1
        }

        internal fun writeInt32(out: ByteArrayOutputStream, v: Int) {
            out.write(v and 0xFF); out.write((v shr 8) and 0xFF); out.write((v shr 16) and 0xFF); out.write((v ushr 24) and 0xFF)
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Encoders (FotaControlEncoder.cs, FotaDownloadDataEncoder.cs)
// ---------------------------------------------------------------------------------------------------------------------

object FotaEncoders {
    /**
     * FotaControlEncoder: FOTA_CONTROL, type Response, payload = controlId (u8) | parameter (int16 LE).
     * For SendMtu the parameter is clamped to 650 (signed compare, as in C#: negative values pass through).
     * [parameter] is truncated to 16 bits (C# `short`).
     */
    fun control(controlId: Int, parameter: Int): SppMessage {
        var p = parameter.toShort().toInt()
        if (controlId == FirmwareConstants.ControlId.SendMtu.id && p > FirmwareConstants.MAX_MTU) p = FirmwareConstants.MAX_MTU
        val payload = byteArrayOf(controlId.toByte(), (p and 0xFF).toByte(), ((p shr 8) and 0xFF).toByte())
        return SppMessage(MsgId.FOTA_CONTROL, MsgType.Response, payload)
    }

    fun control(controlId: FirmwareConstants.ControlId, parameter: Int) = control(controlId.id, parameter)

    /** FotaDownloadDataEncoder.IsLastFragment(). */
    fun isLastFragment(binary: FirmwareBinary?, entryId: Int, offset: Int, mtuSize: Int): Boolean {
        val next = binary?.getSegmentById(entryId)
        return next == null || offset + mtuSize.toLong() >= next.size
    }

    /** MakeFragmentHeader(): 31-bit offset, bit 31 set when this is NOT the last fragment. */
    fun makeFragmentHeader(isLastFragment: Boolean, offset: Long): Int {
        val i = (offset and 0x7FFFFFFFL).toInt()
        return if (isLastFragment) i else i or Int.MIN_VALUE
    }

    /**
     * FotaDownloadDataEncoder.Encode(): FOTA_DOWNLOAD_DATA, type Response, isFragment = true,
     * payload = header (int32 LE, see [makeFragmentHeader]) | segment.rawData[offset, offset + chunk).
     * chunk = mtuSize, or (segment.size - offset) for the last fragment. Unknown segment or negative chunk -> empty payload.
     *
     * Throws [IndexOutOfBoundsException] where the C# Array.Copy would throw (offset < 0 or segment data shorter than
     * offset + chunk, i.e. a truncated segment).
     */
    fun downloadData(binary: FirmwareBinary?, entryId: Int, offset: Int, mtuSize: Int): SppMessage {
        val segment = binary?.getSegmentById(entryId)
        val last = isLastFragment(binary, entryId, offset, mtuSize)
        val chunkSize = if (last) (segment?.size ?: 0L).toInt() - offset else mtuSize
        if (segment == null || chunkSize < 0) {
            return SppMessage(MsgId.FOTA_DOWNLOAD_DATA, MsgType.Response, ByteArray(0), isFragment = true)
        }
        if (offset < 0 || offset.toLong() + chunkSize > segment.rawData.size) {
            throw IndexOutOfBoundsException(
                "Segment ${segment.id}: cannot copy $chunkSize bytes at offset $offset (data length ${segment.rawData.size})")
        }
        val header = makeFragmentHeader(last, offset.toLong())
        val payload = ByteArray(4 + chunkSize)
        payload[0] = header.toByte(); payload[1] = (header shr 8).toByte()
        payload[2] = (header shr 16).toByte(); payload[3] = (header ushr 24).toByte()
        System.arraycopy(segment.rawData, offset, payload, 4, chunkSize)
        return SppMessage(MsgId.FOTA_DOWNLOAD_DATA, MsgType.Response, payload, isFragment = true)
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Decoders (Fota*Decoder.cs). Each throws InvalidPacketException where the C# would throw (payload too short).
// ---------------------------------------------------------------------------------------------------------------------

/** FotaSessionDecoder (MsgId.FOTA_OPEN). */
data class FotaSession(val resultCode: Int) {
    companion object {
        fun decode(msg: SppMessage): FotaSession = guardDecode("FOTA_OPEN") { FotaSession(PayloadReader(msg.payload).at(0)) }
    }
}

/**
 * FotaControlDecoder (MsgId.FOTA_CONTROL). [controlIdRaw] is the raw byte. [mtuSize] is int16 LE clamped to 650
 * (SendMtu only), [id] is int16 LE (ReadyToDownload only); both are signed like the C# `short`.
 */
data class FotaControl(val controlIdRaw: Int, val id: Int, val mtuSize: Int) {
    val controlId: FirmwareConstants.ControlId get() = FirmwareConstants.ControlId.from(controlIdRaw)

    companion object {
        fun decode(msg: SppMessage): FotaControl = guardDecode("FOTA_CONTROL") {
            val r = PayloadReader(msg.payload)
            val cid = r.at(0)
            var id = 0
            var mtu = 0
            when (cid) {
                FirmwareConstants.ControlId.SendMtu.id -> {
                    mtu = r.s16(1)
                    if (mtu > FirmwareConstants.MAX_MTU) mtu = FirmwareConstants.MAX_MTU
                }
                FirmwareConstants.ControlId.ReadyToDownload.id -> id = r.s16(1)
            }
            FotaControl(cid, id, mtu)
        }
    }
}

/** FotaDownloadDataDecoder (MsgId.FOTA_DOWNLOAD_DATA): device requests [requestPacketNumber] packets from [receivedOffset]. */
data class FotaDownloadDataRequest(val nak: Boolean, val receivedOffset: Long, val requestPacketNumber: Int) {
    companion object {
        fun decode(msg: SppMessage): FotaDownloadDataRequest = guardDecode("FOTA_DOWNLOAD_DATA") {
            val r = PayloadReader(msg.payload)
            val nak = (r.at(3) and 0x80) != 0
            val offset = (r.at(1).toLong() shl 8) or r.at(0).toLong() or (r.at(2).toLong() shl 16) or
                ((r.at(3) and 0x7F).toLong() shl 24)
            FotaDownloadDataRequest(nak, offset, r.at(4))
        }
    }
}

/** FotaUpdateDecoder (MsgId.FOTA_UPDATE). Always reads resultCode from byte 2, so payloads < 3 bytes fail like the C#. */
data class FotaUpdate(val updateIdRaw: Int, val percent: Int, val state: Int, val resultCode: Int) {
    val updateId: FirmwareConstants.UpdateId get() = FirmwareConstants.UpdateId.from(updateIdRaw)

    companion object {
        fun decode(msg: SppMessage): FotaUpdate = guardDecode("FOTA_UPDATE") {
            val r = PayloadReader(msg.payload)
            val uid = r.at(0)
            var percent = 0
            var state = 0
            when (uid) {
                FirmwareConstants.UpdateId.Percent.id -> percent = r.at(1)
                FirmwareConstants.UpdateId.StateChange.id -> state = r.at(1)
            }
            FotaUpdate(uid, percent, state, r.at(2))
        }
    }
}

/** FotaResultDecoder (MsgId.FOTA_RESULT). */
data class FotaResult(val result: Int, val errorCode: Int) {
    companion object {
        fun decode(msg: SppMessage): FotaResult = guardDecode("FOTA_RESULT") {
            val r = PayloadReader(msg.payload)
            FotaResult(r.at(0), r.at(1))
        }
    }
}
