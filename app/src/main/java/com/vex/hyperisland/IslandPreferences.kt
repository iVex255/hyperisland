package com.vex.hyperisland

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Persisted configuration for the HyperIsland floating overlay.
 *
 * All values live in a single Preferences DataStore instance so that the
 * settings screen and (later) the overlay service read and write the same store.
 */
private val Context.hyperIslandDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "hyperisland_preferences"
)

/** Immutable snapshot of every user-configurable island setting. */
data class IslandSettings(
    val yOffset: Int = DEFAULT_Y_OFFSET,
    val xOffset: Int = DEFAULT_X_OFFSET,
    val pillWidth: Int = DEFAULT_PILL_WIDTH,
    val pillHeight: Int = DEFAULT_PILL_HEIGHT,
    val mediaEnabled: Boolean = DEFAULT_MEDIA_ENABLED,
    val chargingEnabled: Boolean = DEFAULT_CHARGING_ENABLED,
    val notificationsEnabled: Boolean = DEFAULT_NOTIFICATIONS_ENABLED,
    val autoExpand: Boolean = DEFAULT_AUTO_EXPAND,
) {
    companion object {
        const val DEFAULT_Y_OFFSET = 12
        const val DEFAULT_X_OFFSET = 0
        const val DEFAULT_PILL_WIDTH = 140
        const val DEFAULT_PILL_HEIGHT = 36
        const val DEFAULT_MEDIA_ENABLED = true
        const val DEFAULT_CHARGING_ENABLED = true
        const val DEFAULT_NOTIFICATIONS_ENABLED = true
        const val DEFAULT_AUTO_EXPAND = true

        // Slider bounds (in dp) used by the settings screen.
        const val Y_OFFSET_MIN = 0
        const val Y_OFFSET_MAX = 300
        const val X_OFFSET_MIN = -200
        const val X_OFFSET_MAX = 200
        const val PILL_WIDTH_MIN = 80
        const val PILL_WIDTH_MAX = 320
        const val PILL_HEIGHT_MIN = 24
        const val PILL_HEIGHT_MAX = 80
    }
}

class IslandPreferences(private val context: Context) {

    private object Keys {
        val Y_OFFSET = floatPreferencesKey("y_offset")
        val X_OFFSET = floatPreferencesKey("x_offset")
        val PILL_WIDTH = floatPreferencesKey("pill_width")
        val PILL_HEIGHT = floatPreferencesKey("pill_height")
        val MEDIA_ENABLED = booleanPreferencesKey("media_enabled")
        val CHARGING_ENABLED = booleanPreferencesKey("charging_enabled")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val AUTO_EXPAND = booleanPreferencesKey("auto_expand")
    }

    /** Live stream of the current settings; emits the defaults until first write. */
    val settings: Flow<IslandSettings> = context.hyperIslandDataStore.data.map { prefs ->
        IslandSettings(
            yOffset = prefs[Keys.Y_OFFSET]?.toInt() ?: IslandSettings.DEFAULT_Y_OFFSET,
            xOffset = prefs[Keys.X_OFFSET]?.toInt() ?: IslandSettings.DEFAULT_X_OFFSET,
            pillWidth = prefs[Keys.PILL_WIDTH]?.toInt() ?: IslandSettings.DEFAULT_PILL_WIDTH,
            pillHeight = prefs[Keys.PILL_HEIGHT]?.toInt() ?: IslandSettings.DEFAULT_PILL_HEIGHT,
            mediaEnabled = prefs[Keys.MEDIA_ENABLED] ?: IslandSettings.DEFAULT_MEDIA_ENABLED,
            chargingEnabled = prefs[Keys.CHARGING_ENABLED] ?: IslandSettings.DEFAULT_CHARGING_ENABLED,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED]
                ?: IslandSettings.DEFAULT_NOTIFICATIONS_ENABLED,
            autoExpand = prefs[Keys.AUTO_EXPAND] ?: IslandSettings.DEFAULT_AUTO_EXPAND,
        )
    }

    suspend fun setYOffset(value: Int) = putFloat(Keys.Y_OFFSET, value)

    suspend fun setXOffset(value: Int) = putFloat(Keys.X_OFFSET, value)

    suspend fun setPillWidth(value: Int) = putFloat(Keys.PILL_WIDTH, value)

    suspend fun setPillHeight(value: Int) = putFloat(Keys.PILL_HEIGHT, value)

    suspend fun setMediaEnabled(enabled: Boolean) {
        context.hyperIslandDataStore.edit { it[Keys.MEDIA_ENABLED] = enabled }
    }

    suspend fun setChargingEnabled(enabled: Boolean) {
        context.hyperIslandDataStore.edit { it[Keys.CHARGING_ENABLED] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.hyperIslandDataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setAutoExpand(enabled: Boolean) {
        context.hyperIslandDataStore.edit { it[Keys.AUTO_EXPAND] = enabled }
    }

    /** Restores every value back to its default. */
    suspend fun resetToDefaults() {
        context.hyperIslandDataStore.edit { prefs ->
            prefs[Keys.Y_OFFSET] = IslandSettings.DEFAULT_Y_OFFSET.toFloat()
            prefs[Keys.X_OFFSET] = IslandSettings.DEFAULT_X_OFFSET.toFloat()
            prefs[Keys.PILL_WIDTH] = IslandSettings.DEFAULT_PILL_WIDTH.toFloat()
            prefs[Keys.PILL_HEIGHT] = IslandSettings.DEFAULT_PILL_HEIGHT.toFloat()
            prefs[Keys.MEDIA_ENABLED] = IslandSettings.DEFAULT_MEDIA_ENABLED
            prefs[Keys.CHARGING_ENABLED] = IslandSettings.DEFAULT_CHARGING_ENABLED
            prefs[Keys.NOTIFICATIONS_ENABLED] = IslandSettings.DEFAULT_NOTIFICATIONS_ENABLED
            prefs[Keys.AUTO_EXPAND] = IslandSettings.DEFAULT_AUTO_EXPAND
        }
    }

    private suspend fun putFloat(key: Preferences.Key<Float>, value: Int) {
        context.hyperIslandDataStore.edit { it[key] = value.toFloat() }
    }
}
