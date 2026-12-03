package app.budsclient.protocol

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Port of FirmwareRemoteBinary (one entry of the firmware index). */
data class FirmwareRemoteBinary(
    val buildName: String?,
    val model: Model?,
    val region: String?,
    val bootloaderVersion: String?,
    val reservedField: String?,
    val year: Int?,
    val month: Int?,
    val revision: Int?,
)

/** Port of FirmwareRemoteBinaryFilters, with the C# globals passed in explicitly. */
object FirmwareRemoteFilters {
    private const val CHAR_ORDER = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"

    /** FilterByModel: `BluetoothImpl.Instance.CurrentModel == item.Model`. */
    fun filterByModel(item: FirmwareRemoteBinary, currentModel: Model): Boolean = item.model == currentModel

    /**
     * FilterByVersion: true only if [item] is strictly newer than [currentSoftwareVersion]
     * (DEBUG_GET_ALL_DATA software version). Both must be 12 chars; the last 3 chars are compared position by position
     * using the order 0-9A-Z (unknown chars rank as -1, like String.IndexOf). Otherwise false.
     */
    fun filterByVersion(item: FirmwareRemoteBinary, currentSoftwareVersion: String?): Boolean {
        val current = currentSoftwareVersion ?: return false
        val build = item.buildName ?: return false
        if (current.length == 12 && build.length == 12) {
            val a = current.substring(current.length - 3)
            val b = build.substring(build.length - 3)
            for (i in 0 until 3) {
                val ia = CHAR_ORDER.indexOf(a[i])
                val ib = CHAR_ORDER.indexOf(b[i])
                if (ia < ib) return true  // newer
                if (ia > ib) return false // older
            }
            return false // equal
        }
        return false
    }
}

/** Port of NetworkInformationException(statusCode) thrown by the C# on non-2xx responses. */
class FirmwareHttpException(val statusCode: Int) : IOException("HTTP error code: $statusCode")

/**
 * Port of FirmwareRemoteClient. All functions block: call them off the main thread (e.g. Dispatchers.IO).
 *
 * Differences from the C#: TLS certificates ARE validated (the C# accepts any certificate), and unknown model names in
 * the index are mapped to `null` (and thus filtered out) instead of failing the whole search.
 */
class FirmwareRemoteClient(
    private val apiBase: String = API_BASE,
    private val connectTimeoutMs: Int = 30_000,
    private val readTimeoutMs: Int = 100_000, // HttpClient default timeout is 100 s
) {
    companion object {
        const val API_BASE = "https://fw.timschneeberger.me/v3"

        /** Parses the JSON array returned by `GET {base}/firmware/{model}` (property names case-insensitive like Json.NET). */
        fun parseIndex(json: String): List<FirmwareRemoteBinary> {
            val root = MiniJson.parse(json)
            require(root is List<*>) { "Firmware index is not a JSON array" }
            return root.map { e ->
                require(e is Map<*, *>) { "Firmware index entry is not a JSON object" }
                val m = e.entries.associate { (it.key as String).lowercase() to it.value }
                FirmwareRemoteBinary(
                    buildName = str(m["buildname"]),
                    model = model(m["model"]),
                    region = str(m["region"]),
                    bootloaderVersion = str(m["bootloaderversion"]),
                    reservedField = str(m["reservedfield"]),
                    year = int(m["year"]),
                    month = int(m["month"]),
                    revision = int(m["revision"]),
                )
            }
        }

        private fun str(v: Any?): String? = when (v) {
            null -> null
            is String -> v
            is Number -> if (v.toDouble() == Math.floor(v.toDouble())) v.toLong().toString() else v.toString()
            is Boolean -> if (v) "True" else "False"
            else -> throw IllegalArgumentException("Expected string, got $v")
        }

        private fun int(v: Any?): Int? = when (v) {
            null -> null
            is Number -> v.toDouble().let { d -> require(d == Math.floor(d)) { "Expected integer, got $d" }; d.toInt() }
            is String -> v.trim().toIntOrNull() ?: throw IllegalArgumentException("Expected integer, got '$v'")
            else -> throw IllegalArgumentException("Expected integer, got $v")
        }

        /** StringEnumConverter: names (case-insensitive) or numeric values. Unknown -> null (C#: throws). */
        private fun model(v: Any?): Model? = when (v) {
            null -> null
            is String -> Model.entries.firstOrNull { it.name == v } ?: Model.entries.firstOrNull { it.name.equals(v, true) }
                ?: v.trim().toIntOrNull()?.let { id -> Model.entries.firstOrNull { it.id == id } }
            is Number -> Model.entries.firstOrNull { it.id.toDouble() == v.toDouble() }
            else -> null
        }

        private fun pathSegment(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    }

    /** GET {base}/firmware/{model}: the unfiltered index for [model]. */
    fun fetchIndex(model: Model): List<FirmwareRemoteBinary> =
        parseIndex(String(get("$apiBase/firmware/${pathSegment(model.name)}"), Charsets.UTF_8))

    /**
     * SearchForFirmware(allowDowngrade): index for [currentModel], filtered to that model and - unless [allowDowngrade] -
     * to builds strictly newer than [currentSoftwareVersion] (DebugGetAllData software version; null -> nothing passes).
     */
    fun searchForFirmware(
        currentModel: Model,
        currentSoftwareVersion: String?,
        allowDowngrade: Boolean = false,
    ): List<FirmwareRemoteBinary> {
        var results = fetchIndex(currentModel).filter { FirmwareRemoteFilters.filterByModel(it, currentModel) }
        if (!allowDowngrade) results = results.filter { FirmwareRemoteFilters.filterByVersion(it, currentSoftwareVersion) }
        return results
    }

    /** DownloadFirmware: GET {base}/firmware/download/{buildName}, returns the raw binary. */
    fun downloadFirmware(target: FirmwareRemoteBinary): ByteArray =
        // C# interpolates a null BuildName as "" -> ".../download/"
        downloadFirmware(target.buildName ?: "")

    fun downloadFirmware(buildName: String): ByteArray = get("$apiBase/firmware/download/${pathSegment(buildName)}")

    /**
     * Download + parse, as FirmwarePageViewModel does: build name is the remote build name or "Unknown build name".
     * Throws [FirmwareParseException] for invalid binaries. Remember to check [FirmwareBinary.isCompatibleWith].
     */
    fun downloadAndParse(target: FirmwareRemoteBinary): FirmwareBinary =
        FirmwareBinary(downloadFirmware(target), target.buildName ?: "Unknown build name", false)

    private fun get(url: String): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.instanceFollowRedirects = true
            val code = conn.responseCode
            if (code !in 200..299) throw FirmwareHttpException(code)
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }
}

/** Tiny JSON parser: objects -> LinkedHashMap, arrays -> List, numbers -> Long or Double, plus String/Boolean/null. */
internal object MiniJson {
    fun parse(text: String): Any? {
        val p = Parser(text)
        p.ws()
        val v = p.value()
        p.ws()
        if (p.i != text.length) p.fail("Trailing data")
        return v
    }

    private class Parser(val s: String) {
        var i = 0
        fun fail(msg: String): Nothing = throw IllegalArgumentException("JSON: $msg at $i")
        fun ws() { while (i < s.length && s[i] in " \t\r\n﻿") i++ }
        fun expect(c: Char) { if (i >= s.length || s[i] != c) fail("Expected '$c'"); i++ }

        fun value(): Any? {
            if (i >= s.length) fail("Unexpected end")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c in '0'..'9') num() else fail("Unexpected '$c'")
            }
        }

        fun lit(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) fail("Expected $word")
            i += word.length
            return v
        }

        fun obj(): Map<String, Any?> {
            expect('{'); ws()
            val m = LinkedHashMap<String, Any?>()
            if (i < s.length && s[i] == '}') { i++; return m }
            while (true) {
                ws(); val k = str(); ws(); expect(':'); ws()
                m[k] = value(); ws()
                if (i < s.length && s[i] == ',') { i++; continue }
                expect('}'); return m
            }
        }

        fun arr(): List<Any?> {
            expect('['); ws()
            val l = ArrayList<Any?>()
            if (i < s.length && s[i] == ']') { i++; return l }
            while (true) {
                ws(); l += value(); ws()
                if (i < s.length && s[i] == ',') { i++; continue }
                expect(']'); return l
            }
        }

        fun str(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) fail("Unterminated string")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) fail("Bad escape")
                        when (val e = s[i++]) {
                            '"' -> sb.append('"'); '\\' -> sb.append('\\'); '/' -> sb.append('/')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000C'); 'n' -> sb.append('\n')
                            'r' -> sb.append('\r'); 't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) fail("Bad unicode escape")
                                sb.append(s.substring(i, i + 4).toIntOrNull(16)?.toChar() ?: fail("Bad unicode escape"))
                                i += 4
                            }
                            else -> fail("Bad escape '\\$e'")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        fun num(): Any {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            val t = s.substring(start, i)
            return t.toLongOrNull() ?: t.toDoubleOrNull() ?: fail("Bad number '$t'")
        }
    }
}
