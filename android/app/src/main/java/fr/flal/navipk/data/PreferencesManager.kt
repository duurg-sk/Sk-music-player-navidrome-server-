package fr.flal.navipk.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log

class PreferencesManager(context: Context) {

    companion object {
        const val DEFAULT_SERVER_URL = "https://duurg-sk-navidrome-server.hf.space"
        const val DEFAULT_USERNAME = "shivam"
        private const val PREFS_NAME = "sk_music_player_prefs"
        private const val SECURE_PREFS_NAME = "sk_music_player_secure_prefs"
    }

    private val prefs: SharedPreferences = createPreferences(context)

    private fun createPreferences(context: Context): SharedPreferences {
        return try {
            val masterKeyAlias = androidx.security.crypto.MasterKeys.getOrCreate(
                androidx.security.crypto.MasterKeys.AES256_GCM_SPEC
            )
            androidx.security.crypto.EncryptedSharedPreferences.create(
                SECURE_PREFS_NAME,
                masterKeyAlias,
                context,
                androidx.security.crypto.EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                androidx.security.crypto.EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Throwable) {
            Log.w("PreferencesManager", "Falling back to standard SharedPreferences: ${e.message}")
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    fun save(serverUrl: String, username: String, password: String) {
        val cleanUrl = if (serverUrl.isBlank()) DEFAULT_SERVER_URL else serverUrl.trimEnd('/')
        val cleanUser = if (username.isBlank()) DEFAULT_USERNAME else username.trim()
        prefs.edit()
            .putString("server_url", cleanUrl)
            .putString("username", cleanUser)
            .putString("password", password)
            .apply()
    }

    fun getServerUrl(): String {
        val saved = prefs.getString("server_url", "")
        return if (saved.isNullOrBlank()) DEFAULT_SERVER_URL else saved
    }

    fun getUsername(): String {
        val saved = prefs.getString("username", "")
        return if (saved.isNullOrBlank()) DEFAULT_USERNAME else saved
    }
    fun getPassword(): String = prefs.getString("password", "") ?: ""

    fun isLoggedIn(): Boolean {
        return getServerUrl().isNotBlank() && getUsername().isNotBlank() && getPassword().isNotBlank()
    }

    fun isAutoplayEnabled(): Boolean = prefs.getBoolean("smart_autoplay_enabled", true)
    fun setAutoplayEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("smart_autoplay_enabled", enabled).apply()
    }

    fun isAutoQueueAdditionEnabled(): Boolean = prefs.getBoolean("auto_queue_additions", true)
    fun setAutoQueueAdditionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("auto_queue_additions", enabled).apply()
    }

    fun isSaveToPlaylistEnabled(): Boolean = prefs.getBoolean("save_recommendations_playlist", false)
    fun setSaveToPlaylistEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("save_recommendations_playlist", enabled).apply()
    }


    fun getMaxCacheSizeMb(): Int = prefs.getInt("max_cache_size_mb", 1024)

    fun setMaxCacheSizeMb(sizeMb: Int) {
        prefs.edit().putInt("max_cache_size_mb", sizeMb).apply()
    }

    fun getDismissedVersion(): String = prefs.getString("dismissed_update_version", "") ?: ""

    fun setDismissedVersion(version: String) {
        prefs.edit().putString("dismissed_update_version", version).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }
}
