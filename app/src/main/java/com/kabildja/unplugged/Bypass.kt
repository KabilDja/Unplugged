package com.kabildja.unplugged

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.topjohnwu.superuser.Shell

/**
 * Flips the "stop charging, run from the charger" switch through a root shell.
 * Samsung uses the pass_through setting. Other phones use a known kernel
 * control file, found by [detect].
 */
object Bypass {
    private const val KEY = "pass_through"
    private const val SAMSUNG = "samsung"

    /** A kernel control file: [normal] lets the battery charge, [bypass] stops it. */
    data class Switch(val path: String, val normal: String, val bypass: String)

    /** Known switches, most common first. Unverified on most phones: this is a test list. */
    val KNOWN = listOf(
        Switch("/sys/class/power_supply/battery/charge_behaviour", "auto", "inhibit-charge"),
        Switch("/sys/class/power_supply/battery/input_suspend", "0", "1"),
        Switch("/sys/class/power_supply/battery/charging_enabled", "1", "0"),
        Switch("/sys/class/power_supply/battery/battery_charging_enabled", "1", "0"),
        Switch("/sys/class/power_supply/battery/batt_slate_mode", "0", "1"),
        Switch("/sys/class/power_supply/battery/mmi_charging_enable", "1", "0"),
        Switch("/sys/class/qcom-battery/input_suspend", "0", "1"),
        Switch("/sys/devices/platform/google,charger/charge_disable", "0", "1"),
        Switch("/sys/devices/platform/mt-battery/disable_charger", "0", "1"),
    )

    private fun prefs() = App.ctx.getSharedPreferences("bypass", Context.MODE_PRIVATE)

    private fun isSamsung() = android.os.Build.MANUFACTURER.equals(SAMSUNG, ignoreCase = true)

    /** The chosen switch, or null on Samsung / when nothing was detected. */
    fun chosen(): Switch? {
        val p = prefs().getString("switch", null) ?: return null
        val parts = p.split("|")
        return if (parts.size == 3) Switch(parts[0], parts[1], parts[2]) else null
    }

    /** Short text for the UI. */
    fun method(): String = when {
        chosen() != null -> chosen()!!.path.removePrefix("/sys/")
        isSamsung() -> "Samsung pass_through"
        else -> "not detected"
    }

    fun isSupported(): Boolean = chosen() != null || isSamsung()

    /** Blocking. Do not call on the main thread. */
    fun isOn(): Boolean {
        val sw = chosen()
        if (sw != null) return readFile(sw.path) == sw.bypass
        val out = Shell.cmd("settings get system $KEY").exec().out
        return out.firstOrNull()?.trim() == "1"
    }

    /** Blocking. Returns the new state, or null if root or the method failed. */
    fun toggle(): Boolean? {
        if (Shell.isAppGrantedRoot() == false) return null
        if (!isSupported()) return null
        return set(!isOn())
    }

    private fun set(on: Boolean): Boolean? {
        val sw = chosen()
        val res = if (sw != null) {
            Shell.cmd("echo ${if (on) sw.bypass else sw.normal} > ${sw.path}").exec()
        } else {
            Shell.cmd("settings put system $KEY ${if (on) 1 else 0}").exec()
        }
        return if (res.isSuccess) on else null
    }

    private fun readFile(path: String): String? =
        Shell.cmd("cat $path").exec().out.firstOrNull()?.trim()

    private fun plugged(): Boolean {
        val i = App.ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        return (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    }

    private fun charging(): Boolean {
        val s = readFile("/sys/class/power_supply/battery/status")?.lowercase()
        return s == "charging" || s == "full"
    }

    /**
     * Blocking, takes up to ~30 s. Needs the charger plugged in. Tries each known
     * switch that exists, checks that charging really stops, then restores it.
     * Returns a message for the user and saves the winner.
     */
    fun detect(): String {
        if (Shell.getShell().isRoot.not()) return "Root is needed first."
        if (isSamsung()) {
            prefs().edit().remove("switch").apply()
            return "Samsung phone: using pass_through."
        }
        if (!plugged()) return "Plug in the charger, then try again."
        val existing = KNOWN.filter { Shell.cmd("[ -w ${it.path} ]").exec().isSuccess }
        if (existing.isEmpty()) return "No known charging switch found on this phone."
        for (sw in existing) {
            val before = readFile(sw.path)
            Shell.cmd("echo ${sw.bypass} > ${sw.path}").exec()
            Thread.sleep(3000)
            val stopped = !charging()
            Shell.cmd("echo ${sw.normal} > ${sw.path}").exec()
            if (before != null && before != sw.normal && before != sw.bypass) {
                Shell.cmd("echo $before > ${sw.path}").exec()
            }
            Thread.sleep(1500)
            if (stopped) {
                prefs().edit().putString("switch", "${sw.path}|${sw.normal}|${sw.bypass}").apply()
                return "Found it: ${sw.path.removePrefix("/sys/")}"
            }
        }
        return "Tried ${existing.size} switch(es), none stopped charging. This phone isn't supported yet."
    }
}
