package com.kabildja.unplugged

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import com.topjohnwu.superuser.Shell

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("bypass", Context.MODE_PRIVATE)
        val pad = (20 * resources.displayMetrics.density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
        }
        fun text(s: String, size: Float = 16f) = TextView(this).apply {
            this.text = s; textSize = size; setPadding(0, 0, 0, pad)
        }
        root.addView(text(getString(R.string.app_name), 28f))
        root.addView(text(
            "Toggles Samsung's pass_through setting so the phone runs from the charger " +
            "instead of the battery.\n\n" +
            "1. Add the \"${getString(R.string.tile_label)}\" tile to Quick Settings (edit tiles).\n" +
            "2. Optional: turn on the watcher to triple-press the power button to toggle."
        ))

        status = text("Root: not checked")
        root.addView(status)
        root.addView(Button(this).apply {
            text = "Grant root"
            setOnClickListener { checkRoot() }
        })

        val sw = Switch(this).apply {
            text = "Triple-press power watcher"
            isChecked = prefs.getBoolean("watcher", false)
            setPadding(0, pad, 0, pad)
            setOnCheckedChangeListener { _, on ->
                prefs.edit().putBoolean("watcher", on).apply()
                if (on) PowerWatcherService.start(this@MainActivity)
                else PowerWatcherService.stop(this@MainActivity)
            }
        }
        root.addView(sw)

        val alias = ComponentName(this, "$packageName.Launcher")
        val hide = Switch(this).apply {
            text = "Hide app from launcher"
            isChecked = packageManager.getComponentEnabledSetting(alias) ==
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            setPadding(0, 0, 0, pad)
        }
        fun setLauncherEnabled(enabled: Boolean) {
            packageManager.setComponentEnabledSetting(
                alias,
                if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
        hide.setOnCheckedChangeListener { btn, on ->
            if (!btn.isPressed) return@setOnCheckedChangeListener
            if (on) {
                AlertDialog.Builder(this)
                    .setTitle("Hide from launcher?")
                    .setMessage(
                        "The icon disappears from the home screen and app drawer. " +
                        "The tile and the power-button watcher keep working.\n\n" +
                        "To open the app again:\n" +
                        "- Long-press the Unplugged tile in Quick Settings, or\n" +
                        "- Run as root:\n" +
                        "pm enable $packageName/$packageName.Launcher"
                    )
                    .setPositiveButton("Hide") { _, _ -> setLauncherEnabled(false) }
                    .setNegativeButton("Cancel") { _, _ -> hide.isChecked = false }
                    .setOnCancelListener { hide.isChecked = false }
                    .show()
            } else {
                setLauncherEnabled(true)
            }
        }
        root.addView(hide)

        val gap = TextView(this).apply { gravity = Gravity.START }
        root.addView(gap)
        setContentView(root)

        if (android.os.Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        checkRoot()
    }

    private fun checkRoot() {
        status.text = "Root: checking..."
        Shell.getShell { shell ->
            runOnUiThread {
                status.text = if (shell.isRoot) "Root: granted" else "Root: NOT granted"
            }
        }
    }
}
