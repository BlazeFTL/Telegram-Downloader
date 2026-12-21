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
        nm.deleteNotificationChannel("downloads")
        nm.createNotificationChannel(
            NotificationChannel(CH, "Downloads", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
        )
        foreground()
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tgdownloader:dl")
            .apply { acquire(6 * 60 * 60 * 1000L) }
        runCatching {
            wifi = applicationContext.getSystemService(WifiManager::class.java)
                ?.createWifiLock(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "tgdownloader:wifi")
                ?.apply { setReferenceCounted(false); acquire() }
        }
        scope.launch {
            while (true) {
                delay(1000)
                val s = Downloads.stats.value
                if (s.busy) nm.notify(ID, build(s))
            }
        }
        scope.launch {
            Downloads.stats.collectLatest { s ->
                if (!s.busy) {
                    delay(3000)
                    if (!Downloads.stats.value.busy) stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        foreground()
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        wake?.let { if (it.isHeld) it.release() }
        wifi?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private fun foreground() =
        startForeground(ID, build(Downloads.stats.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    private fun build(s: Stats): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val live = Downloads.jobs.value.filter {
            it.status == Status.DOWNLOADING || it.status == Status.QUEUED || it.status == Status.SAVING
        }
        val title = when (live.size) {
            0 -> "TG Downloader"
            1 -> live[0].name
            else -> "Downloading ${live.size} files"
        }
        val percent = (s.progress * 100).toInt()
        val text = when {
            s.speed > 0 -> "$percent% · ${fmtSpeed(s.speed)}" + if (s.eta >= 0) " · ${fmtEta(s.eta)} left" else ""
            s.saving > 0 && s.active == 0 -> "Saving…"
            s.done > 0 -> "$percent% · Waiting…"
            else -> "Starting…"
        }
        return NotificationCompat.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat)
            .setColor(0xFF5E35B1.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setProgress(100, percent, s.done == 0L)
            .build()
    }

    companion object {
        private const val CH = "downloads_v2"
        private const val ID = 1
    }
}
