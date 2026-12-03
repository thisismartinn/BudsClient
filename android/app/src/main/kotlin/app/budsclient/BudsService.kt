package app.budsclient

import android.annotation.SuppressLint
import android.app.*
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import app.budsclient.protocol.DeviceSpecs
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

        if (job?.isActive != true) job = scope.launch { connectToPairedBuds() }
        return START_STICKY
    }

    private suspend fun connectToPairedBuds() {
        val adapter = getSystemService(BluetoothManager::class.java).adapter
        if (adapter == null || !adapter.isEnabled) { BudsRepository.onLink(Link.Idle, message = "Turn Bluetooth on"); return }
        // Longest base name first, so "Buds2 Pro" is not mistaken for "Buds2".
        val found = adapter.bondedDevices.firstNotNullOfOrNull { d ->
            DeviceSpecs.all.sortedByDescending { it.baseName.length }.firstOrNull { d.name?.contains(it.baseName) == true }?.let { d to it }
        }
        if (found == null) { BudsRepository.onLink(Link.Idle, message = "Pair your Galaxy Buds in Android settings first"); return }
        BudsConnection(adapter, found.first, found.second).run()
    }

    override fun onDestroy() { scope.cancel(); BudsRepository.onLink(Link.Idle); super.onDestroy() }

    companion object {
        private const val CHANNEL = "connection"
        fun start(ctx: Context) = ctx.startForegroundService(Intent(ctx, BudsService::class.java))
    }
}
