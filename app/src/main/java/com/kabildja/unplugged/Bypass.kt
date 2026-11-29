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

    /** Layer 2: exact phone models (android.os.Build.DEVICE) mapped to their switch. Add verified phones here. */
    private val BY_DEVICE: Map<String, Switch> = emptyMap()

    /** Layer 2 fallback: vendor or chipset hints, tried first and verified before use. */
    private fun hints(): List<Switch> {
        val maker = android.os.Build.MANUFACTURER.lowercase()
        val hw = android.os.Build.HARDWARE.lowercase()
        val out = mutableListOf<Switch>()
        BY_DEVICE[android.os.Build.DEVICE]?.let { out += it }
        fun named(p: String) = KNOWN.filter { it.path.contains(p) }
        if (maker == "google") out += named("google,charger")
        if (maker == "motorola") out += named("mmi_charging")
        if (hw.startsWith("mt")) out += named("mt-battery")
        if (hw == "qcom" || hw.startsWith("sm") || hw.startsWith("sdm")) out += named("qcom-battery") + named("input_suspend")
        return out.distinct()
    }

    private fun usable(sw: Switch) = Shell.cmd("[ -w ${sw.path} ]").exec().isSuccess

    /** Writes bypass, checks that charging really stops, restores. Needs the charger plugged in. */
    private fun works(sw: Switch): Boolean {
        val before = readFile(sw.path)
        Shell.cmd("echo ${sw.bypass} > ${sw.path}").exec()
        Thread.sleep(3000)
        val stopped = !charging()
        Shell.cmd("echo ${sw.normal} > ${sw.path}").exec()
        if (before != null && before != sw.normal && before != sw.bypass) {
            Shell.cmd("echo $before > ${sw.path}").exec()
        }
        Thread.sleep(1500)
        return stopped
    }

    private fun save(sw: Switch, how: String): String {
        prefs().edit().putString("switch", "${sw.path}|${sw.normal}|${sw.bypass}").apply()
        return "Found it ($how): ${sw.path.removePrefix("/sys/")}"
    }

    /**
     * Blocking, up to ~30 s. Three layers:
     * 1. the standard Linux charge_behaviour node, accepted without a test,
     * 2. a per-model / vendor lookup, verified with the charger plugged in,
     * 3. probing every known switch that exists.
     * Returns a message for the user and saves the winner.
     */
    fun detect(): String {
        if (!Shell.getShell().isRoot) return "Root is needed first."
        if (isSamsung()) {
            prefs().edit().remove("switch").apply()
            return "Samsung phone: using pass_through."
        }
        // Layer 1
        val std = KNOWN[0]
        if (usable(std) && readFile(std.path)?.contains("inhibit-charge") == true) {
            return save(std, "standard node")
        }
        if (!plugged()) return "Plug in the charger, then try again."
        // Layer 2
        val tried = mutableSetOf<Switch>()
        for (sw in hints().filter { usable(it) }) {
            tried += sw
            if (works(sw)) return save(sw, "model lookup")
        }
        // Layer 3
        val rest = KNOWN.filter { it !in tried && usable(it) }
        for (sw in rest) {
            tried += sw
            if (works(sw)) return save(sw, "probe")
        }
        return if (tried.isEmpty()) "No known charging switch found on this phone."
        else "Tried ${tried.size} switch(es), none stopped charging. This phone isn't supported yet."
    }
}
