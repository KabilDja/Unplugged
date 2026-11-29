package com.kabildja.unplugged

import android.app.Application
import android.content.Context
import com.topjohnwu.superuser.Shell

class App : Application() {
    companion object {
        lateinit var ctx: Context
            private set

        init {
            Shell.enableVerboseLogging = false
            Shell.setDefaultBuilder(Shell.Builder.create().setTimeout(10))
        }
    }

    override fun onCreate() {
        super.onCreate()
        ctx = applicationContext
    }
}
