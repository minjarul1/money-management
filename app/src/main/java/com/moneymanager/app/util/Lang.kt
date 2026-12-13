package com.moneymanager.app.util

import android.content.Context
import android.content.res.Configuration
import com.moneymanager.app.data.Prefs
import java.util.Locale

/**
 * Applies the in-app language (English / বাংলা / follow the phone) and theme (light / dark / follow
 * the phone) to a context. Works on every Android version, no AndroidX needed.
 */
object Lang {
    fun wrap(base: Context): Context {
        val lang = Prefs.lang(base)
        val theme = Prefs.theme(base)
        if (lang.isEmpty() && theme.isEmpty()) return base
        val cfg = Configuration(base.resources.configuration)
        if (lang.isNotEmpty()) cfg.setLocale(Locale.forLanguageTag(lang))
        if (theme.isNotEmpty()) {
            val night = if (theme == "dark") Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            cfg.uiMode = (cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        }
        return base.createConfigurationContext(cfg)
    }
}
