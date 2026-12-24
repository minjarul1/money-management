package com.moneymanager.app.online

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.moneymanager.app.data.Prefs
import com.moneymanager.app.ui.Notifier
import com.moneymanager.app.util.Updates
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * The update check: the one internet connection Offline mode makes, and only while the switch is on
 * (Prefs.updateCheck). Asks GitHub for the latest release; a newer one gets a notification. Install
 * downloads the APK, checks its SHA-256 against the release notes and its signing certificate against
 * this app's, then hands it to Android's installer (the person confirms there). Nothing about the
 * person is sent: a plain GET with a generic User-Agent.
 */
object UpdateCheck {
    private const val LATEST = "https://api.github.com/repos/minjarul1/money-management/releases/latest"
    private const val DAY_MS = 86_400_000L
    private const val MAX_APK = 30L * 1024 * 1024

    data class Release(val version: String, val notes: String, val apkUrl: String, val sha256: String?)

    fun currentVersion(ctx: Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "0"

    /** Once a day at most, behind the switch. Starts its own thread. */
    fun maybeCheck(ctx: Context) {
        val app = ctx.applicationContext
        if (!Prefs.updateCheck(app)) return
        if (System.currentTimeMillis() - Prefs.lastUpdateCheck(app) < DAY_MS) return
        Prefs.setLastUpdateCheck(app, System.currentTimeMillis())
        Thread { runCatching { checkNow(app) } }.start()
    }

    /** Asks GitHub now (background thread). Returns the release if it is newer than this app, else null. */
    fun checkNow(ctx: Context): Release? {
        val r = fetchLatest() ?: return null
        Prefs.setLastUpdateCheck(ctx, System.currentTimeMillis())
        if (!Updates.isNewer(currentVersion(ctx), r.version)) return null
        Prefs.setAvailableUpdate(ctx, r.version)
        if (Prefs.notifiedVersion(ctx) != r.version) {
            Prefs.setNotifiedVersion(ctx, r.version)
            Notifier.updateAvailable(ctx, r.version.removePrefix("v"), r.notes)
        }
        return r
    }

    private fun fetchLatest(): Release? {
        val conn = (URL(LATEST).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "MoneyManager-app")
        }
        try {
            if (conn.responseCode != 200) return null
            val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
            val assets = o.optJSONArray("assets") ?: return null
            val names = (0 until assets.length()).map { assets.getJSONObject(it).optString("name") }
            val i = Updates.apkIndex(names).takeIf { it >= 0 } ?: return null
            val url = assets.getJSONObject(i).optString("browser_download_url")
            if (!url.startsWith("https://github.com/minjarul1/money-management/")) return null
            val notes = o.optString("body")
            return Release(o.optString("tag_name"), notes, url, Updates.apkSha256(notes))
        } finally {
            conn.disconnect()
        }
    }

    /** Outcome of [install], for a message to the person. */
    enum class Outcome { STARTED, NEED_PERMISSION, NO_UPDATE, NO_CHECKSUM, BAD_CHECKSUM, BAD_SIGNATURE, FAILED }

    /**
     * Downloads, checks and installs the latest release. Background thread. NEED_PERMISSION means the
     * "install unknown apps" page was opened: the person allows it and taps Install again.
     */
    fun install(activity: Activity): Outcome {
        val ctx = activity.applicationContext
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            activity.runOnUiThread {
                activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)))
            }
            return Outcome.NEED_PERMISSION
        }
        val r = runCatching { fetchLatest() }.getOrNull() ?: return Outcome.FAILED
        if (!Updates.isNewer(currentVersion(ctx), r.version)) return Outcome.NO_UPDATE
        val want = r.sha256 ?: return Outcome.NO_CHECKSUM
        val file = File(ctx.cacheDir, "update.apk")
        try {
            download(r.apkUrl, file)
            if (sha256(file) != want) { file.delete(); return Outcome.BAD_CHECKSUM }
            if (!sameSigner(ctx, file)) { file.delete(); return Outcome.BAD_SIGNATURE }
            commit(ctx, file)
            return Outcome.STARTED
        } catch (e: Exception) {
            file.delete()
            return Outcome.FAILED
        }
    }

    private fun download(url: String, to: File) {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "MoneyManager-app")
        }
        try {
            check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
            check(conn.url.protocol == "https") { "not https" }
            conn.inputStream.use { input ->
                to.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        check(total <= MAX_APK) { "too large" }
                        out.write(buf, 0, n)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** The downloaded APK is this app (same package) signed with the same key. */
    @Suppress("DEPRECATION")
    private fun sameSigner(ctx: Context, apk: File): Boolean {
        val pm = ctx.packageManager
        fun digests(sigs: Array<android.content.pm.Signature>?) =
            sigs.orEmpty().map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } }.toSet()
        return if (Build.VERSION.SDK_INT >= 28) {
            val flags = PackageManager.GET_SIGNING_CERTIFICATES
            val theirs = pm.getPackageArchiveInfo(apk.path, flags) ?: return false
            if (theirs.packageName != ctx.packageName) return false
            val mine = pm.getPackageInfo(ctx.packageName, flags)
            val a = digests(theirs.signingInfo?.apkContentsSigners)
            a.isNotEmpty() && a == digests(mine.signingInfo?.apkContentsSigners)
        } else {
            val theirs = pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNATURES) ?: return false
            if (theirs.packageName != ctx.packageName) return false
            val mine = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNATURES)
            val a = digests(theirs.signatures)
            a.isNotEmpty() && a == digests(mine.signatures)
        }
    }

    private fun commit(ctx: Context, apk: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            apk.inputStream().use { input ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val pi = PendingIntent.getBroadcast(ctx, id, Intent(ctx, InstallReceiver::class.java), flags)
            session.commit(pi.intentSender)
        }
        apk.delete()
    }

    /** Android asks the person to confirm the install: open its screen. */
    class InstallReceiver : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999) == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}
