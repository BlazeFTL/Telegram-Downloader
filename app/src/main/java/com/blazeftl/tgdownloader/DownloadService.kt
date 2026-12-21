package com.blazeftl.tgdownloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH, "Downloads", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }
        )
        startForeground(ID, build(Stats(), true), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tgdownloader:dl")
            .apply { acquire(6 * 60 * 60 * 1000L) }
        runCatching {
            wifi = applicationContext.getSystemService(WifiManager::class.java)
                ?.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "tgdownloader:wifi")
                ?.apply { setReferenceCounted(false); acquire() }
        }
        scope.launch {
            Downloads.stats.collectLatest { s ->
                if (s.busy) {
                    nm.notify(ID, build(s, false))
                } else {
                    delay(3000)
                    if (!Downloads.stats.value.busy) stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        scope.cancel()
        wake?.let { if (it.isHeld) it.release() }
        wifi?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private fun build(s: Stats, idle: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val title = if (idle || s.speed == 0L) "TG Downloader" else "TG Downloader · ${fmtSpeed(s.speed)}"
        val text = if (idle) "Starting…" else
            "${s.active} active · ${s.queued} queued" + if (s.eta >= 0) " · ${fmtEta(s.eta)} left" else ""
        return NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFF5E35B1.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(100, (s.progress * 100).toInt(), idle || s.total == 0L)
            .build()
    }

    companion object {
        private const val CH = "downloads"
        private const val ID = 1
    }
}
