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

    // Non-sensitive preferences remain in ordinary storage. Credentials are stored separately.
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val securePrefs: SharedPreferences? = createSecurePreferences(context)

    init {
        migrateLegacyPassword()
    }

    private fun createSecurePreferences(context: Context): SharedPreferences? {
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
        } catch (e: Exception) {
            // Never fall back to plaintext storage for passwords.
            Log.e("PreferencesManager", "Encrypted credential storage is unavailable; credentials will not be persisted.", e)
            null
        }
    }

    private fun migrateLegacyPassword() {
        val legacyPassword = prefs.getString("password", null) ?: return
        if (legacyPassword.isNotEmpty()) {
            val migrated = securePrefs?.edit()?.putString("password", legacyPassword)?.commit() == true
            if (!migrated) {
                Log.w("PreferencesManager", "Could not migrate the old password to encrypted storage; user must sign in again.")
            }
        }
        // Remove any password previously written by the old plaintext fallback.
        prefs.edit().remove("password").commit()
    }

    fun save(serverUrl: String, username: String, password: String) {
        val cleanUrl = if (serverUrl.isBlank()) DEFAULT_SERVER_URL else serverUrl.trimEnd('/')
        val cleanUser = if (username.isBlank()) DEFAULT_USERNAME else username.trim()
        prefs.edit()
            .putString("server_url", cleanUrl)
            .putString("username", cleanUser)
            .apply()

        val encrypted = securePrefs
            ?: throw IllegalStateException("Secure credential storage is unavailable. Your password was not saved; please try again after restarting the app.")
        val saved = encrypted.edit().putString("password", password).commit()
        if (!saved) {
            throw IllegalStateException("Your password could not be saved securely. Please try again.")
        }
    }

    fun getServerUrl(): String {
        val saved = prefs.getString("server_url", "")
        return if (saved.isNullOrBlank()) DEFAULT_SERVER_URL else saved
    }

    fun getUsername(): String {
        val saved = prefs.getString("username", "")
        return if (saved.isNullOrBlank()) DEFAULT_USERNAME else saved
    }

    fun getPassword(): String = securePrefs?.getString("password", "") ?: ""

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

    fun getThemeMode(): String = prefs.getString("theme_mode", "dark") ?: "dark"
    fun setThemeMode(mode: String) {
        if (mode in setOf("dark", "light")) prefs.edit().putString("theme_mode", mode).apply()
    }

    fun getAccentPreset(): String = prefs.getString("accent_preset", "violet") ?: "violet"
    fun setAccentPreset(preset: String) {
        prefs.edit().putString("accent_preset", preset).apply()
    }

    fun getLyricsTextSize(): String = prefs.getString("lyrics_text_size", "medium") ?: "medium"
    fun setLyricsTextSize(size: String) {
        if (size in setOf("small", "medium", "large")) {
            prefs.edit().putString("lyrics_text_size", size).apply()
        }
    }

    fun getArtworkTapAction(): String = prefs.getString("artwork_tap_action", "lyrics") ?: "lyrics"
    fun setArtworkTapAction(action: String) {
        if (action in setOf("lyrics", "none")) {
            prefs.edit().putString("artwork_tap_action", action).apply()
        }
    }

    fun getPlayerArtworkStyle(): String = prefs.getString("player_artwork_style", "rounded") ?: "rounded"
    fun setPlayerArtworkStyle(style: String) {
        if (style in setOf("rounded", "square", "circle")) {
            prefs.edit().putString("player_artwork_style", style).apply()
        }
    }

    // Smart Downloads (opt-in)
    fun isSmartDownloadsEnabled(): Boolean = prefs.getBoolean("smart_dl_enabled", false)
    fun setSmartDownloadsEnabled(value: Boolean) = prefs.edit().putBoolean("smart_dl_enabled", value).apply()
    fun getSmartMaxMb(): Int = prefs.getInt("smart_dl_max_mb", 2048)
    fun setSmartMaxMb(value: Int) = prefs.edit().putInt("smart_dl_max_mb", value).apply()
    fun getSmartMaxSongs(): Int = prefs.getInt("smart_dl_max_songs", 200)
    fun setSmartMaxSongs(value: Int) = prefs.edit().putInt("smart_dl_max_songs", value).apply()
    fun getSmartMinPlays(): Int = prefs.getInt("smart_dl_min_plays", 5)
    fun setSmartMinPlays(value: Int) = prefs.edit().putInt("smart_dl_min_plays", value).apply()
    fun isSmartWifiOnly(): Boolean = prefs.getBoolean("smart_dl_wifi_only", true)
    fun setSmartWifiOnly(value: Boolean) = prefs.edit().putBoolean("smart_dl_wifi_only", value).apply()
    fun isSmartRecentEnabled(): Boolean = prefs.getBoolean("smart_dl_recent", true)
    fun setSmartRecentEnabled(value: Boolean) = prefs.edit().putBoolean("smart_dl_recent", value).apply()
    fun isSmartFrequentEnabled(): Boolean = prefs.getBoolean("smart_dl_frequent", true)
    fun setSmartFrequentEnabled(value: Boolean) = prefs.edit().putBoolean("smart_dl_frequent", value).apply()
    fun isSmartCleanupEnabled(): Boolean = prefs.getBoolean("smart_dl_cleanup", true)
    fun setSmartCleanupEnabled(value: Boolean) = prefs.edit().putBoolean("smart_dl_cleanup", value).apply()

    // Temporary caches
    fun isAudioCacheEnabled(): Boolean = prefs.getBoolean("audio_cache_enabled", true)
    fun setAudioCacheEnabled(value: Boolean) = prefs.edit().putBoolean("audio_cache_enabled", value).apply()
    fun getAudioCacheMb(): Int = prefs.getInt("audio_cache_mb", 512)
    fun setAudioCacheMb(value: Int) = prefs.edit().putInt("audio_cache_mb", value).apply()
    fun isAutoCleanupEnabled(): Boolean = prefs.getBoolean("cache_auto_cleanup", true)
    fun setAutoCleanupEnabled(value: Boolean) = prefs.edit().putBoolean("cache_auto_cleanup", value).apply()
    fun getArtworkCacheMb(): Int = prefs.getInt("artwork_cache_mb", 256)
    fun setArtworkCacheMb(value: Int) = prefs.edit().putInt("artwork_cache_mb", value).apply()

    fun getDismissedVersion(): String = prefs.getString("dismissed_update_version", "") ?: ""

    fun setDismissedVersion(version: String) {
        prefs.edit().putString("dismissed_update_version", version).apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
        securePrefs?.edit()?.clear()?.apply()
    }
}
