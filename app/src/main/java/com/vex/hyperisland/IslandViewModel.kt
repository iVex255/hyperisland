package com.vex.hyperisland

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Bridges [IslandPreferences] to the Compose settings dashboard. */
class IslandViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = IslandPreferences(application)

    val settings: StateFlow<IslandSettings> = preferences.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = IslandSettings()
    )

    fun setYOffset(value: Int) = launch { preferences.setYOffset(value) }

    fun setXOffset(value: Int) = launch { preferences.setXOffset(value) }

    fun setPillWidth(value: Int) = launch { preferences.setPillWidth(value) }

    fun setPillHeight(value: Int) = launch { preferences.setPillHeight(value) }

    fun setMediaEnabled(enabled: Boolean) = launch { preferences.setMediaEnabled(enabled) }

    fun setChargingEnabled(enabled: Boolean) = launch { preferences.setChargingEnabled(enabled) }

    fun setNotificationsEnabled(enabled: Boolean) =
        launch { preferences.setNotificationsEnabled(enabled) }

    fun setAutoExpand(enabled: Boolean) = launch { preferences.setAutoExpand(enabled) }

    fun resetToDefaults() = launch { preferences.resetToDefaults() }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
