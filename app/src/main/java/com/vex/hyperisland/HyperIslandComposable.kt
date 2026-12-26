package com.vex.hyperisland

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** HyperOS 4 "soft glass" material constants. */
object IslandStyle {
    /** Translucent near-black glass body. */
    val GlassFill = Color(0xEB0B0B0E)

    /** Hairline white border at ~15% opacity. */
    val GlassStroke = Color(0x26FFFFFF)

    /** Top-edge specular sheen layered over the fill. */
    val GlassSheenTop = Color(0x14FFFFFF)
    val GlassSheenBottom = Color(0x00FFFFFF)

    /** Charging accent — HyperOS green. */
    val ChargingGreen = Color(0xFF32D74B)

    /** Default accent (matches the dashboard cyan). */
    val Accent = Color(0xFF00D4FF)

    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFF9A9AA5)

    /** 120 Hz-tuned spring used for every geometry transition. */
    fun <T> physics(): SpringSpec<T> =
        spring(dampingRatio = 0.72f, stiffness = 380f)

    const val EXPANDED_CORNER_DP = 30f
    const val EXPANDED_HEIGHT_DP = 92f
    const val EXPANDED_MIN_WIDTH_DP = 240f
    const val EXPANDED_MAX_WIDTH_DP = 420f
}

/**
 * The island surface itself.
 *
 * Rendered inside the accessibility service's ComposeView, but it is a plain
 * composable so it can also be previewed from the dashboard.
 *
 * @param expandedWindow when true the composition fills the screen and draws a
 *   transparent scrim behind the card, so a tap "outside" can collapse it.
 */
@Composable
fun HyperIslandComposable(
    state: IslandState,
    settings: IslandSettings,
    onTapIsland: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    expandedWindow: Boolean = state.size == IslandSize.Expanded,
    autoCollapse: Boolean = true,
) {
    val expanded = state.size == IslandSize.Expanded

    // 5 second auto-collapse whenever the island is expanded.
    LaunchedEffect(expanded, state.activity, state.title, autoCollapse) {
        if (expanded && autoCollapse) {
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

    val accent = accentFor(state)

    if (expandedWindow) {
        // Full-screen, fully transparent scrim. Any tap that misses the card
        // collapses the island.
        Box(
            modifier = modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            IslandCard(
                state = state,
                width = animatedWidth,
                height = animatedHeight,
                corner = animatedCorner,
                accent = accent,
                onTap = onTapIsland,
                modifier = Modifier
                    .padding(top = settings.yOffset.dp.coerceAtLeast(0.dp))
                    .offset(x = settings.xOffset.dp),
            )
        }
    } else {
        // Compact window: the service sizes the window to the pill, so the card
        // is simply centred inside it.
        IslandCard(
            state = state,
            width = animatedWidth,
            height = animatedHeight,
            corner = animatedCorner,
            accent = accent,
            onTap = onTapIsland,
            modifier = modifier,
        )
    }
}

@Composable
private fun IslandCard(
    state: IslandState,
    width: Dp,
    height: Dp,
    corner: Dp,
    accent: Color,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(corner)
    val expanded = state.size == IslandSize.Expanded

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .clip(shape)
            .background(IslandStyle.GlassFill)
            // Specular sheen gives the "soft glass" read on top of the fill.
            .background(
                Brush.verticalGradient(
                    colors = listOf(IslandStyle.GlassSheenTop, IslandStyle.GlassSheenBottom)
                )
            )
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
                fadeIn(animationSpec = tween(durationMillis = 140)) togetherWith
                    fadeOut(animationSpec = tween(durationMillis = 90))
            },
            label = "islandContent",
        ) { (activity, isExpanded) ->
            if (isExpanded) {
                ExpandedContent(state = state, activity = activity, accent = accent)
            } else {
                CompactContent(state = state, activity = activity, accent = accent)
            }
        }
    }
}

/* ------------------------------------------------------------------ content */

@Composable
private fun CompactContent(
    state: IslandState,
    activity: IslandActivity,
    accent: Color,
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

        IslandActivity.Test -> CompactIcon(Icons.Rounded.AutoAwesome, accent, "Test")

        IslandActivity.Media -> CompactIcon(Icons.Rounded.MusicNote, accent, "Media")

        IslandActivity.Notification -> CompactIcon(Icons.Rounded.Notifications, accent, "Notification")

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

@Composable
private fun ExpandedContent(
    state: IslandState,
    activity: IslandActivity,
    accent: Color,
) {
    val (icon, defaultTitle, defaultSubtitle) = when (activity) {
        IslandActivity.Charging -> Triple(
            Icons.Rounded.Bolt,
            if (state.isCharging) "Charging" else "Battery",
            "${state.batteryPercent}% · ${if (state.isCharging) "Fast charging" else "On battery"}",
        )

        IslandActivity.Test -> Triple(
            Icons.Rounded.AutoAwesome,
            "Test Island",
            "HyperOS 4 soft glass · live preview",
        )

        IslandActivity.Media -> Triple(
            Icons.Rounded.MusicNote,
            "Now Playing",
            "Media session mirroring arrives in Phase 3",
        )

        IslandActivity.Notification -> Triple(
            Icons.Rounded.Notifications,
            "Notification",
            "Notification mirroring arrives in Phase 3",
        )

        IslandActivity.Idle -> Triple(
            Icons.Rounded.AutoAwesome,
            "HyperIsland",
            "Tap the pill to dismiss",
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp),
    ) {
        // Circular accent badge / progress ring.
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(accent.copy(alpha = 0.16f))
                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(percent = 50)),
            contentAlignment = Alignment.Center,
        ) {
            if (activity == IslandActivity.Charging) {
                Text(
                    text = "${state.batteryPercent}",
                    style = TextStyle(
                        color = accent,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.title ?: defaultTitle,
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
                    text = state.subtitle ?: defaultSubtitle,
                    style = TextStyle(
                        color = IslandStyle.TextSecondary,
                        fontSize = 12.sp,
                    ),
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
}

/** Accent colour for the current activity — green while charging. */
internal fun accentFor(state: IslandState): Color = when (state.activity) {
    IslandActivity.Charging -> IslandStyle.ChargingGreen
    else -> IslandStyle.Accent
}
