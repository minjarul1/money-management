package com.moneymanager.app.util

/** Rules for the update check (pure, unit-tested). The network part is online/UpdateCheck. */
object Updates {

    /** True if release [tag] (e.g. "v0.13.0") is a newer stable version than [current] ("0.12.1"). Pre-releases are ignored. */
    fun isNewer(current: String, tag: String): Boolean {
        val new = parts(tag) ?: return false
        val cur = parts(current) ?: return false
        for (i in 0 until maxOf(new.size, cur.size)) {
            val a = new.getOrElse(i) { 0 }
            val b = cur.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun parts(v: String): List<Int>? {
        val s = v.trim().removePrefix("v").removePrefix("V")
        if (s.isEmpty() || !s.all { it.isDigit() || it == '.' }) return null
        return s.split('.').map { it.toIntOrNull() ?: return null }
    }

    private val SHA = Regex("""APK SHA-256:\s*`?([0-9a-fA-F]{64})\b""")

    /** The APK's SHA-256 from the release notes' "APK SHA-256: `…`" line, lower-case; null if missing. */
    fun apkSha256(notes: String): String? = SHA.find(notes)?.groupValues?.get(1)?.lowercase()

    /** Index of the first asset whose name ends in .apk, or -1. */
    fun apkIndex(names: List<String>): Int = names.indexOfFirst { it.lowercase().endsWith(".apk") }
}
