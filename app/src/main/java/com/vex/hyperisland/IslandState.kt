package com.vex.hyperisland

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

    /** Placeholder for the Phase 3 notification listener. */
    Notification,

    /** Now-playing content, mirrored from the media session (Phase 3). */
    Media,

    /** Fired by the "Test Island" button in the dashboard. */
    Test,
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
) {
    /** True while the island should be attached to the WindowManager. */
    val isVisible: Boolean get() = size != IslandSize.Hidden

    companion object {
        /** Window is fully detached. */
        val Hidden = IslandState(size = IslandSize.Hidden, activity = IslandActivity.Idle)

        /** Resting pill, no activity. */
        val Compact = IslandState(size = IslandSize.Compact, activity = IslandActivity.Idle)
    }
}
