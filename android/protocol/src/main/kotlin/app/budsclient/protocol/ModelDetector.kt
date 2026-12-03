package app.budsclient.protocol

import java.util.UUID

/**
 * Works out which earbud model a paired Bluetooth device is. Pure function so it is unit-tested here.
 *  1. Samsung device id embedded in a service UUID (d908aab5-7a90-4cbe-8641-86a553db + 4 hex digits): exact, survives renaming.
 *  2. Default Bluetooth name ("Galaxy Buds2 Pro (1234)").
 *  3. Service signature for renamed Buds2-and-newer devices without a device-id UUID.
 */
object ModelDetector {
    private const val ID_PREFIX = "d908aab5-7a90-4cbe-8641-86a553db"
    private val HANDSFREE = UUID.fromString("0000111e-0000-1000-8000-00805f9b34fb")
    private val LE_AUDIO = UUID.fromString("0000184e-0000-1000-8000-00805f9b34fb")

    fun detect(name: String?, uuids: Collection<UUID>?): Model? =
        fromDeviceId(uuids) ?: fromName(name) ?: fromSignature(uuids)

    fun fromDeviceId(uuids: Collection<UUID>?): Model? {
        val tail = uuids?.map { it.toString().lowercase() }?.firstOrNull { it.startsWith(ID_PREFIX) }?.removePrefix(ID_PREFIX) ?: return null
        val raw = tail.toIntOrNull(16) ?: return null
        // Byte order isn't documented, so accept whichever reading is a known Samsung id.
        val swapped = ((raw and 0xFF) shl 8) or (raw shr 8)
        return DeviceIds.modelById[raw] ?: DeviceIds.modelById[swapped]
    }

    fun fromName(name: String?): Model? {
        if (name == null) return null
        // Longest base name first so "Buds2 Pro" wins over "Buds2" and "Buds3 FE" over "Buds3".
        return DeviceSpecs.all.sortedByDescending { it.baseName.length }.firstOrNull { name.contains(it.baseName, ignoreCase = true) }?.model
            ?: Regex("""buds\s*(\d)\s*(pro|fe)?""", RegexOption.IGNORE_CASE).find(name)?.let { m ->
                when (m.groupValues[1] + m.groupValues[2].lowercase()) {
                    "2" -> Model.Buds2; "2pro" -> Model.Buds2Pro; "3" -> Model.Buds3; "3pro" -> Model.Buds3Pro
                    "3fe" -> Model.Buds3Fe; "4" -> Model.Buds4; "4pro" -> Model.Buds4Pro; else -> null
                }
            }
    }

    fun fromSignature(uuids: Collection<UUID>?): Model? {
        if (uuids == null || Uuids.SppNew !in uuids) return null
        return if (HANDSFREE in uuids && LE_AUDIO in uuids) Model.Buds2Pro else Model.Buds2
    }
}
