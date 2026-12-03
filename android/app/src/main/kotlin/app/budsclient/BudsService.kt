package app.budsclient

import android.annotation.SuppressLint
import android.app.*
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import android.bluetooth.BluetoothDevice
import app.budsclient.protocol.*
import kotlinx.coroutines.*

/** Keeps the earbud connection alive in the background. Foreground-typed so Android doesn't kill it. */
@SuppressLint("MissingPermission")
class BudsService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Earbud connection", NotificationManager.IMPORTANCE_MIN))
        val note = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Galaxy Buds")
            .setContentText("Connected in the background")
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true).build()
        ServiceCompat.startForeground(this, 1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)

        val address = intent?.getStringExtra(EXTRA_ADDRESS)
        val model = intent?.getStringExtra(EXTRA_MODEL)
        if (address != null && model != null) {            // the user picked a device in the setup screen
            getSharedPreferences("buds", MODE_PRIVATE).edit().putString("address", address).putString("model", model).apply()
            job?.cancel(); job = null
        }
        if (job?.isActive != true) job = scope.launch { connectToPairedBuds() }
        return START_STICKY
    }

    /** Name first (works for default names), then Bluetooth service UUIDs (works for renamed Buds2 and newer). */
    private fun guessSpec(d: BluetoothDevice): DeviceSpec? {
        DeviceSpecs.all.sortedByDescending { it.baseName.length }.firstOrNull { d.name?.contains(it.baseName, ignoreCase = true) == true }?.let { return it }
        val uuids = d.uuids?.map { it.uuid } ?: return null
        if (Uuids.SppNew !in uuids) return null
        val handsfree = java.util.UUID.fromString("0000111e-0000-1000-8000-00805f9b34fb")
        val leAudio = java.util.UUID.fromString("0000184e-0000-1000-8000-00805f9b34fb")
        return DeviceSpecs.byModel(if (handsfree in uuids && leAudio in uuids) Model.Buds2Pro else Model.Buds2)
    }

    private suspend fun connectToPairedBuds() {
        val adapter = getSystemService(BluetoothManager::class.java).adapter
        if (adapter == null || !adapter.isEnabled) { BudsRepository.onLink(Link.Idle, message = "Turn Bluetooth on"); return }
        val bonded = adapter.bondedDevices.toList()
        BudsRepository.setPaired(bonded.map { BudsRepository.Paired(it.name ?: it.address, it.address, guessSpec(it)?.model) }, needsSetup = false)

        val prefs = getSharedPreferences("buds", MODE_PRIVATE)
        val saved = prefs.getString("address", null)?.let { a -> bonded.firstOrNull { it.address == a } }
        val savedSpec = prefs.getString("model", null)?.let { m -> runCatching { Model.valueOf(m) }.getOrNull() }?.let { DeviceSpecs.byModel(it) }
        val target = if (saved != null && savedSpec != null) saved to savedSpec
        else bonded.firstNotNullOfOrNull { d -> guessSpec(d)?.let { d to it } }

        if (target == null) {
            val msg = if (bonded.isEmpty()) "Pair your Galaxy Buds in Android settings first" else "Choose your earbuds"
            BudsRepository.setPaired(BudsRepository.paired.value, needsSetup = bonded.isNotEmpty())
            BudsRepository.onLink(Link.Idle, message = msg); return
        }
        prefs.edit().putString("address", target.first.address).putString("model", target.second.model.name).apply()
        BudsConnection(adapter, target.first, target.second).run()
    }

    override fun onDestroy() { scope.cancel(); BudsRepository.onLink(Link.Idle); super.onDestroy() }

    companion object {
        private const val CHANNEL = "connection"
        private const val EXTRA_ADDRESS = "address"
        private const val EXTRA_MODEL = "model"
        fun start(ctx: Context) = ctx.startForegroundService(Intent(ctx, BudsService::class.java))
        fun select(ctx: Context, address: String, model: Model) = ctx.startForegroundService(
            Intent(ctx, BudsService::class.java).putExtra(EXTRA_ADDRESS, address).putExtra(EXTRA_MODEL, model.name))
    }
}
