package com.kabildja.unplugged

import android.app.Application
import com.topjohnwu.superuser.Shell

class App : Application() {
    companion object {
        init {
            Shell.enableVerboseLogging = false
            Shell.setDefaultBuilder(Shell.Builder.create().setTimeout(10))
        }
    }
}
