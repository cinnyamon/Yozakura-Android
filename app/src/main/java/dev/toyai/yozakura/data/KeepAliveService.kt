package dev.toyai.yozakura.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

/**
 * Keeps the process and the CPU alive while the user is away from the app, so
 * pattern playback and BLE pulses continue instead of being frozen or killed.
 * Started only when the user turns on Background playback in Setup, and it
 * holds a partial wake lock while it runs.
 */
class KeepAliveService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        val settings = AppSettings(this)
        val relayOn = settings.relayToken != null
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL, "Playback keep-alive", NotificationManager.IMPORTANCE_LOW,
            ).apply { description = "Keeps pattern playback running in the background" },
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setContentTitle("Yozakura is running")
            .setContentText(
                if (relayOn) "Friends relay stays connected in the background"
                else "Pattern playback stays alive in the background",
            )
            .setSmallIcon(dev.toyai.yozakura.R.drawable.ic_stat_keepalive)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(ID, notification)
        }
        wakeLock = (getSystemService(PowerManager::class.java))
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "yozakura:keepalive")
            .apply { acquire(6 * 60 * 60 * 1000L) } // six-hour safety cap
        // Friends can send toy commands while the phone sleeps, so keep the
        // relay socket reconnecting as long as this service runs.
        if (relayOn) RelayLocator.get().connect()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (AppSettings(this).relayToken != null) RelayLocator.get().connect()
        return START_STICKY
    }

    override fun onDestroy() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private companion object {
        const val ID = 1
        const val CHANNEL = "keepalive"
    }
}