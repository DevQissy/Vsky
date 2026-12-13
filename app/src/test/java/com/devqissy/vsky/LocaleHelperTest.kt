package com.devqissy.vsky

import com.devqissy.vsky.model.AppLanguage
import com.devqissy.vsky.util.LocaleHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class LocaleHelperTest {

    @Test
    fun usesSystemLanguageWhenNoSettingSaved() {
        assertEquals(AppLanguage.PERSIAN, LocaleHelper.resolveEffectiveLanguage(null, "fa"))
        assertEquals(AppLanguage.PERSIAN, LocaleHelper.resolveEffectiveLanguage(null, "fa-IR"))
        assertEquals(AppLanguage.SPANISH, LocaleHelper.resolveEffectiveLanguage(null, "es-MX"))
        assertEquals(AppLanguage.CHINESE_SIMPLIFIED, LocaleHelper.resolveEffectiveLanguage(null, "zh-Hans-CN"))
        assertEquals(AppLanguage.HINDI, LocaleHelper.resolveEffectiveLanguage(null, "hi-IN"))
        assertEquals(AppLanguage.ARABIC, LocaleHelper.resolveEffectiveLanguage(null, "ar-SA"))
        assertEquals(AppLanguage.RUSSIAN, LocaleHelper.resolveEffectiveLanguage(null, "ru-RU"))
        assertEquals(AppLanguage.ENGLISH, LocaleHelper.resolveEffectiveLanguage(null, "en"))
        assertEquals(AppLanguage.ENGLISH, LocaleHelper.resolveEffectiveLanguage(null, "de-DE"))
        assertEquals(AppLanguage.ENGLISH, LocaleHelper.resolveEffectiveLanguage("", null))
    }

    @Test
    fun userSelectedSettingOverridesSystemLanguage() {
        assertEquals(AppLanguage.ENGLISH, LocaleHelper.resolveEffectiveLanguage("en", "fa"))
        assertEquals(AppLanguage.PERSIAN, LocaleHelper.resolveEffectiveLanguage("fa", "en"))
        assertEquals(AppLanguage.SPANISH, LocaleHelper.resolveEffectiveLanguage("es", "ru"))
        assertEquals(AppLanguage.CHINESE_SIMPLIFIED, LocaleHelper.resolveEffectiveLanguage("zh-CN", "en"))
        assertEquals(AppLanguage.HINDI, LocaleHelper.resolveEffectiveLanguage("hi", "ar"))
        assertEquals(AppLanguage.ARABIC, LocaleHelper.resolveEffectiveLanguage("ar", "es"))
        assertEquals(AppLanguage.RUSSIAN, LocaleHelper.resolveEffectiveLanguage("ru", "zh-CN"))
    }
}
