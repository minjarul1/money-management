package com.moneymanager.app.util

import android.content.Context
import android.content.res.Configuration
import com.moneymanager.app.data.Prefs
import java.util.Locale

/** In-app language (English / বাংলা / follow the phone), works on every Android version. */
object Lang {
    fun wrap(base: Context): Context {
        val lang = Prefs.lang(base)
        if (lang.isEmpty()) return base
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(Locale.forLanguageTag(lang))
        return base.createConfigurationContext(cfg)
    }
}
