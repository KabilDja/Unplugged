package com.kabildja.unplugged

import com.topjohnwu.superuser.Shell

/** Reads and flips Samsung's pass_through setting through a root shell. */
object Bypass {
    private const val KEY = "pass_through"

    /** Blocking. Do not call on the main thread. */
    fun isOn(): Boolean {
        val out = Shell.cmd("settings get system $KEY").exec().out
        return out.firstOrNull()?.trim() == "1"
    }

    /** Blocking. Returns the new state, or null if root failed. */
    fun toggle(): Boolean? {
        if (Shell.isAppGrantedRoot() == false) return null
        val target = if (isOn()) 0 else 1
        val res = Shell.cmd("settings put system $KEY $target").exec()
        if (!res.isSuccess) return null
        return target == 1
    }
}
