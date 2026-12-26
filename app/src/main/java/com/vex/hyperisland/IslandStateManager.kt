package com.vex.hyperisland

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-wide single source of truth for what the island should display.
 *
 * The accessibility service, the charging receiver and the dashboard's
 * "Test Island" button all push events in here; the overlay renderer is the
 * only consumer, and it observes [state] as a [StateFlow].
 */
object IslandStateManager {

    /** How long an automatically expanded island stays open before collapsing. */
    const val AUTO_COLLAPSE_MS = 5_000L

    private val _state = MutableStateFlow(IslandState.Hidden)

    /** Snapshot stream every consumer (overlay renderer) observes. */
    val state: StateFlow<IslandState> = _state.asStateFlow()

    private var lastBatteryPercent: Int = -1
    private var lastCharging: Boolean = false

    // ---------------------------------------------------------------- queries

    /** Latest state, for non-reactive readers such as the window builder. */
    val current: IslandState get() = _state.value

    // ---------------------------------------------------------------- mutations

    /** Attaches the window and shows the resting pill. */
    fun showCompact() {
        _state.update { it.copy(size = IslandSize.Compact) }
    }

    /** Removes the window entirely. */
    fun hide() {
        _state.value = IslandState.Hidden
    }

    /** Expands the island, optionally switching to a new activity. */
    fun expand(
        activity: IslandActivity? = null,
        title: String? = null,
        subtitle: String? = null,
    ) {
        _state.update { current ->
            current.copy(
                size = IslandSize.Expanded,
                activity = activity ?: current.activity,
                title = title ?: current.title,
                subtitle = subtitle ?: current.subtitle,
            )
        }
    }

    /** Collapses back to the resting pill, clearing transient activity content. */
    fun collapse() {
        _state.update { current ->
            if (!current.isVisible) {
                IslandState.Hidden
            } else if (current.isCharging) {
                // Charging always wins: the pill keeps its green battery readout.
                current.copy(
                    size = IslandSize.Compact,
                    activity = IslandActivity.Charging,
                    title = "Charging",
                    subtitle = null,
                )
            } else {
                current.copy(
                    size = IslandSize.Compact,
                    activity = IslandActivity.Idle,
                    title = null,
                    subtitle = null,
                )
            }
        }
    }

    /** Toggles between expanded and collapsed — used by the tap gesture. */
    fun toggleExpanded() {
        if (_state.value.size == IslandSize.Expanded) collapse() else expand()
    }

    /**
     * The "Test Island" button: attaches the window if needed and shows an
     * expanded preview that auto-collapses after [AUTO_COLLAPSE_MS].
     *
     * @return always true — the caller decides whether the service is enabled.
     */
    fun runTestEvent(): Boolean {
        _state.value = IslandState(
            size = IslandSize.Expanded,
            activity = IslandActivity.Test,
            batteryPercent = _state.value.batteryPercent,
            isCharging = _state.value.isCharging,
            title = "Test Island",
            subtitle = "HyperOS 4 soft glass · live preview",
        )
        return true
    }

    // ------------------------------------------------------------------ events

    /**
     * Handles a battery/power broadcast payload.
     *
     * @param percent 0..100 battery level.
     * @param charging whether the device is plugged in / charging.
     * @param expanded whether this event should auto-expand the island.
     */
    fun onBatteryEvent(percent: Int, charging: Boolean, expanded: Boolean = false) {
        val transitionedToCharging = charging && !lastCharging
        val changed = percent != lastBatteryPercent || charging != lastCharging
        lastBatteryPercent = percent
        lastCharging = charging

        // Battery broadcasts fire constantly; only react to real transitions.
        if (!changed) return

        _state.update { current ->
            current.copy(
                // Attach the window on the plug event even if it was hidden.
                size = when {
                    current.size == IslandSize.Expanded -> IslandSize.Expanded
                    expanded && transitionedToCharging -> IslandSize.Expanded
                    charging -> IslandSize.Compact
                    current.isVisible -> IslandSize.Compact
                    else -> current.size
                },
                activity = if (charging) IslandActivity.Charging else IslandActivity.Idle,
                batteryPercent = percent,
                isCharging = charging,
                title = if (charging) "Charging" else null,
                subtitle = null,
            )
        }
    }

    /** Reads the current battery state straight from the sticky system intent. */
    fun onBatteryIntent(intent: Intent, expanded: Boolean = false) {
        onBatteryEvent(intent.batteryPercent(), intent.isPluggedIn(), expanded)
    }

    /** Resets battery bookkeeping so a re-attach re-renders immediately. */
    fun invalidateBatteryCache() {
        lastBatteryPercent = -1
        lastCharging = false
    }
}

/** 0..100 battery percentage extracted from [Intent.ACTION_BATTERY_CHANGED]. */
internal fun Intent.batteryPercent(): Int {
    val level = getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return 0
    return ((level * 100f) / scale).toInt().coerceIn(0, 100)
}

/** True when the battery intent reports power coming from a charger or USB. */
internal fun Intent.isPluggedIn(): Boolean {
    val plugged = getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
    if (plugged != 0) return true
    val status = getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    return status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL
}

/** Builds the filter used by the accessibility service's charging receiver. */
internal fun batteryIntentFilter(): IntentFilter = IntentFilter().apply {
    addAction(Intent.ACTION_POWER_CONNECTED)
    addAction(Intent.ACTION_POWER_DISCONNECTED)
    addAction(Intent.ACTION_BATTERY_CHANGED)
}
