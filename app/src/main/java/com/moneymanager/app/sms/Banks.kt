package com.moneymanager.app.sms

/**
 * Banks and mobile wallets in Bangladesh, with the SMS sender IDs they are known or likely to use.
 * Pure Kotlin (unit-tested in SmsParserTest). Sender IDs differ between banks and change over time:
 * anything not here can be added in the app (Find bank SMS / Senders I track).
 *
 * Matching works on the sender upper-cased with only letters and digits kept. Short keys (4 letters
 * or fewer, like "EBL") must be the whole sender or its start, so they don't match inside other words;
 * longer keys may appear anywhere. The longest matching key wins ("FSIBL" beats "SIBL").
 */
/** [owner] = the bank behind a wallet (CellFin is Islami Bank's), used to name a tracked bank number. */
data class Bank(val name: String, val keys: List<String>, val wallet: Boolean = false, val owner: String? = null)

object Banks {

    val ALL: List<Bank> = listOf(
        // Mobile wallets and app banks
        Bank("bKash", listOf("BKASH"), wallet = true),
        Bank("Nagad", listOf("NAGAD"), wallet = true),
        Bank("Rocket", listOf("ROCKET", "16216"), wallet = true, owner = "Dutch-Bangla Bank"),
        Bank("Upay", listOf("UPAY"), wallet = true, owner = "United Commercial Bank"),
        Bank("CellFin", listOf("CELLFIN"), wallet = true, owner = "Islami Bank Bangladesh"),
        Bank("mCash", listOf("MCASH"), wallet = true, owner = "Islami Bank Bangladesh"),
        Bank("Tap", listOf("TAPWALLET", "TRUSTAXIATA"), wallet = true, owner = "Trust Bank"),
        Bank("OK Wallet", listOf("OKWALLET"), wallet = true, owner = "One Bank"),
        Bank("SureCash", listOf("SURECASH"), wallet = true),
        Bank("Meghna Pay", listOf("MEGHNAPAY"), wallet = true, owner = "Meghna Bank"),
        // State-owned banks
        Bank("Sonali Bank", listOf("SONALI")),
        Bank("Janata Bank", listOf("JANATA")),
        Bank("Agrani Bank", listOf("AGRANI")),
        Bank("Rupali Bank", listOf("RUPALI")),
        Bank("BASIC Bank", listOf("BASICBANK")),
        Bank("Bangladesh Krishi Bank", listOf("BKB", "KRISHIBANK")),
        Bank("Rajshahi Krishi Unnayan Bank", listOf("RAKUB")),
        Bank("Bangladesh Development Bank", listOf("BDBL")),
        Bank("Probashi Kallyan Bank", listOf("PROBASHI")),
        // Islamic banks
        Bank("Islami Bank Bangladesh", listOf("IBBL", "ISLAMIBANK", "ISLAMIBANKBD")),
        Bank("Al-Arafah Islami Bank", listOf("AIBL", "ALARAFAH")),
        Bank("Shahjalal Islami Bank", listOf("SJIBL", "SHAHJALAL")),
        Bank("Social Islami Bank", listOf("SIBL", "SOCIALISLAMI")),
        Bank("First Security Islami Bank", listOf("FSIBL", "FIRSTSECURITY")),
        Bank("EXIM Bank", listOf("EXIM")),
        Bank("Union Bank", listOf("UNIONBANK")),
        Bank("Global Islami Bank", listOf("GIB", "GLOBALISLAMI")),
        Bank("Standard Bank", listOf("STANDARDBANK")),
        Bank("ICB Islamic Bank", listOf("ICBIBL")),
        // Private commercial banks
        Bank("Dutch-Bangla Bank", listOf("DBBL", "DUTCHBANGLA", "NEXUSPAY")),
        Bank("BRAC Bank", listOf("BRACBANK", "BRAC")),
        Bank("Eastern Bank", listOf("EBL", "EBLBANK")),
        Bank("City Bank", listOf("CITYBANK", "CITYTOUCH")),
        Bank("Mutual Trust Bank", listOf("MTB", "MTBBANK")),
        Bank("United Commercial Bank", listOf("UCB", "UCBBANK")),
        Bank("Prime Bank", listOf("PRIMEBANK")),
        Bank("Pubali Bank", listOf("PUBALI")),
        Bank("Uttara Bank", listOf("UTTARA")),
        Bank("Dhaka Bank", listOf("DHAKABANK")),
        Bank("Bank Asia", listOf("BANKASIA")),
        Bank("AB Bank", listOf("ABBANK")),
        Bank("One Bank", listOf("ONEBANK")),
        Bank("Southeast Bank", listOf("SEBL", "SOUTHEAST")),
        Bank("Jamuna Bank", listOf("JAMUNA")),
        Bank("Trust Bank", listOf("TRUSTBANK", "TBLMOBILE")),
        Bank("Mercantile Bank", listOf("MERCANTILE")),
        Bank("NCC Bank", listOf("NCCBANK", "NCCBL")),
        Bank("National Bank", listOf("NATIONALBANK")),
        Bank("IFIC Bank", listOf("IFIC")),
        Bank("Premier Bank", listOf("PREMIERBANK")),
        Bank("Standard Chartered", listOf("SCB", "STANCHART", "STANDARDCHARTERED")),
        Bank("HSBC", listOf("HSBC")),
        Bank("Community Bank", listOf("COMMUNITY")),
        Bank("Midland Bank", listOf("MIDLAND")),
        Bank("Modhumoti Bank", listOf("MODHUMOTI")),
        Bank("Meghna Bank", listOf("MEGHNABANK")),
        Bank("NRBC Bank", listOf("NRBC")),
        Bank("NRB Bank", listOf("NRBBANK")),
        Bank("SBAC Bank", listOf("SBAC")),
        Bank("Padma Bank", listOf("PADMA")),
        Bank("Bengal Commercial Bank", listOf("BENGALBANK")),
        Bank("Citizens Bank", listOf("CITIZENSBANK")),
        Bank("Bank Alfalah", listOf("ALFALAH")),
        Bank("Woori Bank", listOf("WOORI")),
        Bank("Habib Bank", listOf("HABIBBANK")),
        // Finance companies with deposit accounts and cards
        Bank("LankaBangla Finance", listOf("LANKABANGLA")),
        Bank("IDLC Finance", listOf("IDLC")),
    )

    /** Comparison key: letters and digits, upper case; phone numbers as 01XXXXXXXXX (with or without +880). */
    fun key(sender: String): String {
        if (isMobileNumber(sender)) return sender.filter { it.isDigit() }.takeLast(11)
        return sender.uppercase().filter { it.isLetterOrDigit() }
    }

    /** A bank named in the message text ("... Islami Bank Help: ..."), longest name first. */
    fun findInText(body: String): Bank? {
        val text = body.lowercase()
        return ALL.flatMap { b -> listOf(b.name, b.name.removeSuffix(" Bangladesh")).map { it.lowercase() to b } }
            .filter { (n, _) -> n.length >= 5 && n in text }
            .maxByOrNull { it.first.length }?.second
    }

    /** The bank a message from an ordinary number says it is from (a wallet counts as its bank). */
    fun bankNameInText(body: String): String? = findInText(body)?.let { it.owner ?: it.name }

    /** Words found in phone-company and shop messages (data packs, recharges, subscriptions). */
    private val TELCO = listOf("GP", "GRAMEENPHONE", "MYGP", "ROBI", "AIRTEL", "BANGLALINK", "TELETALK", "CIRKLE",
        "TELECHARGE", "BONGO", "SKITTO", "TOFFEE")

    fun isTelco(sender: String): Boolean {
        val s = key(sender)
        return TELCO.any { s == it || (it.length > 4 && s.startsWith(it)) }
    }

    /** The bank or wallet a sender ID belongs to, or null. */
    fun find(sender: String): Bank? {
        val s = key(sender)
        if (s.isEmpty()) return null
        var best: Bank? = null
        var bestLen = 0
        for (b in ALL) for (k in b.keys) {
            val hit = if (k.length <= 4) s == k || s.startsWith(k) else k in s
            if (hit && k.length > bestLen) { best = b; bestLen = k.length }
        }
        return best
    }

    /** "01711000000", "+8801711000000": an ordinary mobile number (anyone can send from one). */
    fun isMobileNumber(sender: String): Boolean {
        val d = sender.filter { it.isDigit() }
        return (d.length == 11 && d.startsWith("01")) || (d.length == 13 && d.startsWith("8801"))
    }
}
