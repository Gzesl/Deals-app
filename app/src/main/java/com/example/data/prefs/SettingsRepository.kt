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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import com.example.domain.engine.InterestCategory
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
    val lastBackgroundCheckAt: Long = 0L,
    /** Background bundle hunting interval; 2h balances freshness with battery and store rate limits. */
    val bundleIntervalHours: Int = DEFAULT_BUNDLE_INTERVAL_HOURS,
    val bundleNotifications: Boolean = true,
    /** Interest areas the automatic hunter covers (InterestCategory names); all by default. */
    val interestCategories: Set<String> = DEFAULT_INTEREST_CATEGORIES,
    /** The user's own discovery queries ("اهتماماتي"), e.g. "Steam Deck OLED" or "Pimoroni". */
    val customInterests: Set<String> = emptySet()
)

const val DEFAULT_BUNDLE_INTERVAL_HOURS = 2
val DEFAULT_INTEREST_CATEGORIES: Set<String> = InterestCategory.entries.map { it.name }.toSet()

/** The interest areas of the first release that had them (before VR got its own area). */
private val LEGACY_INTEREST_CATEGORIES = setOf("PC_HARDWARE", "CONSOLES", "MAKER", "MONITORS_PERIPHERALS", "PRINTERS_3D")
val BUNDLE_INTERVAL_OPTIONS_HOURS = listOf(1, 2, 3, 6)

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
        val BUNDLE_INTERVAL_HOURS = intPreferencesKey("bundle_interval_hours")
        val BUNDLE_NOTIFICATIONS = booleanPreferencesKey("bundle_notifications")
        val INTEREST_CATEGORIES = stringSetPreferencesKey("interest_categories")
        val CUSTOM_INTERESTS = stringSetPreferencesKey("custom_interests")
        /** Interest areas the user has already seen; areas added in later versions start enabled. */
        val KNOWN_INTEREST_CATEGORIES = stringSetPreferencesKey("known_interest_categories")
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
            lastBackgroundCheckAt = prefs[Keys.LAST_BACKGROUND_CHECK_AT] ?: 0L,
            bundleIntervalHours = prefs[Keys.BUNDLE_INTERVAL_HOURS] ?: DEFAULT_BUNDLE_INTERVAL_HOURS,
            bundleNotifications = prefs[Keys.BUNDLE_NOTIFICATIONS] ?: true,
            interestCategories = prefs[Keys.INTEREST_CATEGORIES]?.let { stored ->
                val known = prefs[Keys.KNOWN_INTEREST_CATEGORIES] ?: LEGACY_INTEREST_CATEGORIES
                (stored + (DEFAULT_INTEREST_CATEGORIES - known)).intersect(DEFAULT_INTEREST_CATEGORIES)
            } ?: DEFAULT_INTEREST_CATEGORIES,
            customInterests = prefs[Keys.CUSTOM_INTERESTS] ?: emptySet()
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

    suspend fun setBundleIntervalHours(hours: Int) {
        context.settingsDataStore.edit { it[Keys.BUNDLE_INTERVAL_HOURS] = hours.coerceIn(1, 24) }
    }

    suspend fun setBundleNotifications(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.BUNDLE_NOTIFICATIONS] = enabled }
    }

    suspend fun setInterestCategoryEnabled(name: String, enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            val known = prefs[Keys.KNOWN_INTEREST_CATEGORIES] ?: LEGACY_INTEREST_CATEGORIES
            val current = prefs[Keys.INTEREST_CATEGORIES]
                ?.let { (it + (DEFAULT_INTEREST_CATEGORIES - known)).intersect(DEFAULT_INTEREST_CATEGORIES) }
                ?: DEFAULT_INTEREST_CATEGORIES
            val next = if (enabled) current + name else current - name
            // At least one area must stay on, otherwise the hunter would have nothing to look for
            if (next.isNotEmpty()) {
                prefs[Keys.INTEREST_CATEGORIES] = next
                prefs[Keys.KNOWN_INTEREST_CATEGORIES] = DEFAULT_INTEREST_CATEGORIES
            }
        }
    }

    suspend fun addCustomInterest(query: String) {
        val cleaned = query.trim().replace(Regex("""\s+"""), " ").take(60)
        if (cleaned.length < 2) return
        context.settingsDataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_INTERESTS] ?: emptySet()
            if (current.none { it.equals(cleaned, ignoreCase = true) } && current.size < 20) {
                prefs[Keys.CUSTOM_INTERESTS] = current + cleaned
            }
        }
    }

    suspend fun removeCustomInterest(query: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.CUSTOM_INTERESTS] = (prefs[Keys.CUSTOM_INTERESTS] ?: emptySet()) - query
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
            prefs[Keys.BUNDLE_INTERVAL_HOURS] = settings.bundleIntervalHours
            prefs[Keys.BUNDLE_NOTIFICATIONS] = settings.bundleNotifications
            prefs[Keys.INTEREST_CATEGORIES] = settings.interestCategories.ifEmpty { DEFAULT_INTEREST_CATEGORIES }
            prefs[Keys.KNOWN_INTEREST_CATEGORIES] = DEFAULT_INTEREST_CATEGORIES
            prefs[Keys.CUSTOM_INTERESTS] = settings.customInterests
        }
    }
}
