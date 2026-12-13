package com.devqissy.vsky.util

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.ui.text.font.FontFamily
import com.devqissy.vsky.model.AppLanguage
import com.devqissy.vsky.ui.theme.VazirmatnFontFamily
import java.util.Locale

object LocaleHelper {
    private const val PREFS_NAME = "vsky_prefs"
    private const val KEY_LANGUAGE = "app_language"

    fun getSavedLanguage(context: Context): AppLanguage {
        val savedCode = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, null)
        return resolveEffectiveLanguage(savedCode, getSystemLanguageCode())
    }

    internal fun resolveEffectiveLanguage(savedCode: String?, systemLanguageCode: String?): AppLanguage {
        if (!savedCode.isNullOrBlank()) {
            return AppLanguage.fromCode(savedCode)
        }
        return AppLanguage.fromCode(systemLanguageCode)
    }

    private fun getSystemLanguageCode(): String? = runCatching {
        val locale = Resources.getSystem().configuration.locales[0] ?: return@runCatching null
        locale.toLanguageTag().ifBlank { locale.language }
    }.getOrNull()

    fun saveLanguage(context: Context, language: AppLanguage) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, language.code)
            .commit()
    }

    fun applyLocale(base: Context, language: AppLanguage = getSavedLanguage(base)): Context {
        val locale = Locale.forLanguageTag(language.code)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        // Keep UI layout direction fixed LTR so switching languages never flips the layout
        config.setLayoutDirection(Locale.ENGLISH)
        return base.createConfigurationContext(config)
    }

    fun uiLabelFont(langCode: String?): FontFamily = when (langCode?.lowercase(Locale.US)) {
        "fa", "ar" -> VazirmatnFontFamily
        "zh", "hi" -> FontFamily.Default
        else -> FontFamily.Monospace
    }

    fun usesCompactLetterSpacing(langCode: String?): Boolean =
        langCode?.lowercase(Locale.US) in setOf("fa", "ar", "zh", "hi")
}
