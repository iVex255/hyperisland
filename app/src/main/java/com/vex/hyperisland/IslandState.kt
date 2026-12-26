package com.vex.hyperisland

import android.app.PendingIntent
import android.graphics.Bitmap
import androidx.compose.runtime.Immutable

/**
 * Visual size of the island window.
 *
 * - [Hidden] never actually gets rendered; the window is removed from the
 *   WindowManager instead of being drawn at zero size.
 * - [Compact] is the resting pill that hugs the top cutout.
 * - [Expanded] is the full-width "island" card shown after a tap or an event.
 */
enum class IslandSize { Hidden, Compact, Expanded }

/**
 * What the island is currently presenting. Drives both the content of
 * [HyperIslandComposable] and the accent colour used by the soft-glass frame.
 */
enum class IslandActivity {
    /** Nothing to show — the island rests in its compact pill state. */
    Idle,

    /** Battery events: green accent, battery percentage + charging glyph. */
    Charging,

    /** Notification mirroring, fed by [HyperNotificationListener]. */
    Notification,

    /** Now-playing content, mirrored from the media session. */
    Media,

    /** Fired by the "Test Island" button in the dashboard. */
    Test,
}

/** Transport controls the island can send back to the active media session. */
enum class IslandMediaAction { PlayPause, Next, Previous, Play, Pause }

/** How the overlay should react to a tap inside the island surface. */
enum class IslandTapTarget { Primary, Split }

/**
 * Snapshot of the currently playing media session.
 *
 * @param albumArt downscaled artwork, already decoded — `null` while loading.
 * @param isPlaying mirrors `PlaybackStateCompat.STATE_PLAYING`.
 */
@Immutable
data class IslandMedia(
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val albumArt: Bitmap? = null,
    val packageName: String = "",
    val sessionToken: String = "",
)

/**
 * One quick-action button on a mirrored notification.
 *
 * [intent] is kept as the live [PendingIntent] because the overlay needs to
 * fire it from a service context without any activity round trip.
 */
@Immutable
data class IslandNotificationAction(
    val title: String,
    val intent: PendingIntent? = null,
)

/**
 * Snapshot of the most recent notification worth mirroring.
 *
 * @param progress 0..100 while an ongoing progress notification (download,
 *   upload) is showing, `-1` when there is nothing to draw.
 * @param chronometerBase `SystemClock.elapsedRealtime()` base for ongoing
 *   timers (stopwatch / call duration), `0` when not a chronometer.
 */
@Immutable
data class IslandNotification(
    val key: String = "",
    val packageName: String = "",
    val appLabel: String = "",
    val title: String = "",
    val text: String = "",
    val icon: Bitmap? = null,
    val actions: List<IslandNotificationAction> = emptyList(),
    val contentIntent: PendingIntent? = null,
    val progress: Int = -1,
    val chronometerBase: Long = 0L,
) {
    /** True when the notification carries an indeterminate or real progress bar. */
    val hasProgress: Boolean get() = progress in 0..100
}

/** Everything the overlay renderer needs in a single immutable snapshot. */
@Immutable
data class IslandState(
    val size: IslandSize = IslandSize.Hidden,
    val activity: IslandActivity = IslandActivity.Idle,
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val title: String? = null,
    val subtitle: String? = null,
    /** Live now-playing payload, non-null while a media session is active. */
    val media: IslandMedia? = null,
    /** Live notification payload, non-null while a notification is mirrored. */
    val notification: IslandNotification? = null,
    /**
     * Second activity for the "split pill": rendered as a detached mini bubble
     * next to the primary pill when two activities are live at once.
     */
    val splitActivity: IslandActivity? = null,
) {
    /** True while the island should be attached to the WindowManager. */
    val isVisible: Boolean get() = size != IslandSize.Hidden

    /** True when a secondary bubble should be drawn beside the pill. */
    val hasSplit: Boolean
        get() = splitActivity != null && splitActivity != IslandActivity.Idle

    companion object {
        /** Window is fully detached. */
        val Hidden = IslandState(size = IslandSize.Hidden, activity = IslandActivity.Idle)

        /** Resting pill, no activity. */
        val Compact = IslandState(size = IslandSize.Compact, activity = IslandActivity.Idle)
    }
}
