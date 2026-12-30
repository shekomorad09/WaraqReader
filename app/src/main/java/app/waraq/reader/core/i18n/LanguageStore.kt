package app.waraq.reader.core.i18n

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * Persisted UI language. Arabic (RTL) is the default on first launch,
 * regardless of the device language; the settings switcher changes and
 * saves the choice, and [wrap] applies it to every activity context.
 */
object LanguageStore {

    const val ARABIC = "ar"
    const val ENGLISH = "en"

    private const val PREFS = "waraq_language"
    private const val KEY = "language"
    private const val KEY_APPEARANCE = "appearance"

    fun language(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, ARABIC) ?: ARABIC

    fun setLanguage(context: Context, language: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, language).apply()
    }

    /** "system", "light" or "dark" — persisted appearance choice. */
    fun appearance(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_APPEARANCE, "system") ?: "system"

    fun setAppearance(context: Context, appearance: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_APPEARANCE, appearance).apply()
    }

    fun wrap(base: Context): Context {
        val locale = Locale(language(base))
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
