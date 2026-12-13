package com.moneymanager.app.online

import android.content.Context
import com.moneymanager.app.R

/** Offline/online choice, the signed-in account and sync state (private app storage; never logged). */
object Account {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("account", Context.MODE_PRIVATE)

    /** The free server built into this copy of the app ("" if the build has none). */
    fun builtIn(ctx: Context): String = normalize(ctx.getString(R.string.default_server))

    /** The person's own (self-hosted) server address, if they set one. */
    fun ownServer(ctx: Context): String = sp(ctx).getString("server", null)?.takeIf { it.isNotBlank() } ?: ""

    /** True = use [ownServer]; false = the built-in free server. Older installs that set a server keep it. */
    fun usesOwn(ctx: Context): Boolean {
        if (builtIn(ctx).isBlank()) return true
        val chosen = sp(ctx).getString("server_kind", null)
        return if (chosen != null) chosen == "own" else ownServer(ctx).let { it.isNotBlank() && it != builtIn(ctx) }
    }

    fun setUsesOwn(ctx: Context, own: Boolean) = sp(ctx).edit().putString("server_kind", if (own) "own" else "builtin").apply()

    /** The server this phone talks to in Online mode. */
    fun server(ctx: Context): String = if (usesOwn(ctx)) ownServer(ctx) else builtIn(ctx)

    fun setServer(ctx: Context, url: String) = sp(ctx).edit().putString("server", normalize(url)).apply()

    /** "" = not chosen yet (asked after the opening animation), "offline" or "online". */
    fun mode(ctx: Context): String = sp(ctx).getString("mode", "") ?: ""
    fun setMode(ctx: Context, mode: String) = sp(ctx).edit().putString("mode", mode).apply()
    fun isOnline(ctx: Context) = mode(ctx) == ONLINE

    const val OFFLINE = "offline"
    const val ONLINE = "online"

    fun token(ctx: Context): String? = sp(ctx).getString("token", null)
    fun who(ctx: Context): String = sp(ctx).getString("who", "") ?: ""
    fun signedIn(ctx: Context) = token(ctx) != null

    fun signIn(ctx: Context, token: String, who: String) =
        sp(ctx).edit().putString("token", token).putString("who", who).putInt("version", 0).putLong("last_sync", 0).apply()

    /** Forget the account on this phone. The money data on the phone is kept. */
    fun signOut(ctx: Context) =
        sp(ctx).edit().remove("token").remove("who").remove("version").remove("last_sync").remove("error").apply()

    fun lastSync(ctx: Context): Long = sp(ctx).getLong("last_sync", 0)
    fun lastError(ctx: Context): String? = sp(ctx).getString("error", null)

    fun synced(ctx: Context, version: Int) =
        sp(ctx).edit().putInt("version", version).putLong("last_sync", System.currentTimeMillis()).remove("error").apply()

    fun syncFailed(ctx: Context, message: String) = sp(ctx).edit().putString("error", message).apply()

    /** "192.168.0.10:8080" → "http://192.168.0.10:8080"; trailing slash removed. */
    fun normalize(url: String): String {
        var u = url.trim().trimEnd('/')
        if (u.isNotEmpty() && !u.startsWith("http://") && !u.startsWith("https://")) u = "http://$u"
        return u
    }

    /** True for http:// addresses outside a home network (data would travel unencrypted). */
    fun insecure(url: String): Boolean {
        if (!url.startsWith("http://")) return false
        val host = url.removePrefix("http://").substringBefore('/').substringBefore(':')
        val private = host == "localhost" || host.endsWith(".local") || host.startsWith("10.") ||
            host.startsWith("192.168.") || host.startsWith("127.") ||
            Regex("""^172\.(1[6-9]|2\d|3[01])\.""").containsMatchIn(host)
        return !private
    }
}
