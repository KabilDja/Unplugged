package com.kabildja.unplugged

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = context.getSharedPreferences("bypass", Context.MODE_PRIVATE)
        if (prefs.getBoolean("watcher", false)) PowerWatcherService.start(context)
    }
}
