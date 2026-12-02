package com.lanphotonas.app.i18n

import android.content.Context
import androidx.compose.runtime.Immutable
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

enum class AppLanguage(val code: String) {
    ZH("zh"),
    EN("en"),
}

@Immutable
data class AppStrings(
    val language: AppLanguage,
    private val values: Map<String, String>,
) {
    operator fun get(key: String): String = values[key] ?: key

    fun format(key: String, vararg arguments: Pair<String, Any?>): String {
        var result = get(key)
        for ((name, value) in arguments) {
            result = result.replace("{$name}", value?.toString().orEmpty())
        }
        return result
    }
}

class LocalizationManager(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )
    private val catalogs = ConcurrentHashMap<AppLanguage, Map<String, String>>()
    private val _language = MutableStateFlow(readInitialLanguage())
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    init {
        AppLanguage.entries.forEach(::loadCatalog)
    }

    fun setLanguage(language: AppLanguage) {
        preferences.edit().putString(KEY_LANGUAGE, language.code).apply()
        _language.value = language
    }

    fun strings(): AppStrings = stringsFor(_language.value)

    fun stringsFor(language: AppLanguage): AppStrings =
        AppStrings(language, catalogs[language].orEmpty())

    private fun readInitialLanguage(): AppLanguage {
        val stored = preferences.getString(KEY_LANGUAGE, null)
        if (stored == "zh") return AppLanguage.ZH
        if (stored == "en") return AppLanguage.EN
        val systemLanguage = Locale.getDefault().language.lowercase(Locale.ROOT)
        return if (systemLanguage == "zh") AppLanguage.ZH else AppLanguage.EN
    }

    private fun loadCatalog(language: AppLanguage): Map<String, String> {
        return catalogs.computeIfAbsent(language) {
            val text = appContext.assets
                .open("${language.code}.json")
                .bufferedReader(Charsets.UTF_8)
                .use { reader -> reader.readText() }
            val json = JSONObject(text)
            buildMap {
                json.keys().forEach { key ->
                    put(key, json.optString(key))
                }
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "lanphoto_i18n"
        private const val KEY_LANGUAGE = "language"
    }
}

object RuntimeI18n {
    private var manager: LocalizationManager? = null

    fun attach(value: LocalizationManager) {
        manager = value
    }

    fun get(key: String): String = manager?.strings()?.get(key) ?: key

    fun format(key: String, vararg arguments: Pair<String, Any?>): String =
        manager?.strings()?.format(key, *arguments) ?: key

    fun languageTag(): String =
        if (manager?.language?.value == AppLanguage.ZH) "zh-CN" else "en"
}
