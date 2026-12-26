package com.vex.hyperisland

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** HyperOS 4 "OLED black" material constants. */
object IslandStyle {
    /**
     * Solid pure black body. Deliberately fully opaque: any translucency let the
     * app behind the pill bleed through, which read as mud on OLED panels.
     */
    val GlassFill = Color(0xFF000000)

    /** Subtle 1dp hairline so the black pill still separates from dark apps. */
    val GlassStroke = Color(0x1FFFFFFF)

    /** Charging accent — HyperOS green. */
    val ChargingGreen = Color(0xFF32D74B)

    /** Default accent (matches the dashboard cyan). */
    val Accent = Color(0xFF00D4FF)

    /** Media accent — HyperOS soft violet. */
    val MediaAccent = Color(0xFFB388FF)

    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFF9A9AA5)

    /** 120 Hz-tuned spring used for every geometry transition. */
    fun <T> physics(): SpringSpec<T> =
        spring(dampingRatio = 0.78f, stiffness = 420f)

    /** Slightly bouncier spring for the detached split bubble. */
    fun <T> bubblePhysics(): SpringSpec<T> =
        spring(dampingRatio = 0.62f, stiffness = 360f)

    /** Spring used by content cross-fades and the size transform. */
    fun <T> contentPhysics(): SpringSpec<T> =
        spring(dampingRatio = 0.78f, stiffness = 420f)

    const val EXPANDED_CORNER_DP = 30f
    const val EXPANDED_HEIGHT_DP = 104f
    const val EXPANDED_MIN_WIDTH_DP = 240f
    const val EXPANDED_MAX_WIDTH_DP = 420f

    /** Minimum distance the expanded card keeps from the top screen edge. */
    const val EXPANDED_TOP_CLEARANCE_DP = 44f

    /** Extra clearance added on top of the user's [IslandSettings.yOffset]. */
    const val EXPANDED_TOP_GAP_DP = 12f

    /** Diameter of the detached split-pill bubble. */
    const val BUBBLE_DP = 30f

    /** Gap between the primary pill and the split bubble / bounce travel. */
    const val BUBBLE_GAP_DP = 8f
    const val BUBBLE_BOUNCE_DP = 6f

    /**
     * Top offset (dp) the expanded card is laid out at: clears the status bar /
     * punch-hole cutout and follows the user's pill offset.
     */
    fun expandedTopDp(settings: IslandSettings): Float =
        maxOf(
            EXPANDED_TOP_CLEARANCE_DP,
            settings.yOffset.coerceAtLeast(0) + EXPANDED_TOP_GAP_DP,
        )

    /**
     * Height (dp) the overlay container needs so the expanded card — plus its
     * trailing split bubble — always fits without the window ever resizing.
     */
    fun containerHeightDp(settings: IslandSettings): Float =
        expandedTopDp(settings) + EXPANDED_HEIGHT_DP + BUBBLE_GAP_DP + BUBBLE_DP + 12f

    /**
     * Top offset (dp) of the resting pill: the user's configured offset, or the
     * expanded card's clearance in the compact window.
     */
    fun compactTopDp(settings: IslandSettings): Float =
        settings.yOffset.coerceAtLeast(0).toFloat()
}

/**
 * The island surface itself.
 *
 * Rendered inside the accessibility service's ComposeView, but it is a plain
 * composable so it can also be previewed from the dashboard.
 *
 * The window it lives in never changes size (see
 * `HyperIslandAccessibilityService.buildLayoutParams`): it is a fixed, fully
 * transparent container, so opening and closing the card is a pure Compose
 * animation with no WindowManager relayout — the source of the old stutter.
 *
 * @param expandedWindow when true the container is tall enough to host the
 *   expanded card and an invisible full-width scrim catches "tap outside" taps.
 * @param onExpandedInteraction fires while the card is being inspected, so a
 *   transient activity (a mirrored notification) is not pulled out from under
 *   the user mid-read.
 */
@Composable
fun HyperIslandComposable(
    state: IslandState,
    settings: IslandSettings,
    onTapIsland: (IslandTapTarget) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    expandedWindow: Boolean = state.size == IslandSize.Expanded,
    autoCollapse: Boolean = true,
    onMediaAction: (IslandMediaAction) -> Unit = {},
    onNotificationDismiss: () -> Unit = {},
    onExpandedInteraction: () -> Unit = {},
) {
    val expanded = state.size == IslandSize.Expanded
    val expandProgress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = IslandStyle.physics(),
        label = "islandExpand",
    )

    // 5 second auto-collapse whenever the island is expanded.
    LaunchedEffect(expanded, state.activity, state.title, autoCollapse) {
        if (expanded && autoCollapse) {
            // The card is on screen for the whole window, so any transient
            // activity it shows gets its dismiss timer restarted: a
            // notification the user tapped open must not vanish while it is
            // being read.
            onExpandedInteraction()
            delay(IslandStateManager.AUTO_COLLAPSE_MS)
            onDismiss()
        }
    }

    val springSpec = IslandStyle.physics<Dp>()
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val collapsedWidth = settings.pillWidth.dp
    val expandedWidthDp = (screenWidth - 24.dp).coerceIn(
        IslandStyle.EXPANDED_MIN_WIDTH_DP.dp,
        IslandStyle.EXPANDED_MAX_WIDTH_DP.dp,
    )

    val animatedWidth by animateDpAsState(
        targetValue = if (expanded) expandedWidthDp else collapsedWidth,
        animationSpec = springSpec,
        label = "islandWidth",
    )
    val animatedHeight by animateDpAsState(
        targetValue = if (expanded) IslandStyle.EXPANDED_HEIGHT_DP.dp else settings.pillHeight.dp,
        animationSpec = springSpec,
        label = "islandHeight",
    )
    // Full pill when compact, large rounded rectangle when expanded.
    val animatedCorner by animateDpAsState(
        targetValue = if (expanded) {
            IslandStyle.EXPANDED_CORNER_DP.dp
        } else {
            (settings.pillHeight / 2f).dp
        },
        animationSpec = springSpec,
        label = "islandCorner",
    )
    // The card glides down from the pill's resting offset to the expanded
    // offset (status-bar clearance) instead of snapping between the two.
    val animatedTop by animateDpAsState(
        targetValue = if (expanded) {
            IslandStyle.expandedTopDp(settings).dp
        } else {
            IslandStyle.compactTopDp(settings).dp
        },
        animationSpec = springSpec,
        label = "islandTop",
    )

    val accent = accentFor(state)

    // Subtle scale + fade on the card itself, so a dismissal reads as an exit
    // even when the auto-dismiss timer fires with no user interaction.
    val cardScale = 0.94f + 0.06f * expandProgress
    val cardAlpha = 0.55f + 0.45f * expandProgress

    val island: @Composable () -> Unit = {
        Box(
            modifier = Modifier.graphicsLayer {
                scaleX = cardScale
                scaleY = cardScale
                alpha = cardAlpha.coerceIn(0f, 1f)
            },
        ) {
            IslandSurface(
                state = state,
                width = animatedWidth,
                height = animatedHeight,
                corner = animatedCorner,
                accent = accent,
                onTapIsland = onTapIsland,
                onMediaAction = onMediaAction,
                onNotificationDismiss = onNotificationDismiss,
            )
        }
    }

    // One layout for both states: the overlay window is a fixed-size container,
    // so the island is positioned by a top padding inside it. Expressed in a
    // single tree, the compact -> expanded swap is a pure geometry animation
    // instead of the content being re-parented half way through the spring.
    val scrimInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .fillMaxSize()
            // Transparent scrim, only live while the card is open: a tap that
            // misses the card dismisses it. In the compact state the scrim is
            // inert, and the window's touchable region already excludes the
            // empty part of the container.
            .then(
                if (expandedWindow) {
                    Modifier.clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = onDismiss,
                    )
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .padding(top = animatedTop)
                .offset(x = settings.xOffset.dp),
            contentAlignment = Alignment.Center,
        ) {
            island()
        }
    }
}

/**
 * The pill plus its optional detached bubble.
 *
 * In the compact state the bubble sits beside the pill and drifts on a slow
 * spring loop; in the expanded state the pill is a full card and the bubble is
 * anchored to its trailing edge.
 */
@Composable
private fun IslandSurface(
    state: IslandState,
    width: Dp,
    height: Dp,
    corner: Dp,
    accent: Color,
    onTapIsland: (IslandTapTarget) -> Unit,
    onMediaAction: (IslandMediaAction) -> Unit,
    onNotificationDismiss: () -> Unit,
) {
    val splitActivity = state.splitActivity?.takeIf { state.hasSplit }
    val expanded = state.size == IslandSize.Expanded

    val bubbleSize = IslandStyle.BUBBLE_DP.dp
    val gap = IslandStyle.BUBBLE_GAP_DP.dp

    // The bubble always parks on the side that keeps the primary pill's
    // content optically centred: left of a media pill, right of everything else.
    val bubbleSide = if (state.activity == IslandActivity.Media) -1f else 1f

    // Slow breathing drift so the bubble reads as "alive" without stealing focus.
    val drift = if (splitActivity != null) {
        val transition = rememberInfiniteTransition(label = "bubbleDrift")
        val value by transition.animateFloat(
            initialValue = -1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1_600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "bubbleDriftValue",
        )
        value
    } else {
        0f
    }

    // Compact: travel from the pill's centre out past its trailing edge.
    // Expanded: the card is near screen-width, so the bubble hangs off the
    // bottom-right corner instead of being pushed off screen.
    val bubbleOffsetX by animateDpAsState(
        targetValue = when {
            splitActivity == null -> 0.dp
            expanded -> width / 2 - bubbleSize / 2 - gap / 2
            else -> (width / 2 + gap + bubbleSize / 2) * bubbleSide
        },
        animationSpec = IslandStyle.bubblePhysics(),
        label = "bubbleOffsetX",
    )
    val bubbleOffsetY by animateDpAsState(
        targetValue = if (splitActivity != null && expanded) {
            height / 2 + gap
        } else {
            0.dp
        },
        animationSpec = IslandStyle.bubblePhysics(),
        label = "bubbleOffsetY",
    )

    val bubbleScale by animateFloatAsState(
        targetValue = if (splitActivity != null) 1f else 0f,
        animationSpec = IslandStyle.bubblePhysics(),
        label = "bubbleScale",
    )

    Box(contentAlignment = Alignment.Center) {
        IslandCard(
            state = state,
            width = width,
            height = height,
            corner = corner,
            onTap = { onTapIsland(IslandTapTarget.Primary) },
        ) { activity, isExpanded ->
            if (isExpanded) {
                ExpandedContent(
                    state = state,
                    activity = activity,
                    accent = accent,
                    onMediaAction = onMediaAction,
                    onNotificationDismiss = onNotificationDismiss,
                )
            } else {
                CompactContent(
                    state = state,
                    activity = activity,
                    accent = accent,
                    onMediaAction = onMediaAction,
                )
            }
        }

        // The detached mini bubble: a second activity riding beside the pill.
        if (splitActivity != null && bubbleScale > 0.01f) {
            Box(
                modifier = Modifier
                    .offset(
                        x = bubbleOffsetX,
                        y = bubbleOffsetY + IslandStyle.BUBBLE_BOUNCE_DP.dp * drift,
                    )
                    .size(bubbleSize)
                    .graphicsLayer {
                        scaleX = bubbleScale
                        scaleY = bubbleScale
                        alpha = bubbleScale.coerceIn(0f, 1f)
                    }
                    .clip(RoundedCornerShape(percent = 50))
                    .background(IslandStyle.GlassFill)
                    .border(1.dp, IslandStyle.GlassStroke, RoundedCornerShape(percent = 50))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onTapIsland(IslandTapTarget.Split) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                SplitBubbleContent(
                    activity = splitActivity,
                    state = state,
                    accent = accentFor(splitActivity),
                )
            }
        }
    }
}

/** Iconography inside the detached bubble. */
@Composable
private fun SplitBubbleContent(
    activity: IslandActivity,
    state: IslandState,
    accent: Color,
) {
    when (activity) {
        IslandActivity.Media -> {
            if (state.media?.isPlaying == true) {
                EqualizerBars(color = accent, barWidth = 2.dp, height = 13.dp)
            } else {
                CompactIcon(Icons.Rounded.MusicNote, accent, "Media")
            }
        }

        IslandActivity.Charging -> Icon(
            imageVector = Icons.Rounded.Bolt,
            contentDescription = "Charging",
            tint = accent,
            modifier = Modifier.size(15.dp),
        )

        IslandActivity.Notification -> CompactIcon(Icons.Rounded.Notifications, accent, "Notification")

        IslandActivity.Test -> CompactIcon(Icons.Rounded.AutoAwesome, accent, "Test")

        IslandActivity.Idle -> Box(
            modifier = Modifier
                .size(5.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(accent.copy(alpha = 0.9f))
        )
    }
}

@Composable
private fun IslandCard(
    state: IslandState,
    width: Dp,
    height: Dp,
    corner: Dp,
    onTap: () -> Unit,
    content: @Composable (IslandActivity, Boolean) -> Unit,
) {
    val shape = RoundedCornerShape(corner)
    val expanded = state.size == IslandSize.Expanded

    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(shape)
            // Solid pure black (fully opaque) so nothing behind the pill bleeds
            // through; the hairline border keeps its edge readable on dark apps.
            .background(IslandStyle.GlassFill)
            .border(width = 1.dp, color = IslandStyle.GlassStroke, shape = shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTap,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = state.activity to expanded,
            transitionSpec = {
                // Fade + size transform on the same 120 Hz spring as the card
                // geometry, so the content never snaps against the frame.
                (fadeIn(animationSpec = IslandStyle.contentPhysics()) +
                    scaleIn(
                        initialScale = 0.92f,
                        animationSpec = IslandStyle.contentPhysics(),
                    )) togetherWith
                    (fadeOut(animationSpec = tween(durationMillis = 110)) +
                        scaleOut(
                            targetScale = 0.96f,
                            animationSpec = tween(durationMillis = 110),
                        )) using SizeTransform(
                    clip = false,
                    sizeAnimationSpec = { _, _ -> IslandStyle.contentPhysics() },
                )
            },
            label = "islandContent",
        ) { (activity, isExpanded) ->
            content(activity, isExpanded)
        }
    }
}

/* ------------------------------------------------------------------ content */

@Composable
private fun CompactContent(
    state: IslandState,
    activity: IslandActivity,
    accent: Color,
    onMediaAction: (IslandMediaAction) -> Unit,
) {
    when (activity) {
        IslandActivity.Charging -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = "Charging",
                    tint = accent,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "${state.batteryPercent}%",
                    style = TextStyle(
                        color = IslandStyle.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        IslandActivity.Media -> {
            val media = state.media
            if (media != null && media.isPlaying) {
                // Playing: equalizer bars + title + inline transport controls.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                ) {
                    EqualizerBars(color = accent)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = media.title.ifBlank { "Now playing" },
                        style = TextStyle(
                            color = IslandStyle.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    TransportIcon(Icons.Rounded.SkipPrevious, "Previous", accent, 15.dp) {
                        onMediaAction(IslandMediaAction.Previous)
                    }
                    TransportIcon(Icons.Rounded.Pause, "Pause", accent, 16.dp) {
                        onMediaAction(IslandMediaAction.PlayPause)
                    }
                    TransportIcon(Icons.Rounded.SkipNext, "Next", accent, 15.dp) {
                        onMediaAction(IslandMediaAction.Next)
                    }
                }
            } else {
                CompactIcon(Icons.Rounded.MusicNote, accent, "Media")
            }
        }

        IslandActivity.Notification -> {
            val notification = state.notification
            if (notification != null && notification.hasProgress) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) {
                    Text(
                        text = "${notification.progress}%",
                        style = TextStyle(
                            color = accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    ProgressBar(progress = notification.progress / 100f, accent = accent)
                }
            } else {
                CompactIcon(Icons.Rounded.Notifications, accent, "Notification")
            }
        }

        IslandActivity.Test -> CompactIcon(Icons.Rounded.AutoAwesome, accent, "Test")

        IslandActivity.Idle -> {
            // Resting pill: a small accent dot keeps the cutout readable.
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(accent.copy(alpha = 0.9f))
            )
        }
    }
}

@Composable
private fun CompactIcon(icon: ImageVector, accent: Color, description: String) {
    Icon(
        imageVector = icon,
        contentDescription = description,
        tint = accent,
        modifier = Modifier.size(16.dp),
    )
}

/** Compact pill transport button — 22dp hit area, no ripple (overlay window). */
@Composable
private fun TransportIcon(
    icon: ImageVector,
    description: String,
    accent: Color,
    size: Dp,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(RoundedCornerShape(percent = 50))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = accent,
            modifier = Modifier.size(size),
        )
    }
}

@Composable
private fun ExpandedContent(
    state: IslandState,
    activity: IslandActivity,
    accent: Color,
    onMediaAction: (IslandMediaAction) -> Unit,
    onNotificationDismiss: () -> Unit,
) {
    when (activity) {
        IslandActivity.Media -> {
            val media = state.media
            if (media != null) {
                MediaCard(media = media, accent = accent, onMediaAction = onMediaAction)
            } else {
                GenericCard(
                    activity = activity,
                    accent = accent,
                    title = "Now Playing",
                    subtitle = "No media session is active",
                )
            }
        }

        IslandActivity.Notification -> {
            val notification = state.notification
            if (notification != null) {
                NotificationCard(
                    notification = notification,
                    accent = accent,
                    onDismiss = onNotificationDismiss,
                )
            } else {
                GenericCard(
                    activity = activity,
                    accent = accent,
                    title = "Notification",
                    subtitle = "Nothing to mirror right now",
                )
            }
        }

        else -> {
            val (title, subtitle) = when (activity) {
                IslandActivity.Charging -> (
                    if (state.isCharging) "Charging" else "Battery"
                ) to ("${state.batteryPercent}% · ${
                    if (state.isCharging) "Fast charging" else "On battery"
                }")

                IslandActivity.Test -> "Test Island" to
                    "HyperOS 4 · OLED black · live preview"

                IslandActivity.Idle -> "HyperIsland" to "Tap outside to dismiss"

                else -> "HyperIsland" to "Tap outside to dismiss"
            }

            GenericCard(
                activity = activity,
                accent = accent,
                title = state.title ?: title,
                subtitle = state.subtitle ?: subtitle,
            )
        }
    }
}

/* -------------------------------------------------------------------- cards */

/** Charging / test / idle card: circular badge, title and subtitle. */
@Composable
private fun GenericCard(
    activity: IslandActivity,
    accent: Color,
    title: String,
    subtitle: String,
) {
    val icon = when (activity) {
        IslandActivity.Charging -> Icons.Rounded.Bolt
        IslandActivity.Test -> Icons.Rounded.AutoAwesome
        IslandActivity.Notification -> Icons.Rounded.Notifications
        IslandActivity.Media -> Icons.Rounded.MusicNote
        IslandActivity.Idle -> Icons.Rounded.AutoAwesome
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(accent.copy(alpha = 0.16f))
                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(percent = 50)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = TextStyle(
                    color = IslandStyle.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = TextStyle(color = IslandStyle.TextSecondary, fontSize = 12.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (activity == IslandActivity.Charging) {
            Spacer(modifier = Modifier.width(12.dp))
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = "Charging",
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** Media card: album art, title/artist and working transport controls. */
@Composable
private fun MediaCard(
    media: IslandMedia,
    accent: Color,
    onMediaAction: (IslandMediaAction) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(accent.copy(alpha = 0.16f))
                .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val art = media.albumArt
            if (art != null) {
                Image(
                    bitmap = art.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(26.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = media.title.ifBlank { "Now playing" },
                style = TextStyle(
                    color = IslandStyle.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = media.artist.ifBlank { if (media.isPlaying) "Playing" else "Paused" },
                style = TextStyle(color = IslandStyle.TextSecondary, fontSize = 12.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (media.isPlaying) {
                EqualizerBars(color = accent, barWidth = 2.dp, height = 9.dp)
            } else {
                Text(
                    text = "Paused",
                    style = TextStyle(color = IslandStyle.TextSecondary, fontSize = 10.sp),
                )
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        // Transport controls.
        TransportIcon(Icons.Rounded.SkipPrevious, "Previous", accent, 22.dp) {
            onMediaAction(IslandMediaAction.Previous)
        }
        Spacer(modifier = Modifier.width(4.dp))
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(accent.copy(alpha = 0.20f))
                .border(1.dp, accent.copy(alpha = 0.50f), RoundedCornerShape(percent = 50))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onMediaAction(IslandMediaAction.PlayPause) },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (media.isPlaying) Icons.Rounded.Pause
                else Icons.Rounded.PlayArrow,
                contentDescription = if (media.isPlaying) "Pause" else "Play",
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        TransportIcon(Icons.Rounded.SkipNext, "Next", accent, 22.dp) {
            onMediaAction(IslandMediaAction.Next)
        }
    }
}

/** Notification card: app icon, message, quick actions and tap-to-open. */
@Composable
private fun NotificationCard(
    notification: IslandNotification,
    accent: Color,
    onDismiss: () -> Unit,
) {
    val actions = notification.actions.take(3)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    // Fire the app's own intent, then get out of the way.
                    try {
                        notification.contentIntent?.send()
                    } catch (t: Throwable) {
                        // The PendingIntent may have been cancelled by the app.
                    }
                    onDismiss()
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(accent.copy(alpha = 0.16f))
                .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val icon = notification.icon
            if (icon != null) {
                Image(
                    bitmap = icon.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(26.dp),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Notifications,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = notification.title.ifBlank { notification.appLabel },
                    style = TextStyle(
                        color = IslandStyle.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (notification.appLabel.isNotBlank() &&
                    notification.title.isNotBlank() &&
                    notification.appLabel != notification.title
                ) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = notification.appLabel,
                        style = TextStyle(color = IslandStyle.TextSecondary, fontSize = 10.sp),
                        maxLines = 1,
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = notification.text.ifBlank { "New notification" },
                style = TextStyle(color = IslandStyle.TextSecondary, fontSize = 12.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (notification.hasProgress) {
                Spacer(modifier = Modifier.height(6.dp))
                ProgressBar(progress = notification.progress / 100f, accent = accent)
            }

            if (actions.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    actions.forEach { action ->
                        NotificationActionChip(
                            title = action.title.ifBlank { "Open" },
                            accent = accent,
                            onClick = {
                                try {
                                    action.intent?.send()
                                } catch (t: Throwable) {
                                    // Ignore: the app revoked the PendingIntent.
                                }
                                onDismiss()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationActionChip(
    title: String,
    accent: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.16f))
            .border(1.dp, accent.copy(alpha = 0.40f), RoundedCornerShape(10.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = title,
            style = TextStyle(
                color = accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }
}

/* ---------------------------------------------------------------- animation */

/**
 * Animated audio equalizer: three bars on staggered phase offsets.
 *
 * Only animates while [active]; when paused the bars rest at a low, even
 * height so the pill still reads as "media" without pretending to play.
 */
@Composable
private fun EqualizerBars(
    color: Color,
    barWidth: Dp = 2.5f.dp,
    height: Dp = 14.dp,
    active: Boolean = true,
) {
    val transition = rememberInfiniteTransition(label = "equalizer")

    // Three bars on staggered phase offsets, so the loop never looks like a
    // single pulsing block.
    val bar0 = transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 620, delayMillis = 0),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bar0",
    )
    val bar1 = transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 620, delayMillis = 260),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bar1",
    )
    val bar2 = transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 620, delayMillis = 520),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bar2",
    )

    val bars = listOf(bar0.value, bar1.value, bar2.value)

    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(barWidth),
        modifier = Modifier.height(height),
    ) {
        bars.forEach { scale ->
            val target = if (active) scale else RESTING_BAR_SCALE
            val fraction by animateFloatAsState(
                targetValue = target,
                animationSpec = tween(durationMillis = 180),
                label = "barHeight",
            )
            Box(
                modifier = Modifier
                    .width(barWidth)
                    .fillMaxHeight(fraction.coerceIn(0.15f, 1f))
                    .clip(RoundedCornerShape(percent = 50))
                    .background(color),
            )
        }
    }
}

/** Height the equalizer bars rest at while playback is paused. */
private const val RESTING_BAR_SCALE = 0.28f

/** Sleek hairline progress bar used for downloads and other ongoing work. */
@Composable
private fun ProgressBar(progress: Float, accent: Color) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220),
        label = "progress",
    )
    Box(
        modifier = Modifier
            .width(64.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(Color(0x33FFFFFF)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animated)
                .height(4.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(accent),
        )
    }
}

/** Accent colour for the current activity. */
internal fun accentFor(state: IslandState): Color = accentFor(state.activity)

internal fun accentFor(activity: IslandActivity): Color = when (activity) {
    IslandActivity.Charging -> IslandStyle.ChargingGreen
    IslandActivity.Media -> IslandStyle.MediaAccent
    else -> IslandStyle.Accent
}
