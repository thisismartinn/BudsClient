package app.budsclient.protocol

/*
 * "Alternative mode" (SMEP) protocol, ported from GalaxyBudsClient/Message/SppAlternativeMessage.cs.
 *
 * Connection: RFCOMM to Uuids.SmepSpp (f8620674-a1ed-41ab-a8b9-de9ad655729d) instead of the model's
 * serviceUuid, while the normal SPP channel is disconnected. Frames use SOM 0xFC / EOM 0xCC, i.e.
 * SppMessage.encode(spec, alternative = true) / SppStreamParser(spec, alternative = true).
 *
 * Every alt message is an ordinary SppMessage with id UNK_SPP_ALT (1) whose payload is
 *   innerId(1) | innerPayload...
 * innerId is READ_PROPERTY (68), WRITE_PROPERTY (67), NOTIFY_PROPERTY (69) or UNIVERSAL_MSG_ID_ACKNOWLEDGEMENT (66).
 */

/** Property keys (16-bit, little-endian on the wire). */
enum class AltProperty(val code: Int) {
    SUPPORTED_FEATURES(256),
    FEATURE_BATTERY(257),
    FEATURE_EQ(258),
    FEATURE_ANC_LEVEL(259),
    FEATURE_AMBIENT_LEVEL(260),
    FEATURE_TOUCH_LOCK(261),
    FEATURE_SWITCH_AUDIO_PATH_BY_WEARING_STATE(262),
    FEATURE_ALWAYS_ON_MIC(263),
    FEATURE_SEAMLESS_EARBUD_CONNECTION(264),
    FEATURE_SBM_JITTER_LEVEL_MIN(265),
    FEATURE_SBM_JITTER_LEVEL_MIDDLE(266),
    FEATURE_SBM_JITTER_LEVEL_MAX(267),
    FEATURE_FIND_MY_BUDS(268),
    FEATURE_BINARY_UPDATE(269),
    FEATURE_AUTO_SWITCH(270),
    FEATURE_SPATIAL_AUDIO(271),
    FEATURE_REAL_SOUND_RECORDING(272),
    FEATURE_TOUCH_LONG_PRESS_HOTKEY_VOICE_ASSISTANT(273),
    FEATURE_TOUCH_LONG_PRESS_HOTKEY_ANC(274),
    FEATURE_TOUCH_LONG_PRESS_HOTKEY_AMBIENT(275),
    FEATURE_TOUCH_LONG_PRESS_HOTKEY_VOLUME_CTRL(276),
    FEATURE_USE_AMBIENT_DURING_CALL(277),
    FEATURE_TOUCH_LONG_PRESS_HOTKEY_MUSIC_PLAYER(278),
    FEATURE_RELAY_CALL(279),
    FEATURE_TOUCH_CONTROL(280),
    FEATURE_CHANGE_DEVICE_NAME(281),
    FEATURE_RECHARGE(282),
    FEATURE_TWP(283),
    FEATURE_LE_AUDIO(284),
    FEATURE_AURACAST(285),
    FEATURE_RESPONSIVE_HEARING(287),
    FEATURE_LOW_LATENCY_MODE(290),
    ALL_CURRENT_STATES(512),
    STATE_MODEL(513),
    STATE_COUPLED(514),
    STATE_PRIMARY(515),
    STATE_DEVICE_ID_L(516),
    STATE_DEVICE_ID_R(517),
    STATE_WEARING_L(518),
    STATE_WEARING_R(519),
    STATE_BATTERY_L(520),
    STATE_BATTERY_R(521),
    STATE_BATTERY_CRADLE(522),
    STATE_EQ(523),
    STATE_ANC(524),
    STATE_AMBIENT(525),
    STATE_TOUCH_LOCK(526),
    STATE_TOUCH_LONG_PRESS_HOTKEY_MAPPING_L(527),
    STATE_TOUCH_LONG_PRESS_HOTKEY_MAPPING_R(528),
    STATE_ALWAYS_ON_MIC(529),
    STATE_ALWAYS_ON_MIC_WAKEUP_LANGUAGE(530),
    STATE_SEAMLESS_EARBUD_CONNECTION(531),
    STATE_GAME_MODE(532),
    STATE_BINARY_VERSION_L(533),
    STATE_BINARY_VERSION_R(534),
    STATE_BINARY_VERSION_STR(535),
    STATE_MODEL_STR(536),
    STATE_DEVICE_GROUP_ID(537),
    STATE_SBM_SINK_PREFERENCE(538),
    STATE_SINK_CONDITION(539),
    STATE_SPATIAL_AUDIO(540),
    STATE_ADDRESS_L(541),
    STATE_ADDRESS_R(542),
    STATE_CONN_COUNT(543),
    STATE_SERIAL_NUMBER_L(544),
    STATE_SERIAL_NUMBER_R(545),
    STATE_SIMPLE_NAME(546),
    STATE_FULL_NAME(547),
    STATE_NUM_OF_BONDED_DEVICES(548),
    STATE_NAME_CHANGED_TIME(549),
    STATE_CURRENT_NAME(550),
    STATE_SPATIAL_AUDIO_HT(551),
    STATE_RECHARGE_L(552),
    STATE_RECHARGE_R(553),
    STATE_RECHARGE_CRADLE(554),
    STATE_TWP_SE(555),
    STATE_TWP_PE(556),
    STATE_TWP_CACHED(557),
    STATE_RESPONSIVE_HEARING(559),
    CMD_SUBSCRIBE(769),
    CMD_TERMINATE_PROFILE(770),
    CMD_SUPPORT_SBM(771),
    CMD_RELAY_CALL_STATE(772),
    CMD_RELAY_CALL_NUMBER(773),
    CMD_RELAY_CALL_NAME(774),
    CMD_PERSONALIZED_NAME_TIMESTAMP(775),
    CMD_PERSONALIZED_NAME_VALUE(776),
    CMD_CTRL_TWP_RUN(777),
    CMD_RE_PAIR_FOR_LEAUDIO(778),
    CMD_CTRL_LOW_LATENCY_MODE(780),
    ALL_DESCRIPTIONS(1024),
    DESCRIPTION_EIR_MANU_DATA(1025),
    REPLY_RELAY_CALL_ANSWER(1282);

    companion object {
        private val byCode = entries.associateBy { it.code }
        fun from(code: Int): AltProperty? = byCode[code]
    }
}

/** One TLV entry: key(2, LE) | length(1) | value. [code] is kept raw so unknown keys survive decoding. */
class Property(val code: Int, val value: ByteArray) {
    constructor(type: AltProperty, value: ByteArray) : this(type.code, value)

    val type: AltProperty? get() = AltProperty.from(code)

    fun encode(): ByteArray {
        require(value.size <= 0xFF) { "Property value too long (${value.size} > 255)" }
        return byteArrayOf(code.toByte(), (code shr 8).toByte(), value.size.toByte()) + value
    }

    override fun equals(other: Any?) = other is Property && code == other.code && value.contentEquals(other.value)
    override fun hashCode() = 31 * code + value.contentHashCode()
    override fun toString() = "Property(${type ?: code}, ${value.joinToString(" ") { "%02X".format(it) }})"

    companion object {
        /**
         * Decodes a sequence of TLV entries (C# Property.Decode). The declared length is clamped to the remaining
         * bytes (DESCRIPTION_EIR_MANU_DATA claims 256 bytes it does not contain). Stops at a truncated header.
         * Deviation: C# rejects a trailing entry with an empty value (`i + 3 >= len`); this accepts it.
         */
        fun decodeList(payload: ByteArray, from: Int = 0): List<Property> {
            val list = mutableListOf<Property>()
            var i = from
            while (i < payload.size) {
                if (i + 3 > payload.size) break
                val code = (payload[i].toInt() and 0xFF) or ((payload[i + 1].toInt() and 0xFF) shl 8)
                val len = minOf(payload[i + 2].toInt() and 0xFF, payload.size - i - 3)
                list += Property(code, payload.copyOfRange(i + 3, i + 3 + len))
                i += 3 + len
            }
            return list
        }
    }
}

/** The inner message carried by an UNK_SPP_ALT frame (C# SppAlternativeMessage). */
class AltMessage(val id: MsgId, val payload: ByteArray, val type: MsgType = MsgType.Request) {
    /** Wraps into the outer SppMessage: id UNK_SPP_ALT, payload = innerId | innerPayload. */
    fun toSppMessage(): SppMessage = SppMessage(MsgId.UNK_SPP_ALT, type, byteArrayOf(id.id.toByte()) + payload)

    override fun toString() = "AltMessage[$id, $type, payload=${payload.joinToString(" ") { "%02X".format(it) }}]"

    companion object {
        /** Unwraps; null if [msg] is not UNK_SPP_ALT or has an empty payload. */
        fun from(msg: SppMessage): AltMessage? {
            if (msg.id != MsgId.UNK_SPP_ALT || msg.payload.isEmpty()) return null
            return AltMessage(MsgId.from(msg.payload[0].toInt() and 0xFF), msg.payload.copyOfRange(1, msg.payload.size), msg.type)
        }
    }
}

/** Decoded READ_PROPERTY response: requested key(2, LE) followed by TLV entries (C# ReadProperty). */
class ReadProperty(val code: Int, val properties: List<Property>) {
    val type: AltProperty? get() = AltProperty.from(code)
    operator fun get(prop: AltProperty): Property? = properties.firstOrNull { it.code == prop.code }

    companion object {
        fun decode(alt: AltMessage): ReadProperty? {
            if (alt.id != MsgId.READ_PROPERTY || alt.payload.size < 2) return null
            val code = (alt.payload[0].toInt() and 0xFF) or ((alt.payload[1].toInt() and 0xFF) shl 8)
            return ReadProperty(code, Property.decodeList(alt.payload, 2))
        }

        fun decode(msg: SppMessage): ReadProperty? = AltMessage.from(msg)?.let(::decode)
    }
}

/** Outgoing alt request: READ_PROPERTY with the 16-bit key (LE). Encode with alternative = true. */
fun readProperty(prop: AltProperty): SppMessage =
    AltMessage(MsgId.READ_PROPERTY, byteArrayOf(prop.code.toByte(), (prop.code shr 8).toByte())).toSppMessage()

/** Outgoing alt request: WRITE_PROPERTY with the concatenated TLV entries. Encode with alternative = true. */
fun writeProperties(vararg props: Property): SppMessage =
    AltMessage(MsgId.WRITE_PROPERTY, props.fold(ByteArray(0)) { acc, p -> acc + p.encode() }).toSppMessage()

/** Rename flow from RenamePageViewModel.cs. */
object Rename {
    /** Send both after the SMEP channel is up; answers are READ_PROPERTY messages for the same keys. */
    val readCharLimitRequest: SppMessage get() = readProperty(AltProperty.SUPPORTED_FEATURES)
    val readCurrentNameRequest: SppMessage get() = readProperty(AltProperty.ALL_CURRENT_STATES)
    val requests: List<SppMessage> get() = listOf(readCharLimitRequest, readCurrentNameRequest)

    /** Byte limit from SUPPORTED_FEATURES → FEATURE_CHANGE_DEVICE_NAME[0]; null if [msg] is not that reply or rename unsupported. */
    fun parseCharLimit(msg: SppMessage): Int? {
        val rp = ReadProperty.decode(msg) ?: return null
        if (rp.type != AltProperty.SUPPORTED_FEATURES) return null
        val v = rp[AltProperty.FEATURE_CHANGE_DEVICE_NAME]?.value ?: return null
        return if (v.isEmpty()) null else v[0].toInt() and 0xFF
    }

    /** Current name (UTF-8) from ALL_CURRENT_STATES → STATE_CURRENT_NAME; null if [msg] is not that reply. */
    fun parseCurrentName(msg: SppMessage): String? {
        val rp = ReadProperty.decode(msg) ?: return null
        if (rp.type != AltProperty.ALL_CURRENT_STATES) return null
        return rp[AltProperty.STATE_CURRENT_NAME]?.value?.toString(Charsets.UTF_8)
    }

    /** Same rule as C#: limit known, at least 1 char, UTF-8 byte length strictly below the limit. */
    fun isValid(name: String, limit: Int?): Boolean =
        limit != null && name.isNotEmpty() && name.toByteArray(Charsets.UTF_8).size < limit

    /**
     * WRITE_PROPERTY with two entries:
     *  CMD_PERSONALIZED_NAME_TIMESTAMP = 00 00 | unix seconds (int64 LE)
     *  CMD_PERSONALIZED_NAME_VALUE     = 00 00 | UTF-8 name
     * Success is signalled by an alt message with inner id UNIVERSAL_MSG_ID_ACKNOWLEDGEMENT (see [isAck]).
     */
    fun renameMessage(name: String, nowEpochSeconds: Long): SppMessage {
        val ts = ByteArray(10)
        for (i in 0 until 8) ts[2 + i] = (nowEpochSeconds shr (8 * i)).toByte()
        val nameValue = byteArrayOf(0, 0) + name.toByteArray(Charsets.UTF_8)
        return writeProperties(
            Property(AltProperty.CMD_PERSONALIZED_NAME_TIMESTAMP, ts),
            Property(AltProperty.CMD_PERSONALIZED_NAME_VALUE, nameValue),
        )
    }

    fun isAck(msg: SppMessage): Boolean = AltMessage.from(msg)?.id == MsgId.UNIVERSAL_MSG_ID_ACKNOWLEDGEMENT
}
