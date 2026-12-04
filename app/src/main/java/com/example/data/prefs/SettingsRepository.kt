package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "deal_radar_settings")

@Serializable
data class AppSettings(
    val checkIntervalMinutes: Int = 60,
    val wifiOnly: Boolean = false,
    val batteryNotLow: Boolean = true,
    val mutedWords: Set<String> = emptySet(),
    val aliExpressMinRating: Double = 4.7,
    val aliExpressMinOrders: Int = 50,
    val customsRatePercent: Double = 5.0,
    val lastBackgroundCheckAt: Long = 0L
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val CHECK_INTERVAL_MINUTES = intPreferencesKey("check_interval_minutes")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val BATTERY_NOT_LOW = booleanPreferencesKey("battery_not_low")
        val MUTED_WORDS = stringSetPreferencesKey("muted_words")
        val ALIEXPRESS_MIN_RATING = doublePreferencesKey("aliexpress_min_rating")
        val ALIEXPRESS_MIN_ORDERS = intPreferencesKey("aliexpress_min_orders")
        val CUSTOMS_RATE_PERCENT = doublePreferencesKey("customs_rate_percent")
        val LAST_BACKGROUND_CHECK_AT = longPreferencesKey("last_background_check_at")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            checkIntervalMinutes = prefs[Keys.CHECK_INTERVAL_MINUTES] ?: 60,
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            batteryNotLow = prefs[Keys.BATTERY_NOT_LOW] ?: true,
            mutedWords = prefs[Keys.MUTED_WORDS] ?: emptySet(),
            aliExpressMinRating = prefs[Keys.ALIEXPRESS_MIN_RATING] ?: 4.7,
            aliExpressMinOrders = prefs[Keys.ALIEXPRESS_MIN_ORDERS] ?: 50,
            customsRatePercent = prefs[Keys.CUSTOMS_RATE_PERCENT] ?: 5.0,
            lastBackgroundCheckAt = prefs[Keys.LAST_BACKGROUND_CHECK_AT] ?: 0L
        )
    }

    suspend fun getSettingsSync(): AppSettings = settingsFlow.first()

    suspend fun setCheckIntervalMinutes(minutes: Int) {
        context.settingsDataStore.edit { it[Keys.CHECK_INTERVAL_MINUTES] = minutes }
    }

    suspend fun setWifiOnly(wifiOnly: Boolean) {
        context.settingsDataStore.edit { it[Keys.WIFI_ONLY] = wifiOnly }
    }

    suspend fun setBatteryNotLow(batteryNotLow: Boolean) {
        context.settingsDataStore.edit { it[Keys.BATTERY_NOT_LOW] = batteryNotLow }
    }

    suspend fun addMutedWord(word: String) {
        val cleaned = word.trim().lowercase()
        if (cleaned.isBlank()) return
        context.settingsDataStore.edit { prefs ->
            val current = prefs[Keys.MUTED_WORDS] ?: emptySet()
            prefs[Keys.MUTED_WORDS] = current + cleaned
        }
    }

    suspend fun removeMutedWord(word: String) {
        context.settingsDataStore.edit { prefs ->
            val current = prefs[Keys.MUTED_WORDS] ?: emptySet()
            prefs[Keys.MUTED_WORDS] = current - word
        }
    }

    suspend fun setAliExpressTrust(minRating: Double, minOrders: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.ALIEXPRESS_MIN_RATING] = minRating.coerceIn(3.0, 5.0)
            prefs[Keys.ALIEXPRESS_MIN_ORDERS] = minOrders.coerceAtLeast(0)
        }
    }

    suspend fun setCustomsRatePercent(percent: Double) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CUSTOMS_RATE_PERCENT] = percent.coerceIn(0.0, 50.0)
        }
    }

    suspend fun updateLastBackgroundCheck(timestampMs: Long) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.LAST_BACKGROUND_CHECK_AT] = timestampMs
        }
    }

    suspend fun restoreFromBackup(settings: AppSettings) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CHECK_INTERVAL_MINUTES] = settings.checkIntervalMinutes
            prefs[Keys.WIFI_ONLY] = settings.wifiOnly
            prefs[Keys.BATTERY_NOT_LOW] = settings.batteryNotLow
            prefs[Keys.MUTED_WORDS] = settings.mutedWords
            prefs[Keys.ALIEXPRESS_MIN_RATING] = settings.aliExpressMinRating
            prefs[Keys.ALIEXPRESS_MIN_ORDERS] = settings.aliExpressMinOrders
            prefs[Keys.CUSTOMS_RATE_PERCENT] = settings.customsRatePercent
        }
    }
}

/**
 * Stores the optional user-provided GEMINI_API_KEY in EncryptedSharedPreferences.
 */
class SecretKeyStore(context: Context) {
    private val prefs by lazy {
        try {
            val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
            EncryptedSharedPreferences.create(
                "deal_radar_secure_prefs",
                masterKeyAlias,
                context.applicationContext,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (_: Throwable) {
            // Fallback for test environments or restored backups with missing keystore key
            context.applicationContext.getSharedPreferences("deal_radar_secure_prefs_fallback", Context.MODE_PRIVATE)
        }
    }

    fun getGeminiApiKey(): String = prefs.getString(KEY_GEMINI, "")?.trim().orEmpty()

    fun setGeminiApiKey(apiKey: String) {
        prefs.edit().putString(KEY_GEMINI, apiKey.trim()).apply()
    }

    fun hasGeminiApiKey(): Boolean = getGeminiApiKey().isNotBlank()

    companion object {
        private const val KEY_GEMINI = "gemini_api_key"
    }
}
