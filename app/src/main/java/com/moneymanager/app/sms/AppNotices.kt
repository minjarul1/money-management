package com.moneymanager.app.sms

/**
 * Payment apps (bKash, CellFin, ...) that tell you about money in their own app notification, sometimes
 * with no SMS at all. Pure Kotlin (no Android imports) so it is unit-testable; the Android side is
 * [NotificationReader].
 *
 * Only notifications posted by these exact apps are read: Android tells us the package that posted a
 * notification and another app cannot post under it, so this is as safe as an alphanumeric SMS sender.
 * Every other app's notifications are ignored without being looked at.
 */
object AppNotices {

    /** Package → the sender name the parser already trusts (see [SmsParser.sourceOf] and [Banks]). */
    private val APPS = mapOf(
        "com.bKash.customerapp" to "bKash",
        "com.ibbl.cellfin" to "CellFin",
        "com.konasl.nagad" to "NAGAD",
        "com.dbbl.mbs.apps.main" to "Rocket",
    )

    /** Added to the saved sender ("bKash app") so the lists show where a transaction came from. */
    const val SUFFIX = " app"

    /** "bKash app" → "bKash": the sender name the parser knows. Other senders are returned as they are. */
    fun plain(sender: String): String =
        if (sender.endsWith(SUFFIX) && senderFor(sender.dropLast(SUFFIX.length)) != null) sender.dropLast(SUFFIX.length) else sender

    fun isApp(sender: String): Boolean = plain(sender) != sender

    /** The sender name for a notification from [pkg], or null if this app is not read. */
    fun senderFor(pkg: String): String? {
        APPS[pkg]?.let { return it }
        if (pkg in APPS.values) return pkg
        // Store builds sometimes use a different package (e.g. bKash's merchant app): match by name too.
        val p = pkg.lowercase()
        return when {
            "bkash" in p -> "bKash"
            "cellfin" in p -> "CellFin"
            else -> null
        }
    }

    /**
     * One message body from a notification's title and text, like an SMS: the title first (CellFin's is
     * often just "CellFin", which [SmsParser.walletHeader] reads), then the longest text it has.
     */
    fun body(title: String?, text: String?, bigText: String?, lines: List<String> = emptyList()): String? {
        val main = listOf(bigText, text, lines.joinToString("\n").ifBlank { null })
            .firstOrNull { !it.isNullOrBlank() }?.trim()
        val head = title?.trim()?.takeIf { it.isNotEmpty() && (main == null || !main.startsWith(it)) }
        val all = listOfNotNull(head, main).joinToString("\n")
        return all.ifBlank { null }
    }
}
