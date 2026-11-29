package com.kabildja.unplugged

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.topjohnwu.superuser.Shell

class MainActivity : AppCompatActivity() {
    private lateinit var stateText: TextView
    private lateinit var stateSub: TextView
    private lateinit var rootText: TextView
    private lateinit var toggleButton: Button
    private lateinit var methodText: TextView
    private lateinit var detectButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        val prefs = getSharedPreferences("bypass", Context.MODE_PRIVATE)

        stateText = findViewById(R.id.stateText)
        stateSub = findViewById(R.id.stateSub)
        rootText = findViewById(R.id.rootText)
        toggleButton = findViewById(R.id.toggleButton)
        methodText = findViewById(R.id.methodText)
        detectButton = findViewById(R.id.detectButton)
        detectButton.setOnClickListener {
            detectButton.isEnabled = false
            detectButton.text = "Testing... keep the charger plugged in"
            Thread {
                val msg = try { Bypass.detect() } catch (e: Throwable) { "Detection failed: ${e.message}" }
                runOnUiThread {
                    detectButton.text = "Detect my phone"
                    detectButton.isEnabled = true
                    android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show()
                }
                refresh()
            }.start()
        }

        toggleButton.setOnClickListener {
            toggleButton.isEnabled = false
            Thread {
                try { Bypass.toggle() } catch (_: Throwable) {}
                refresh()
            }.start()
        }

        val watcher = findViewById<MaterialSwitch>(R.id.switchWatcher)
        watcher.isChecked = prefs.getBoolean("watcher", false)
        watcher.setOnCheckedChangeListener { _, on ->
            prefs.edit().putBoolean("watcher", on).apply()
            if (on) PowerWatcherService.start(this) else PowerWatcherService.stop(this)
        }

        val alias = ComponentName(this, "$packageName.Launcher")
        val hide = findViewById<MaterialSwitch>(R.id.switchHide)
        hide.isChecked = packageManager.getComponentEnabledSetting(alias) ==
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        hide.setOnCheckedChangeListener { btn, on ->
            if (!btn.isPressed) return@setOnCheckedChangeListener
            if (on) {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Hide app icon?")
                    .setMessage(
                        "The icon disappears from the home screen and app drawer. " +
                        "The tile and the volume-button shortcut keep working.\n\n" +
                        "To open the app again:\n" +
                        "- Long-press the Unplugged tile in Quick Settings, or\n" +
                        "- Run as root:\n" +
                        "pm enable $packageName/$packageName.Launcher"
                    )
                    .setPositiveButton("Hide") { _, _ -> setLauncherEnabled(alias, false) }
                    .setNegativeButton("Cancel") { _, _ -> hide.isChecked = false }
                    .setOnCancelListener { hide.isChecked = false }
                    .show()
            } else {
                setLauncherEnabled(alias, true)
            }
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        Thread { refresh() }.start()
    }

    private fun setLauncherEnabled(alias: ComponentName, enabled: Boolean) {
        packageManager.setComponentEnabledSetting(
            alias,
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
    }

    /** Blocking root read. Root is requested automatically by the first shell call. */
    private fun refresh() {
        val root = try { Shell.getShell().isRoot } catch (_: Throwable) { false }
        val on = if (root) try { Bypass.isOn() } catch (_: Throwable) { false } else false
        val supported = Bypass.isSupported()
        runOnUiThread {
            methodText.text = "Method: " + Bypass.method()
            detectButton.visibility = if (root && !supported) android.view.View.VISIBLE else android.view.View.GONE
            if (!root) {
                stateText.text = "—"
                stateText.setTextColor(getColor(R.color.off))
                stateSub.text = "Root access is needed"
                rootText.text = "Root: not granted. Allow it in KernelSU / Magisk when asked."
                rootText.setTextColor(getColor(R.color.warn))
                toggleButton.isEnabled = false
                return@runOnUiThread
            }
            if (!supported) {
                stateText.text = "—"
                stateText.setTextColor(getColor(R.color.off))
                stateSub.text = "Tap Detect my phone (charger plugged in)"
                rootText.text = "Root: granted"
                rootText.setTextColor(getColor(R.color.text_secondary))
                toggleButton.isEnabled = false
                return@runOnUiThread
            }
            stateText.text = if (on) "ON" else "OFF"
            stateText.setTextColor(getColor(if (on) R.color.mint else R.color.off))
            stateSub.text = if (on) "Running from the charger" else "Charging normally"
            rootText.text = "Root: granted"
            rootText.setTextColor(getColor(R.color.text_secondary))
            toggleButton.text = if (on) "Turn off bypass" else "Turn on bypass"
            toggleButton.isEnabled = true
        }
    }
}
