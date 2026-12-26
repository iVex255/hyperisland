package com.vex.hyperisland

import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Process-wide single source of truth for what the island should display.
 *
 * The accessibility service (charging), [HyperNotificationListener]
 * (notifications), [HyperMediaController] (media sessions) and the dashboard's
 * "Test Island" button all push events in here; the overlay renderer is the
 * only consumer, and it observes [state] as a [StateFlow].
 *
 * The manager owns the *policies* — priority between activities, the split-pill
 * pairing and auto-collapse bookkeeping — so the renderer stays declarative.
 */
object IslandStateManager {

    /** How long an automatically expanded island stays open before collapsing. */
    const val AUTO_COLLAPSE_MS = 5_000L

    /** How long the charging pill stays on screen after the plug goes in. */
    const val CHARGING_VISIBLE_MS = 3_000L

    /**
     * How long a mirrored notification stays before dismissing itself.
     *
     * Owned here rather than by [HyperNotificationListener] so the two timers
     * that exist (this one and the expansion keep-alive) cannot disagree.
     */
    const val NOTIFICATION_VISIBLE_MS = 4_000L

    private val _state = MutableStateFlow(IslandState.Hidden)

    /** Snapshot stream every consumer (overlay renderer) observes. */
    val state: StateFlow<IslandState> = _state.asStateFlow()

    private var lastBatteryPercent: Int = -1
    private var lastCharging: Boolean = false

    private var lastMedia: IslandMedia? = null
    private var lastNotification: IslandNotification? = null

    /** True while the charging pill is allowed on screen (3s window). */
    private var chargingVisible: Boolean = false

    /** True while the notification pill is allowed on screen (4s window). */
    private var notificationActive: Boolean = false

    private val handler = Handler(Looper.getMainLooper())

    /** Collapses the transient charging pill once [CHARGING_VISIBLE_MS] elapsed. */
    private val expireCharging = Runnable {
        chargingVisible = false
        _state.update { current ->
            if (current.activity != IslandActivity.Charging) return@update current
            // Fall back to whatever else is live — media playing, a fresh
            // notification — otherwise the window is hidden entirely.
            val fallback = liveActivities().firstOrNull { it != IslandActivity.Charging }
            if (fallback == null) {
                IslandState.Hidden
            } else {
                current.copy(
                    size = IslandSize.Compact,
                    activity = fallback,
                    title = null,
                    subtitle = null,
                ).withSplit()
            }
        }
    }

    /** Dismisses a mirrored notification once [NOTIFICATION_VISIBLE_MS] elapsed. */
    private val expireNotification = Runnable {
        notificationActive = false
        clearNotification()
    }

    // ---------------------------------------------------------------- queries

    /** Latest state, for non-reactive readers such as the window builder. */
    val current: IslandState get() = _state.value

    /** True when a media session is currently playing (drives the equalizer). */
    val isMediaPlaying: Boolean get() = lastMedia?.isPlaying == true

    // ---------------------------------------------------------------- mutations

    /** Attaches the window and shows the resting pill. */
    fun showCompact() {
        _state.update { it.copy(size = IslandSize.Compact).withSplit() }
    }

    /** Removes the window entirely, keeping the event caches so a re-attach repaints. */
    fun hide() {
        chargingVisible = false
        notificationActive = false
        handler.removeCallbacks(expireCharging)
        handler.removeCallbacks(expireNotification)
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
            ).withSplit()
        }
    }

    /**
     * Collapses back to the resting pill, clearing transient activity content.
     *
     * A charging pill that is still inside its [CHARGING_VISIBLE_MS] window
     * keeps the island attached: only the card collapses.
     */
    fun collapse() {
        _state.update { current ->
            if (!current.isVisible) {
                IslandState.Hidden
            } else {
                resolveCompact(current).withSplit()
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
            subtitle = "HyperOS 4 · OLED black · live preview",
            media = lastMedia,
            notification = lastNotification,
            splitActivity = secondaryActivity(IslandActivity.Test),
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
        val transitionedOffCharging = !charging && lastCharging
        val changed = percent != lastBatteryPercent || charging != lastCharging
        lastBatteryPercent = percent
        lastCharging = charging

        // Battery broadcasts fire constantly; only react to real transitions.
        if (!changed) return

        if (transitionedOffCharging) {
            // Unplugged: stop the countdown so a later plug starts a fresh one.
            chargingVisible = false
            handler.removeCallbacks(expireCharging)
        }

        // A fresh plug starts the transient charging window: the pill shows for
        // CHARGING_VISIBLE_MS and then dismisses itself instead of camping on
        // screen for as long as the cable stays in.
        if (transitionedToCharging) {
            chargingVisible = true
            handler.removeCallbacks(expireCharging)
            handler.postDelayed(expireCharging, CHARGING_VISIBLE_MS)
        }

        if (charging && !chargingVisible && !transitionedToCharging) {
            // Already plugged in and the window has passed: only cache the new
            // percentage so the pill paints the right level when it next shows.
            _state.update { it.copy(batteryPercent = percent, isCharging = charging) }
            return
        }

        _state.update { current ->
            val size = when {
                current.size == IslandSize.Expanded -> IslandSize.Expanded
                expanded && transitionedToCharging -> IslandSize.Expanded
                charging && chargingVisible -> IslandSize.Compact
                current.isVisible -> IslandSize.Compact
                else -> current.size
            }

            // While hidden the broadcast is only cached, so the pill paints the
            // right percentage the moment it next appears.
            if (size == IslandSize.Hidden) {
                return@update current.copy(batteryPercent = percent, isCharging = charging)
            }

            val activity = primaryActivity(
                preferred = if (charging) IslandActivity.Charging else null,
                current = current.activity,
            )
            current.copy(
                size = size,
                activity = activity,
                batteryPercent = percent,
                isCharging = charging,
                title = if (activity == IslandActivity.Charging) "Charging" else null,
                subtitle = null,
            ).withSplit()
        }
    }

    /** Reads the current battery state straight from the sticky system intent. */
    fun onBatteryIntent(intent: Intent, expanded: Boolean = false) {
        onBatteryEvent(intent.batteryPercent(), intent.isPluggedIn(), expanded)
    }

    /**
     * Mirrors a media session update.
     *
     * @param media `null` when the last session went away or the user disabled
     *   media mirroring — the island falls back to whatever else is live.
     * @param expanded whether a fresh *play* should auto-expand the island.
     */
    fun onMediaChanged(media: IslandMedia?, expanded: Boolean = false) {
        val previous = lastMedia
        lastMedia = media

        val startedPlaying = media?.isPlaying == true && previous?.isPlaying != true

        _state.update { current ->
            if (!current.isVisible && media == null) return@update current

            if (media == null) {
                // Session gone: drop media from the rotation, keeping the pill
                // alive only if something else still has something to say.
                val fallback = fallbackActivity(IslandActivity.Media)
                current.copy(
                    media = null,
                    activity = if (current.activity == IslandActivity.Media) {
                        fallback ?: IslandActivity.Idle
                    } else {
                        current.activity
                    },
                    size = if (fallback == null && current.activity == IslandActivity.Media) {
                        IslandSize.Compact
                    } else {
                        current.size
                    },
                ).withSplit()
            } else {
                val size = when {
                    current.size == IslandSize.Expanded -> IslandSize.Expanded
                    expanded && startedPlaying -> IslandSize.Expanded
                    else -> IslandSize.Compact
                }
                current.copy(
                    size = size,
                    media = media,
                    activity = if (current.size == IslandSize.Expanded &&
                        current.activity != IslandActivity.Idle &&
                        current.activity != IslandActivity.Media
                    ) {
                        // Keep an already-open card on its own topic; the split
                        // bubble carries the media instead.
                        current.activity
                    } else {
                        IslandActivity.Media
                    },
                    title = null,
                    subtitle = null,
                ).withSplit()
            }
        }
    }

    /**
     * Mirrors an incoming notification.
     *
     * @param notification the notification to show, or `null` to clear it.
     * @param expanded whether the notification should auto-expand the island.
     */
    fun onNotification(notification: IslandNotification?, expanded: Boolean = false) {
        if (notification == null) {
            lastNotification = null
            notificationActive = false
            handler.removeCallbacks(expireNotification)
            _state.update { current ->
                if (current.activity == IslandActivity.Notification) {
                    val fallback = fallbackActivity(IslandActivity.Notification)
                    // Nothing else to say: take the window down entirely rather
                    // than leaving a resting pill behind after a dismiss.
                    val size = when {
                        fallback != null -> current.size
                        current.size == IslandSize.Expanded -> IslandSize.Hidden
                        chargingVisible -> IslandSize.Compact
                        else -> IslandSize.Hidden
                    }
                    if (size == IslandSize.Hidden) {
                        IslandState.Hidden.copy(
                            batteryPercent = current.batteryPercent,
                            isCharging = current.isCharging,
                            media = current.media,
                        )
                    } else {
                        current.copy(
                            notification = null,
                            activity = fallback ?: IslandActivity.Idle,
                            size = size,
                        ).withSplit()
                    }
                } else {
                    current.copy(notification = null).withSplit()
                }
            }
            return
        }

        lastNotification = notification
        notificationActive = true

        // Transient: a mirrored notification dismisses itself after 4 seconds.
        // Expanding the card restarts the countdown, so a card the user is
        // reading never vanishes mid-gesture.
        handler.removeCallbacks(expireNotification)
        handler.postDelayed(expireNotification, NOTIFICATION_VISIBLE_MS)

        _state.update { current ->
            val size = when {
                current.size == IslandSize.Expanded && current.activity == IslandActivity.Notification ->
                    IslandSize.Expanded
                expanded -> IslandSize.Expanded
                else -> IslandSize.Compact
            }
            // An open card keeps its own topic; the new notification rides the
            // split bubble instead of yanking the card out from under the user.
            val keepOpenCard = current.size == IslandSize.Expanded &&
                current.activity != IslandActivity.Idle &&
                current.activity != IslandActivity.Notification

            current.copy(
                size = size,
                notification = notification,
                activity = if (keepOpenCard) current.activity else IslandActivity.Notification,
            ).withSplit()
        }
    }

    /**
     * Keeps the notification alive while the user is holding / inspecting the
     * expanded card: the 4 second auto-dismiss timer is pushed back.
     */
    fun keepNotificationAlive() {
        if (lastNotification == null || !notificationActive) return
        handler.removeCallbacks(expireNotification)
        handler.postDelayed(expireNotification, NOTIFICATION_VISIBLE_MS)
    }

    /** True while the transient charging pill is still inside its window. */
    val isChargingPillVisible: Boolean get() = chargingVisible && lastCharging

    /** True while the notification pill is still inside its window. */
    val isNotificationActive: Boolean get() = notificationActive

    /** Clears the media slot (the session died or mirroring was turned off). */
    fun clearMedia() = onMediaChanged(null)

    /** Clears the notification slot (dismissed or expired). */
    fun clearNotification() = onNotification(null)

    /** Resets battery bookkeeping so a re-attach re-renders immediately. */
    fun invalidateBatteryCache() {
        lastBatteryPercent = -1
        lastCharging = false
        chargingVisible = false
        handler.removeCallbacks(expireCharging)
    }

    /** Drops every cached event — used when the user disables all features. */
    fun invalidateAll() {
        invalidateBatteryCache()
        notificationActive = false
        handler.removeCallbacks(expireNotification)
        lastMedia = null
        lastNotification = null
    }

    // ---------------------------------------------------------------- policies

    /** Activities that can fill the compact pill, highest priority first. */
    private val compactPriority = listOf(
        IslandActivity.Charging,
        IslandActivity.Media,
        IslandActivity.Notification,
    )

    /**
     * Picks which activity occupies the primary pill.
     *
     * @param preferred the activity the caller just set, kept unless something
     *   with higher priority is live.
     */
    private fun primaryActivity(preferred: IslandActivity?, current: IslandActivity): IslandActivity {
        val live = liveActivities()
        val candidate = preferred ?: current
        if (live.isEmpty()) return IslandActivity.Idle
        if (candidate in live) return candidate
        return live.first()
    }

    /** Every activity that currently has live content, highest priority first. */
    private fun liveActivities(): List<IslandActivity> = buildList {
        // Charging and notifications are transient: they only count as "live"
        // while inside their visibility window, so a dismiss falls through to
        // media (or hides the window) instead of snapping straight back.
        if (lastCharging && chargingVisible) add(IslandActivity.Charging)
        if (lastNotification != null && notificationActive) add(IslandActivity.Notification)
        if (lastMedia != null) add(IslandActivity.Media)
    }.sortedBy { activity -> compactPriority.indexOf(activity).let { if (it < 0) Int.MAX_VALUE else it } }

    /** The next best activity once [dropped] goes away; null when nothing is left. */
    private fun fallbackActivity(dropped: IslandActivity): IslandActivity? =
        liveActivities().firstOrNull { it != dropped }

    /** The activity that should ride the detached bubble for a given primary. */
    private fun secondaryActivity(primary: IslandActivity): IslandActivity? =
        liveActivities().firstOrNull { it != primary }

    /** Rewrites the resting pill to whatever the cached events imply. */
    private fun resolveCompact(current: IslandState): IslandState {
        val live = liveActivities()
        val activity = live.firstOrNull() ?: IslandActivity.Idle
        return current.copy(
            size = IslandSize.Compact,
            activity = activity,
            title = if (activity == IslandActivity.Charging) "Charging" else null,
            subtitle = null,
        )
    }

    /**
     * Recomputes [IslandState.splitActivity]: whenever two activities are live
     * simultaneously the second one gets its own bubble beside the pill.
     */
    private fun IslandState.withSplit(): IslandState =
        copy(splitActivity = secondaryActivity(activity))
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
