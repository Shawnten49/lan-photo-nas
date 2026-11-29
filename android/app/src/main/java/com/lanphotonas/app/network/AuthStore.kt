package com.lanphotonas.app.network

import android.content.Context
import org.json.JSONObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AuthUser(
    val id: Long,
    val username: String,
    val displayName: String,
    val isAdmin: Boolean,
)

data class AuthSession(
    val token: String,
    val user: AuthUser,
)

/**
 * Persists the selected family member and JWT. The upload worker reads the
 * current token through the OkHttp interceptor instead of copying it into
 * WorkManager input data, so switching accounts cannot reuse an old bearer.
 */
class AuthStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )
    private val _session = MutableStateFlow(readSession())
    val session: StateFlow<AuthSession?> = _session.asStateFlow()

    val currentToken: String
        get() = _session.value?.token.orEmpty()

    fun save(token: String, user: AuthUser) {
        preferences.edit()
            .putString(KEY_TOKEN, token)
            .putString(KEY_USER, encodeUser(user).toString())
            .apply()
        _session.value = AuthSession(token, user)
    }

    fun clear() {
        preferences.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_USER)
            .apply()
        _session.value = null
    }

    fun authorizedAssetUrl(path: String): String {
        val token = currentToken
        if (token.isBlank()) return path
        val separator = if (path.contains('?')) '&' else '?'
        return "$path${separator}access_token=${java.net.URLEncoder.encode(token, "UTF-8")}"
    }

    private fun readSession(): AuthSession? {
        val token = preferences.getString(KEY_TOKEN, null)
            ?.takeIf { it.isNotBlank() }
            ?: return null
        val rawUser = preferences.getString(KEY_USER, null) ?: return null
        return runCatching {
            val json = JSONObject(rawUser)
            AuthSession(
                token = token,
                user = AuthUser(
                    id = json.getLong("id"),
                    username = json.getString("username"),
                    displayName = json.getString("display_name"),
                    isAdmin = json.optBoolean("is_admin", false),
                ),
            )
        }.getOrNull()
    }

    private fun encodeUser(user: AuthUser): JSONObject = JSONObject()
        .put("id", user.id)
        .put("username", user.username)
        .put("display_name", user.displayName)
        .put("is_admin", user.isAdmin)

    companion object {
        private const val PREFS_NAME = "lanphoto_auth"
        private const val KEY_TOKEN = "access_token"
        private const val KEY_USER = "current_user"
    }
}
