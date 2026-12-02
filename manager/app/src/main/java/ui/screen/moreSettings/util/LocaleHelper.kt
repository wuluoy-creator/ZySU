package ui.screen.moreSettings.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.util.*

object LocaleHelper {

    /**
     * Check if should use system language settings (Android 13+)
     */
    val useSystemLanguageSettings: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /**
     * Launch system app locale settings (Android 13+)
     */
    fun launchSystemLanguageSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val intent = Intent(Settings.ACTION_APP_LOCALE_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                // Fallback to app language settings if system settings not available
            }
        }
    }

    /**
     * Apply saved language setting to context (for Android < 13)
     */
    fun applyLanguage(context: Context): Context {
        // On Android 13+, language is handled by system
        if (useSystemLanguageSettings) {
            return context
        }

        val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val localeTag = prefs.getString("app_locale", "system") ?: "system"

        return if (localeTag == "system") {
            context
        } else {
            val locale = parseLocaleTag(localeTag)
            val configuration = Configuration()
            configuration.setLocale(locale)
            configuration.setLayoutDirection(locale)
            context.createConfigurationContext(configuration)
        }
    }

    /**
     * Parse locale tag to Locale object
     */
    private fun parseLocaleTag(tag: String): Locale {
        return try {
            if (tag.contains("_")) {
                val parts = tag.split("_")
                Locale.Builder()
                    .setLanguage(parts[0])
                    .setRegion(parts.getOrNull(1) ?: "")
                    .build()
            } else {
                Locale.Builder()
                    .setLanguage(tag)
                    .build()
            }
        } catch (_: Exception) {
            Locale.getDefault()
        }
    }

    /**
     * Restart activity to apply language change (Android < 13)
     */
    fun restartActivity(context: Context) {
        if (context is Activity && !useSystemLanguageSettings) {
            context.recreate()
        }
    }

    /**
     * Get current app locale
     */
    fun getCurrentAppLocale(context: Context): Locale? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+ - get from system app locale settings
            try {
                val localeManager = context.getSystemService(Context.LOCALE_SERVICE) as? android.app.LocaleManager
                val locales = localeManager?.applicationLocales
                if (locales != null && !locales.isEmpty) {
                    locales.get(0)
                } else {
                    null // System default
                }
            } catch (_: Exception) {
                null // System default
            }
        } else {
            // Android < 13 - get from SharedPreferences
            val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            val localeTag = prefs.getString("app_locale", "system") ?: "system"
            if (localeTag == "system") {
                null // System default
            } else {
                parseLocaleTag(localeTag)
            }
        }
    }

    /** Android 12 does not expose the generated per-app language selector. */
    fun supportedAppLocales(): List<Locale> = listOf(
            "ar", "az", "bn", "bn-BD", "bs", "da", "de", "en", "es", "et",
            "fa", "fil", "fr", "gl", "hi", "hr", "hu", "in", "it", "iw",
            "ja", "kn", "ko", "lt", "lv", "mr", "ms", "nl", "pl", "pt",
            "pt-BR", "ro", "ru", "sl", "sr", "te", "th", "tr", "uk", "vi",
            "zh-CN", "zh-HK", "zh-TW",
        ).map(Locale::forLanguageTag).sortedBy { it.getDisplayName(it) }
}
