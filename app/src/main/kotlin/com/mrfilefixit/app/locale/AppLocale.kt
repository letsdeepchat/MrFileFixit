package com.mrfilefixit.app.locale

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import java.util.Locale

/**
 * The languages the app ships translations for, in picker order. [tag] is a BCP 47 tag; null follows the phone.
 * Must match res/xml/locales_config.xml and localeFilters in app/build.gradle.kts.
 */
enum class AppLanguage(val tag: String?) {
    SYSTEM(null),
    ENGLISH("en"),
    HINDI("hi"),
    TAMIL("ta"),
    TELUGU("te"),
    MALAYALAM("ml"),
    KANNADA("kn"),
    CHINESE_SIMPLIFIED("zh-CN"),
    SPANISH("es"),
    ARABIC("ar"),
    KOREAN("ko"),
    ;

    companion object {
        fun fromTag(tag: String?): AppLanguage {
            if (tag.isNullOrBlank()) return SYSTEM
            val locale = Locale.forLanguageTag(tag)
            return entries.firstOrNull { it.tag == tag } ?: entries.firstOrNull {
                it.tag != null && Locale.forLanguageTag(it.tag).language == locale.language
            } ?: SYSTEM
        }
    }
}

/**
 * The in-app language choice, kept across restarts. Android 13+ stores a per-app language itself (the same setting
 * as the system's "App languages" screen), so that stays the source of truth there. Older phones have no per-app
 * language, so the choice is saved in this app's private preferences and applied to each activity's resources in
 * [wrap]. Right-to-left layout (Arabic) follows the locale automatically because the manifest sets supportsRtl.
 */
object AppLocale {
    private const val PREFS = "app_locale"
    private const val KEY_TAG = "tag"

    fun current(context: Context): AppLanguage =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            AppLanguage.fromTag(if (locales == null || locales.isEmpty) null else locales[0].toLanguageTag())
        } else {
            AppLanguage.fromTag(saved(context))
        }

    /** Saves [language] and shows it: Android 13+ recreates the activity itself; older phones are recreated here. */
    fun apply(activity: Activity, language: AppLanguage) {
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY_TAG, language.tag) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.getSystemService(LocaleManager::class.java)?.applicationLocales =
                language.tag?.let { LocaleList.forLanguageTags(it) } ?: LocaleList.getEmptyLocaleList()
        } else {
            activity.recreate()
        }
    }

    /** For Activity.attachBaseContext: before Android 13, a context whose resources use the saved language. */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = saved(base) ?: return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    private fun saved(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TAG, null)
}
