package com.kabildja.unplugged

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.topjohnwu.superuser.Shell

/**
 * Flips the "stop charging, run from the charger" switch through a root shell.
 * Samsung uses the pass_through setting. Other phones use a kernel control
 * file from ACC's switch list (see NOTICE), found by [detect].
 */
object Bypass {
    private const val KEY = "pass_through"
    private const val SAMSUNG = "samsung"

    /** One kernel control file: [normal] lets the battery charge, [bypass] stops it. */
    data class Step(val path: String, val normal: String, val bypass: String)

    /** One or more files written in order. Most phones need one. */
    data class Switch(val steps: List<Step>) {
        constructor(path: String, normal: String, bypass: String) : this(listOf(Step(path, normal, bypass)))
        val label get() = steps.joinToString(" + ") { it.path.removePrefix("/sys/").removePrefix("class/power_supply/") }
        /** The step that tells on from off: the first whose two values differ. */
        val probe get() = steps.firstOrNull { it.normal != it.bypass } ?: steps.first()
    }

    /** Layer 1: the standard Linux node. */
    private val STANDARD = Switch("/sys/class/power_supply/battery/charge_behaviour", "auto", "inhibit-charge")

    private fun prefs() = App.ctx.getSharedPreferences("bypass", Context.MODE_PRIVATE)

    private fun isSamsung() = android.os.Build.MANUFACTURER.equals(SAMSUNG, ignoreCase = true)

    /** The chosen switch, or null on Samsung / when nothing was detected. */
    fun chosen(): Switch? {
        val p = prefs().getString("switch", null) ?: return null
        val steps = p.split(";").mapNotNull {
            val x = it.split("|")
            if (x.size == 3) Step(x[0], x[1], x[2]) else null
        }
        return if (steps.isEmpty()) null else Switch(steps)
    }

    /** Short text for the UI. */
    fun method(): String = when {
        chosen() != null -> chosen()!!.label
        isSamsung() -> "Samsung pass_through"
        else -> "not detected"
    }

    fun isSupported(): Boolean = chosen() != null || isSamsung()

    /** Blocking. Do not call on the main thread. */
    fun isOn(): Boolean {
        val sw = chosen()
        if (sw != null) {
            val p = sw.probe
            return value(p.path) != p.normal
        }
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
            if (write(sw, on)) return on else return null
        } else {
            Shell.cmd("settings put system $KEY ${if (on) 1 else 0}").exec()
        }
        return if (res.isSuccess) on else null
    }

    private fun readFile(path: String): String? =
        Shell.cmd("cat $path").exec().out.firstOrNull()?.trim()

    /** Reads a node. "auto [inhibit-charge] force-discharge" style nodes give the bracketed word. */
    private fun value(path: String): String? {
        val raw = readFile(path) ?: return null
        return Regex("\\[(.*?)]").find(raw)?.groupValues?.get(1) ?: raw
    }

    /** A step value that is a path (battery/capacity) means the current contents of that file. */
    private fun concrete(v: String): String {
        if (!v.contains("/")) return v
        val f = resolve(v).firstOrNull() ?: return v
        return readFile(f) ?: v
    }

    /** Writes every step in order. True if all writes succeeded. */
    private fun write(sw: Switch, bypass: Boolean): Boolean {
        var ok = true
        for (st in sw.steps) {
            val v = concrete(if (bypass) st.bypass else st.normal)
            if (!Shell.cmd("echo $v > ${st.path}").exec().isSuccess) ok = false
        }
        return ok
    }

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

    /** Layer 2 fallback: vendor or chipset hints, matched against ACC's list and verified before use. */
    private fun hintPatterns(): List<String> {
        val maker = android.os.Build.MANUFACTURER.lowercase()
        val hw = android.os.Build.HARDWARE.lowercase()
        val out = mutableListOf<String>()
        if (maker == "google") out += "google,charger"
        if (hw.startsWith("mt")) out += listOf("mt-battery", "mtk_battery_cmd")
        if (maker == "oneplus" || maker == "oppo" || maker == "realme") out += "oplus"
        if (hw == "qcom" || hw.startsWith("sm") || hw.startsWith("sdm")) out += "qcom-battery"
        if (maker == "asus") out += "asuslib"
        if (maker == "lge") out += "lge"
        return out
    }

    private fun resolve(pattern: String): List<String> {
        val full = if (pattern.startsWith("/")) pattern else "/sys/class/power_supply/$pattern"
        return Shell.cmd("ls -d $full 2>/dev/null").exec().out.map { it.trim() }.filter { it.startsWith("/") }
    }

    /** ACC's single-file list expanded to real files on this phone, in ACC's order. */
    private fun accSwitches(): List<Switch> {
        val skipChargerEnable = android.os.Build.HARDWARE.lowercase() == "mt6795"
        val seen = mutableSetOf<String>()
        val out = mutableListOf<Switch>()
        for ((p, normal, bypass) in AccSwitches.ROWS) {
            if (skipChargerEnable && p.contains("ChargerEnable")) continue
            for (path in resolve(p)) if (seen.add(path)) out += Switch(path, normal, bypass)
        }
        return out
    }

    /** ACC's multi-file combinations where every file exists on this phone. */
    private fun accCombos(): List<Switch> = AccSwitches.COMBOS.mapNotNull { c ->
        val steps = c.map { (p, n, b) -> resolve(p).firstOrNull()?.let { Step(it, n, b) } }
        if (steps.any { it == null }) null else Switch(steps.filterNotNull())
    }

    private fun usable(sw: Switch) = sw.steps.all { Shell.cmd("[ -w ${it.path} ]").exec().isSuccess }

    /** Writes bypass, checks that charging really stops, restores. Needs the charger plugged in. */
    private fun works(sw: Switch): Boolean {
        val before = sw.steps.map { readFile(it.path) }
        write(sw, true)
        Thread.sleep(3000)
        val stopped = !charging()
        write(sw, false)
        sw.steps.forEachIndexed { i, st ->
            val b = before[i]
            if (sw.steps.size == 1 && b != null && b != st.normal && b != st.bypass) {
                Shell.cmd("echo $b > ${st.path}").exec()
            }
        }
        Thread.sleep(1500)
        return stopped
    }

    private fun save(sw: Switch, how: String): String {
        prefs().edit().putString("switch", sw.steps.joinToString(";") { "${it.path}|${it.normal}|${it.bypass}" }).apply()
        return "Found it ($how): ${sw.label}"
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
        val std = STANDARD
        if (usable(std) && readFile(std.steps[0].path)?.contains("inhibit-charge") == true) {
            return save(std, "standard node")
        }
        if (!plugged()) return "Plug in the charger, then try again."
        val all = accSwitches().filter { usable(it) }
        if (all.isEmpty() && accCombos().none { usable(it) }) return "No known charging switch found on this phone."
        // Layer 2
        val tried = mutableSetOf<Switch>()
        val hints = BY_DEVICE[android.os.Build.DEVICE]?.let { listOf(it) }.orEmpty() +
            all.filter { sw -> hintPatterns().any { h -> sw.steps.any { it.path.contains(h) } } }
        for (sw in hints.distinct()) {
            tried += sw
            if (works(sw)) return save(sw, "model lookup")
        }
        // Layer 3
        for (sw in all.filter { it !in tried }) {
            tried += sw
            if (works(sw)) return save(sw, "probe")
        }
        // Round 2: ACC's multi-file combinations, only after every single-file switch failed
        for (sw in accCombos().filter { usable(it) }) {
            tried += sw
            if (works(sw)) return save(sw, "multi-file")
        }
        return "Tried ${tried.size} switch(es), none stopped charging. This phone isn't supported yet."
    }
}
