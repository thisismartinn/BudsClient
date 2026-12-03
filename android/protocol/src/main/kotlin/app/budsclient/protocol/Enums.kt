package app.budsclient.protocol

// Hand-ported enums from GalaxyBudsClient/Model/Constants.cs and Message/SppMessageEnums.cs
// (numeric values identical to the C#). DeviceColor/SdkEarbudResult member lists were copied mechanically.

/** C# AmbientTypes (legacy Buds ambient sound mode). */
enum class AmbientType(val id: Int) {
    Default(0), VoiceFocus(1);
    companion object { fun from(v: Int) = entries.firstOrNull { it.id == v } ?: Default }
}

/** C# DevicesInverted: main connection side in EXTENDED_STATUS_UPDATED (note L = 1, R = 0). */
enum class DevicesInverted(val id: Int) {
    L(1), R(0);
    companion object { fun from(v: Int) = if (v == 1) L else R }
}

/** C# Devices (L = 0, R = 1). */
enum class Devices(val id: Int) {
    L(0), R(1);
    companion object { fun from(v: Int) = if (v == 1) R else L }
}

/** C# LegacyWearStates. */
enum class LegacyWearState(val id: Int) {
    None(0), R(1), L(16), Both(17);
    companion object { fun from(v: Int) = entries.firstOrNull { it.id == v } ?: None }
}

/** C# SppRoleStates. */
enum class SppRoleState(val id: Int) {
    Done(0), Changing(1), Unknown(2);
    companion object { fun from(v: Int) = entries.firstOrNull { it.id == v } ?: Unknown }
}

/**
 * C# NoiseControlCycleModes: modes cycled by touch-and-hold. Bitmask values (Buds3+ protocol):
 * Ambient=1, Adaptive=2, Off=4, ANC=8.
 */
enum class NoiseControlCycleMode(val id: Int) {
    AncOff(12), AncAmb(9), AmbOff(5), AncAdaptive(10), AmbAdaptive(3), AdaptiveOff(6),
    AncAmbOff(13), AncAdaptiveAmb(11), AncAdaptiveOff(14), AmbAdaptiveOff(7), All(15), Unknown(0);
    companion object { fun from(v: Int) = entries.firstOrNull { it.id == v } ?: Unknown }
}

/** C# EqPresets (index passed to [Commands.setEqualizer]). */
enum class EqPreset(val id: Int) {
    BassBoost(0), Soft(1), Dynamic(2), Clear(3), TrebleBoost(4);
    companion object { fun from(v: Int) = entries.firstOrNull { it.id == v } }
}

/** C# ClientDeviceTypes. */
enum class ClientDeviceType(val id: Int) { Samsung(1), Other(2) }

/** C# DeviceIds, used as earbud colour in the extended status. Unknown ids decode to [Unknown]. */
enum class DeviceColor(val id: Int) {
    Unknown(0),
    Buds(257),
    BudsUnknown(14336),
    BudsPlusBlue(258),
    BudsPlusPink(259),
    BudsPlusBlack(260),
    BudsPlusWhite(261),
    BudsPlusThomBrown(262),
    BudsPlusRed(263),
    BudsPlusDeepBlue(264),
    BudsPlusOlympic(265),
    BudsPlusPurple(266),
    BudsLiveBlack(278),
    BudsLiveWhite(279),
    BudsLiveBronze(280),
    BudsLiveRed(281),
    BudsLiveBlue(282),
    BudsLiveThomBrown(283),
    BudsLiveGrey(284),
    BudsProBlack(298),
    BudsProSilver(299),
    BudsProViolet(300),
    BudsProWhite(301),
    Buds2White(313),
    Buds2Black(314),
    Buds2Yellow(315),
    Buds2Green(316),
    Buds2Violet(317),
    Buds2ThomBrown(318),
    Buds2MaisonKitsune(319),
    Buds2AbsoluteBlack(320),
    Buds2Grey(321),
    Buds2Unknown(14337),
    BudsCoreOnyx(322),
    BudsCoreWhite(323),
    Buds2ProUnknown(325),
    Buds2ProGrey(326),
    Buds2ProWhite(327),
    Buds2ProViolet(328),
    BudsFeGraphite(330),
    BudsFeWhite(331),
    Buds3Silver(333),
    Buds3White(334),
    Buds3ProSilver(340),
    Buds3ProWhite(341),
    Buds3FeSilver(347),
    Buds3FeWhite(348),
    Buds4Black(355),
    Buds4White(356),
    Buds4ProBlack(359),
    Buds4ProWhite(360),
    Buds4ProApricot(361);
    companion object { fun from(v: Int) = entries.firstOrNull { it.id == v } ?: Unknown }
}

/** C# SdkEarbudResult (result code of MsgId.RESP). */
enum class SdkEarbudResult(val id: Int) {
    SUCCESS(0),
    FAILED(1),
    FATAL_ERROR(2),
    NO_RESOURCES(3),
    RESOURCE_BUSY(4),
    ERROR_TIMEOUT(5),
    NOT_FOUND(6),
    END_OF_STREAM(7),
    ALREADY_CREATED(8),
    INVALID_PARAMETER(9),
    IO_ERROR(10),
    UPDATE_INVALID_STATE(11),
    UPDATE_EXCEED_FILE_SIZE(12),
    UPDATE_FLASH_DRIVER_ERROR(13),
    UPDATE_FILE_NOT_FOUND(14),
    UPDATE_FAILED_TO_CHANGE_STATE(15),
    UPDATE_FAILED_TO_SET_LENGTH(16),
    UPDATE_FAILED_TO_SET_CRC32(17),
    UPDATE_FAILED_TO_ERASE(18),
    UPDATE_FAILED_TO_WRITE_DATA(19),
    UPDATE_FAILED_DUPLICATE_CRC(20),
    UPDATE_INVALID_DATA_OFFSET(21),
    UPDATE_PEER_REQ_ABORT(22),
    INVALID_STATE(23),
    RESULT_PENDING(24),
    RESOURCE_CONGESTED(25),
    BACKGROUND(26),
    REJECT(27),
    APP_STATUS_BASE_CODE(128),
    APP_NOT_INITIALIZED(129),
    APP_INVALID_STATE(130),
    APP_INVALID_EVENT(131),
    APP_INVALID_OVERFLOW(132),
    APP_BRDG_NOT_YET_INIT_SYNC(133),
    APP_BRDG_INVALID_LPST_ROLE(134),
    APP_MSG_ALREADY_EXIST_MSGID(135),
    APP_MSG_NOT_EXIST_MSGID(136),
    APP_MSG_UNDEFINED_MSGID(137),
    APP_MSG_PENDING_MESSAGE(138),
    APP_IO_PACKET_ERROR(139),
    APP_CONN_NO_MGR_CONNECTION(140),
    APP_CONN_OVERFLOW_MTU(141),
    APP_CONN_CONGESTED(142),
    APP_CONN_LINKUP_LPST(143),
    APP_CONN_LINKDOWN_LPST(144),
    APP_CONN_LINKUP_MAIN_BREDR(145),
    APP_CONN_LINKDOWN_MAIN_BREDR(146),
    APP_CONN_LINKUP_GATT(147),
    APP_CONN_LINKDOWN_GATT(148),
    APP_SYS_MCU_BUSY_ACTIVE(149),
    APP_SYS_ALREADY_PROGRESSED(150),
    APP_SYS_NOT_PROGRESSING(151),
    APP_SYS_NOT_ALLOWED_PERMISSION(152),
    APP_SYS_NOT_REGISTERED_CB(153),
    APP_SYS_CRC_ERROR(154),
    APP_SYS_LOW_BATTERY(155),
    APP_SYS_TIMEOUT(156),
    APP_SYS_TIMEOUT_NOT_EXPIRED(157),
    APP_SYS_WAITING_EVENT(158),
    APP_SYS_UNEXPECTED_ROLE_SWITCH(159),
    APP_SYS_FAILED_ROLE_SWITCH(160),
    APP_SYS_FAILED_TEST(161),
    APP_PLACE_IN_CLOSE_CASE(162),
    APP_PLACE_IN_OPEN_CASE(163),
    APP_PLACE_IN_OUTSIDE(164),
    APP_PLACE_IN_EAR(165),
    APP_FOTA_ABORTED_BY_USER(166),
    APP_FOTA_NO_RESPONSE_FROM_MGR(167),
    APP_FOTA_DOWNLOADING(168),
    APP_FOTA_UPDATING(169),
    APP_UART_DOWNLOAD_AND_UPDATING(170),
    APP_DUPLICATED_PARAMETER(171),
    APP_PROCEEDING_SHUTDOWN(172),
    APP_LOGIC_TIMEOUT(173),
    APP_NOT_SUPPORT_PROTOCOL(174),
    APP_INVALID_FRAGMENT_PROTOCOL(175),
    APP_SYS_FILE_ALREADY_OPENED(176),
    APP_SYS_FILE_NOT_DOWNLOADABLE_STATE(177),
    APP_SYS_FILE_NOT_YET_FULL_DOWNLOAD(178),
    APP_SYS_FILE_FULL_DOWNLOADED(179),
    APP_SYS_FILE_INVALID_ID(180),
    APP_SYS_FILE_MISTMATCHED(181),
    APP_SYS_FILE_MISTMATCHED_WRITTEN_SIZE(182),
    APP_SYS_FILE_MISTMATCHED_CALCRC(183),
    APP_SYS_FILE_OVERFLOW_WRITTEN_SIZE(184),
    APP_SYS_FILE_WRITE_FULL(185),
    APP_SYS_FILE_COLLECTING_DATA(186),
    APP_SYS_FILE_COLLECTED_ALL_DATA(187),
    APP_SYS_FILE_COMPLTETE(188),
    APP_SYS_FILE_RECV_FULL(189),
    APP_SYS_FILE_NOT_RECV(190),
    APP_CONN_BT_ON(191),
    APP_CONN_BT_OFF(192),
    APP_STATUS_END_CODE(256);
    companion object { fun from(v: Int) = entries.firstOrNull { it.id == v } }
}

/** C# LegacyMsgIds: ids reused by newer firmware but still sent by old models. */
object LegacyMsgIds {
    const val SPP_ROLE_STATE = 115
    const val AMBIENT_VOICE_FOCUS = 133
    const val AMBIENT_WEARING_STATUS_UPDATED = 137
    const val TAP_TEST_MODE_EVENT = 142
}

/**
 * C# MsgIds members that are currently MISSING from the generated [MsgId] enum: gen_protocol.py drops
 * enum lines carrying a trailing block comment (e.g. `CUSTOMIZE_AMBIENT_SOUND = 130, /* prior: SET_A2DP_VOL */`).
 * Until the generator is fixed these raw ids are the only way to refer to them; [MsgIdCompat.byName] resolves
 * the enum entry once it exists.
 */
object MissingMsgIds {
    const val AUTO_SWITCH_AUDIO_OUTPUT = 115
    const val CUSTOMIZE_AMBIENT_SOUND = 130
    const val NOISE_REDUCTION_LEVEL = 131
    const val ADJUST_SOUND_SYNC = 133
    const val CUSTOM_EQUALIZE_SEND = 137
    const val BUDS_LIGHTING_SYNC = 142
}

object MsgIdCompat {
    /** The generated [MsgId] entry with this name, or null if the generator dropped it. */
    fun byName(name: String): MsgId? = MsgId.entries.firstOrNull { it.name == name }

    internal fun require(name: String, raw: Int): MsgId = byName(name)
        ?: throw UnsupportedOperationException("MsgId.$name ($raw) is missing from the generated MsgIds.kt (gen_protocol.py drops lines with /* */ comments)")
}
