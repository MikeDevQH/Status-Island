package com.statusisland.app.core.locale

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

object AppLanguage {
    const val SYSTEM = ""
    const val ENGLISH = "en"
    const val SPANISH = "es"

    fun selectedLanguageTag(): String =
        AppCompatDelegate.getApplicationLocales()
            .get(0)
            ?.language
            ?.takeIf(::isSupported)
            .orEmpty()

    fun effectiveLanguageTag(context: Context, selectedTag: String): String {
        if (isSupported(selectedTag)) return selectedTag
        val systemLanguage = context.resources.configuration.locales
            .get(0)
            ?.language
            .orEmpty()
        return systemLanguage.takeIf(::isSupported) ?: ENGLISH
    }

    fun setApplicationLanguage(languageTag: String) {
        require(languageTag == SYSTEM || isSupported(languageTag))
        val locales = if (languageTag == SYSTEM) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(languageTag)
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }

    fun localizedContext(context: Context, languageTag: String): Context {
        require(isSupported(languageTag))
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocales(LocaleList(Locale.forLanguageTag(languageTag)))
        return context.createConfigurationContext(configuration)
    }

    private fun isSupported(languageTag: String): Boolean =
        languageTag == ENGLISH || languageTag == SPANISH
}
