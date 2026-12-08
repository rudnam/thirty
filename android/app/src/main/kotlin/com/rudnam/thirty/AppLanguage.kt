package com.rudnam.thirty

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import java.util.Locale

/** Which language the app speaks: follow the phone, English, or Japanese. */
enum class AppLanguage(val tag: String?) {
    System(null),
    English("en"),
    Japanese("ja"),
    ;

    companion object {
        fun fromTag(tag: String?): AppLanguage = when {
            tag == null -> System
            tag.startsWith("ja", ignoreCase = true) -> Japanese
            tag.startsWith("en", ignoreCase = true) -> English
            else -> System
        }
    }
}

private const val PREFS = "thirty_locale"
private const val KEY_TAG = "tag"

fun currentAppLanguage(context: Context): AppLanguage {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
        val first = if (locales == null || locales.isEmpty) null else locales[0]?.toLanguageTag()
        return AppLanguage.fromTag(first)
    }
    val tag = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TAG, null)
    return AppLanguage.fromTag(tag)
}

fun setAppLanguage(activity: Activity, language: AppLanguage) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val list = language.tag?.let { LocaleList.forLanguageTags(it) } ?: LocaleList.getEmptyLocaleList()
        activity.getSystemService(LocaleManager::class.java)?.applicationLocales = list
        return
    }
    activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
        if (language.tag == null) remove(KEY_TAG) else putString(KEY_TAG, language.tag)
    }
    activity.recreate()
}

fun wrapLocaleContext(base: Context): Context {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
    val tag = base.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TAG, null) ?: return base
    val locale = Locale.forLanguageTag(tag)
    Locale.setDefault(locale)
    val config = Configuration(base.resources.configuration)
    config.setLocale(locale)
    return base.createConfigurationContext(config)
}
