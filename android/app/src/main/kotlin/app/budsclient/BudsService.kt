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
    // Any unexpected error is reported in the app instead of killing the process.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e ->
        BudsRepository.setDiagnostics("Error: ${e.javaClass.simpleName}: ${e.message}")
        BudsRepository.onLink(Link.Idle, message = "Something went wrong. Reopen the app to retry.")
    })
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

    private fun guessSpec(d: BluetoothDevice): DeviceSpec? =
        ModelDetector.detect(d.name, d.uuids?.map { it.uuid })?.let { DeviceSpecs.byModel(it) }

    private suspend fun connectToPairedBuds() {
        val adapter = getSystemService(BluetoothManager::class.java).adapter
        if (adapter == null || !adapter.isEnabled) { BudsRepository.onLink(Link.Idle, message = "Turn Bluetooth on"); return }
        val bonded = adapter.bondedDevices.toList()
        // Only Galaxy Buds are offered; other paired devices (cars, watches, speakers) are hidden.
        BudsRepository.setPaired(bonded.mapNotNull { d -> guessSpec(d)?.let { BudsRepository.Paired(d.name ?: d.address, d.address, it.model) } }, needsSetup = false)

        val prefs = getSharedPreferences("buds", MODE_PRIVATE)
        val saved = prefs.getString("address", null)?.let { a -> bonded.firstOrNull { it.address == a } }
        val savedSpec = prefs.getString("model", null)?.let { m -> runCatching { Model.valueOf(m) }.getOrNull() }?.let { DeviceSpecs.byModel(it) }
        val target = if (saved != null && savedSpec != null) saved to savedSpec
        else bonded.firstNotNullOfOrNull { d -> guessSpec(d)?.let { d to it } }

        if (target == null) {
            val msg = if (BudsRepository.paired.value.isEmpty()) "Pair your Galaxy Buds in Android settings first" else "Choose your earbuds"
            BudsRepository.setPaired(BudsRepository.paired.value, needsSetup = BudsRepository.paired.value.isNotEmpty())
            BudsRepository.onLink(Link.Idle, message = msg); return
        }
        prefs.edit().putString("address", target.first.address).putString("model", target.second.model.name).apply()
        BudsConnection(adapter, target.first, target.second).run()
    }

    // Retry the moment the earbuds connect to the phone again (e.g. taken out of the case) instead of waiting for the backoff.
    private val aclReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val d = if (android.os.Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                else @Suppress("DEPRECATION") i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
            val saved = getSharedPreferences("buds", MODE_PRIVATE).getString("address", null)
            if (d?.address != saved) return
            if (i.action == BluetoothDevice.ACTION_ACL_DISCONNECTED) { BudsRepository.aclDown = true; BudsRepository.log("Earbuds disconnected from the phone"); return }
            BudsRepository.aclDown = false
            if (BudsRepository.state.value.link != Link.Connected) BudsRepository.wake.trySend(Unit)
        }
    }
    private var receiverRegistered = false

    override fun onCreate() {
        super.onCreate()
        runCatching { registerReceiver(aclReceiver, android.content.IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED).apply { addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED) }); receiverRegistered = true }
    }

    override fun onDestroy() { if (receiverRegistered) runCatching { unregisterReceiver(aclReceiver) }; scope.cancel(); BudsRepository.onLink(Link.Idle); super.onDestroy() }

    companion object {
        private const val CHANNEL = "connection"
        private const val EXTRA_ADDRESS = "address"
        private const val EXTRA_MODEL = "model"
        fun start(ctx: Context) = ctx.startForegroundService(Intent(ctx, BudsService::class.java))
        fun select(ctx: Context, address: String, model: Model) = ctx.startForegroundService(
            Intent(ctx, BudsService::class.java).putExtra(EXTRA_ADDRESS, address).putExtra(EXTRA_MODEL, model.name))
    }
}
