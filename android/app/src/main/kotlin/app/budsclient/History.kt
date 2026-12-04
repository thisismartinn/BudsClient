package app.budsclient

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import app.budsclient.protocol.Placement
import java.util.concurrent.Executors

/**
 * Battery history, ported from the desktop client's BatteryHistoryManager: one row per change while connected,
 * a gap row (all levels null) when the link ends, kept for 30 days. Uses the platform SQLite to keep the APK small.
 */
object History {
    data class Record(
        val time: Long,
        val left: Int?, val right: Int?, val case: Int?,
        val chargingLeft: Boolean, val chargingRight: Boolean, val chargingCase: Boolean,
    ) { val isGap get() = left == null && right == null && case == null }

    private const val RETAIN_MS = 30L * 24 * 60 * 60 * 1000
    private val io = Executors.newSingleThreadExecutor()
    private var helper: SQLiteOpenHelper? = null
    private var last: Record? = null

    fun init(ctx: Context) {
        helper = object : SQLiteOpenHelper(ctx, "history.db", null, 1) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL("CREATE TABLE records (id INTEGER PRIMARY KEY, mac TEXT NOT NULL, ts INTEGER NOT NULL, " +
                    "bl INTEGER, br INTEGER, bc INTEGER, cl INTEGER NOT NULL, cr INTEGER NOT NULL, cc INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX records_mac_ts ON records (mac, ts)")
            }
            override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}
        }
        io.execute { runCatching { helper?.writableDatabase?.delete("records", "ts < ?", arrayOf("${System.currentTimeMillis() - RETAIN_MS}")) } }
    }

    var enabled: Boolean
        get() = BudsRepository.prefs?.getBoolean("keepHistory", true) != false
        set(on) {
            BudsRepository.prefs?.edit()?.putBoolean("keepHistory", on)?.apply()
            if (!on) { last = null; io.execute { runCatching { helper?.writableDatabase?.delete("records", null, null) } } }
        }

    /** The earbuds history was last recorded for, so it can be shown before they connect. */
    val lastDevice: String? get() = BudsRepository.prefs?.getString("historyDevice", null)

    /** Stores the current levels if they differ from the last stored row. */
    fun record(mac: String?, s: BudsState) {
        if (mac == null || !enabled) return
        val r = Record(System.currentTimeMillis(), s.batteryL?.takeIf { it > 0 }, s.batteryR?.takeIf { it > 0 }, s.batteryCase?.takeIf { it > 0 },
            s.placementL == Placement.Charging, s.placementR == Placement.Charging, s.chargingCase)
        if (r.isGap) return
        val prev = last
        if (prev != null && prev.copy(time = 0) == r.copy(time = 0)) return
        last = r
        if (lastDevice != mac) BudsRepository.prefs?.edit()?.putString("historyDevice", mac)?.apply()
        insert(mac, r)
    }

    /** Marks the end of a connection so the chart doesn't draw a line across the time the app wasn't connected. */
    fun gap(mac: String?) {
        if (mac == null || !enabled || last?.isGap != false) return
        val r = Record(System.currentTimeMillis(), null, null, null, false, false, false)
        last = r
        insert(mac, r)
    }

    private fun insert(mac: String, r: Record) = io.execute {
        runCatching {
            helper?.writableDatabase?.insert("records", null, ContentValues().apply {
                put("mac", mac); put("ts", r.time); put("bl", r.left); put("br", r.right); put("bc", r.case)
                put("cl", if (r.chargingLeft) 1 else 0); put("cr", if (r.chargingRight) 1 else 0); put("cc", if (r.chargingCase) 1 else 0)
            })
        }
    }

    /** Rows for [mac] since [since] (ms), oldest first. Call off the main thread. */
    fun load(mac: String, since: Long): List<Record> = runCatching {
        helper!!.readableDatabase.query("records", arrayOf("ts", "bl", "br", "bc", "cl", "cr", "cc"),
            "mac = ? AND ts >= ?", arrayOf(mac, "$since"), null, null, "ts").use { c ->
            buildList {
                fun int(i: Int) = if (c.isNull(i)) null else c.getInt(i)
                while (c.moveToNext()) add(Record(c.getLong(0), int(1), int(2), int(3), c.getInt(4) != 0, c.getInt(5) != 0, c.getInt(6) != 0))
            }
        }
    }.getOrDefault(emptyList())

    /**
     * Rough hours per full charge: battery used by the earbuds while not charging, divided into the time it took.
     * Null until at least 15% has been used in total.
     */
    fun hoursPerCharge(rows: List<Record>): Double? {
        var used = 0.0; var ms = 0L
        for ((a, b) in rows.zipWithNext()) {
            if (a.isGap || b.isGap || a.chargingLeft || a.chargingRight || b.chargingLeft || b.chargingRight) continue
            val drop = listOfNotNull(a.left?.let { l -> b.left?.let { l - it } }, a.right?.let { r -> b.right?.let { r - it } }).average()
            // Rows arrive every 1% while in use, so a long quiet stretch means the earbuds sat idle; leave it out.
            if (drop.isNaN() || drop < 0 || b.time - a.time > 30 * 60_000) continue
            used += drop; ms += b.time - a.time
        }
        if (used < 15) return null
        return ms / 3_600_000.0 / used * 100
    }
}
