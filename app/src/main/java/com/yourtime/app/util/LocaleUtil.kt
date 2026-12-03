package com.yourtime.app.util

import android.content.Context
import android.content.res.Configuration
import com.yourtime.app.data.Repo
import java.util.Locale

object LocaleUtil {
    val languages = listOf("en" to "English", "hi" to "हिन्दी")

    /** Context whose resources follow the language chosen in Settings. */
    fun wrap(base: Context): Context {
        val loc = Locale.forLanguageTag(Repo.data.value.settings.lang)
        Locale.setDefault(loc)
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(loc)
        return base.createConfigurationContext(cfg)
    }
}
