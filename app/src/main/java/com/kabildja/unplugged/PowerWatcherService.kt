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
 * Foreground service that runs `getevent -l` as root and counts KEY_POWER
 * presses. Three presses within WINDOW_MS toggle the bypass.
 */
class PowerWatcherService : Service() {
    companion object {
        const val WINDOW_MS = 1200L
        const val PRESSES = 3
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
            NotificationChannel(CHANNEL, "Power button watcher", NotificationManager.IMPORTANCE_MIN)
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_bypass)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Triple-press power to toggle bypass")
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
        val times = ArrayDeque<Long>()
        while (running) {
            try {
                val p = ProcessBuilder("su", "-c", "getevent -l").redirectErrorStream(true).start()
                proc = p
                p.inputStream.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (!running) break
                        if (!line.contains("KEY_POWER") || !line.contains("DOWN")) continue
                        val now = SystemClock.elapsedRealtime()
                        times.addLast(now)
                        while (times.isNotEmpty() && now - times.first() > WINDOW_MS) times.removeFirst()
                        if (times.size >= PRESSES) {
                            times.clear()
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
