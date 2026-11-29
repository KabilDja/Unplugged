package com.kabildja.unplugged

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock

/**
 * Foreground service that runs `getevent -l` as root and watches for volume up
 * and volume down being pressed together (both DOWN within WINDOW_MS). That
 * toggles the bypass. Works with the screen off.
 */
class PowerWatcherService : Service() {
    companion object {
        const val WINDOW_MS = 300L
        const val COOLDOWN_MS = 1000L
        private const val CHANNEL = "watcher"
        private const val NOTIF_ID = 1

        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, PowerWatcherService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, PowerWatcherService::class.java))
        }
    }

    @Volatile private var running = false
    private var proc: Process? = null
    private var thread: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Volume button shortcut", NotificationManager.IMPORTANCE_MIN)
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_bypass)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Press volume up + down together to toggle bypass")
            .setOngoing(true)
            .build()
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
        if (!running) {
            running = true
            thread = Thread { watchLoop() }.also { it.isDaemon = true; it.start() }
        }
        return START_STICKY
    }

    private fun watchLoop() {
        var upAt = 0L
        var downAt = 0L
        var lastToggle = 0L
        while (running) {
            try {
                val p = ProcessBuilder("su", "-c", "getevent -l").redirectErrorStream(true).start()
                proc = p
                p.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (!running) break
                        if (!line.contains("DOWN")) continue
                        val now = SystemClock.elapsedRealtime()
                        if (line.contains("KEY_VOLUMEUP")) upAt = now
                        else if (line.contains("KEY_VOLUMEDOWN")) downAt = now
                        else continue
                        if (upAt != 0L && downAt != 0L &&
                            Math.abs(upAt - downAt) <= WINDOW_MS &&
                            now - lastToggle > COOLDOWN_MS
                        ) {
                            lastToggle = now
                            upAt = 0L
                            downAt = 0L
                            try { Bypass.toggle() } catch (_: Throwable) {}
                        }
                    }
                }
            } catch (_: Throwable) {
            }
            // getevent exited (root lost or killed). Retry after a short pause.
            if (running) try { Thread.sleep(3000) } catch (_: InterruptedException) {}
        }
    }

    override fun onDestroy() {
        running = false
        proc?.destroy()
        thread?.interrupt()
        super.onDestroy()
    }
}
