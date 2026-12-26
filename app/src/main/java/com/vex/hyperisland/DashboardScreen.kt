package com.vex.hyperisland

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.vex.hyperisland.ui.theme.HyperColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HyperIslandDashboard(
    settings: IslandSettings,
    onYOffsetChange: (Int) -> Unit,
    onXOffsetChange: (Int) -> Unit,
    onPillWidthChange: (Int) -> Unit,
    onPillHeightChange: (Int) -> Unit,
    onMediaEnabledChange: (Boolean) -> Unit,
    onChargingEnabledChange: (Boolean) -> Unit,
    onNotificationsEnabledChange: (Boolean) -> Unit,
    onAutoExpandChange: (Boolean) -> Unit,
    onReset: () -> Unit,
    onTestIsland: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var accessibilityGranted by remember { mutableStateOf(false) }
    var notificationAccessGranted by remember { mutableStateOf(false) }

    // Re-check permission state whenever the user returns from system settings.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        accessibilityGranted = Permissions.isAccessibilityServiceEnabled(context)
        notificationAccessGranted = Permissions.isNotificationListenerEnabled(context)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = HyperColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "HyperIsland",
                            style = MaterialTheme.typography.titleLarge,
                            color = HyperColors.TextPrimary
                        )
                        Text(
                            text = "Dynamic Island for HyperOS",
                            style = MaterialTheme.typography.labelSmall,
                            color = HyperColors.TextSecondary
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        onReset()
                        scope.launch {
                            snackbarHostState.showSnackbar("Settings restored to defaults")
                        }
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reset to defaults",
                            tint = HyperColors.Accent
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = HyperColors.Background,
                    titleContentColor = HyperColors.TextPrimary
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SectionHeader(icon = Icons.Rounded.Accessibility, title = "Permissions")

            PermissionCard(
                title = "Accessibility Service",
                description = "Required to detect foreground apps and screen state.",
                granted = accessibilityGranted,
                onOpenSettings = {
                    context.startActivity(Permissions.accessibilitySettingsIntent())
                }
            )

            PermissionCard(
                title = "Notification Access",
                description = "Required to mirror notifications and control media playback.",
                granted = notificationAccessGranted,
                onOpenSettings = {
                    context.startActivity(Permissions.notificationAccessSettingsIntent())
                }
            )

            SectionHeader(icon = Icons.Rounded.Tune, title = "Island Geometry")

            IslandPreview(settings = settings)

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = HyperColors.Surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, HyperColors.CardStroke)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    SettingSlider(
                        icon = Icons.Rounded.SwapVert,
                        label = "Y-Offset",
                        value = settings.yOffset,
                        range = IslandSettings.Y_OFFSET_MIN..IslandSettings.Y_OFFSET_MAX,
                        onValueChange = onYOffsetChange
                    )
                    HorizontalDivider(color = HyperColors.CardStroke)
                    SettingSlider(
                        icon = Icons.Rounded.SwapHoriz,
                        label = "X-Offset",
                        value = settings.xOffset,
                        range = IslandSettings.X_OFFSET_MIN..IslandSettings.X_OFFSET_MAX,
                        onValueChange = onXOffsetChange
                    )
                    HorizontalDivider(color = HyperColors.CardStroke)
                    SettingSlider(
                        icon = Icons.Rounded.SwapHoriz,
                        label = "Pill Width",
                        value = settings.pillWidth,
                        range = IslandSettings.PILL_WIDTH_MIN..IslandSettings.PILL_WIDTH_MAX,
                        onValueChange = onPillWidthChange
                    )
                    HorizontalDivider(color = HyperColors.CardStroke)
                    SettingSlider(
                        icon = Icons.Rounded.SwapVert,
                        label = "Pill Height",
                        value = settings.pillHeight,
                        range = IslandSettings.PILL_HEIGHT_MIN..IslandSettings.PILL_HEIGHT_MAX,
                        onValueChange = onPillHeightChange
                    )
                }
            }

            SectionHeader(icon = Icons.Rounded.Tune, title = "Features")

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = HyperColors.Surface),
                border = androidx.compose.foundation.BorderStroke(1.dp, HyperColors.CardStroke)
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    FeatureToggle(
                        icon = Icons.Rounded.MusicNote,
                        title = "Media Controls",
                        subtitle = "Show now-playing info and playback buttons",
                        checked = settings.mediaEnabled,
                        onCheckedChange = onMediaEnabledChange
                    )
                    HorizontalDivider(color = HyperColors.CardStroke)
                    FeatureToggle(
                        icon = Icons.Rounded.BatteryChargingFull,
                        title = "Charging Indicator",
                        subtitle = "Animate the island while charging",
                        checked = settings.chargingEnabled,
                        onCheckedChange = onChargingEnabledChange
                    )
                    HorizontalDivider(color = HyperColors.CardStroke)
                    FeatureToggle(
                        icon = Icons.Rounded.Notifications,
                        title = "Notification Mirroring",
                        subtitle = "Preview incoming notification icons",
                        checked = settings.notificationsEnabled,
                        onCheckedChange = onNotificationsEnabledChange
                    )
                    HorizontalDivider(color = HyperColors.CardStroke)
                    FeatureToggle(
                        icon = Icons.Rounded.Tune,
                        title = "Auto Expand",
                        subtitle = "Expand the island on new events",
                        checked = settings.autoExpand,
                        onCheckedChange = onAutoExpandChange
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            FilledTonalButton(
                onClick = {
                    val dispatched = onTestIsland()
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            if (dispatched) {
                                "Island preview shown — tap outside or wait 5s to dismiss"
                            } else {
                                "Enable the HyperIsland accessibility service first"
                            }
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 20.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = HyperColors.Accent
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Test Island",
                    style = MaterialTheme.typography.titleMedium,
                    color = HyperColors.Accent
                )
            }

            Text(
                text = "Phase 3 · Charging, media sessions and notifications are all " +
                    "mirrored. Two live activities at once render as a split pill " +
                    "with a detached bubble.",
                style = MaterialTheme.typography.bodySmall,
                color = HyperColors.TextSecondary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun SectionHeader(icon: ImageVector, title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = HyperColors.Accent,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = HyperColors.TextSecondary,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun PermissionCard(
    title: String,
    description: String,
    granted: Boolean,
    onOpenSettings: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = HyperColors.Surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, HyperColors.CardStroke)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(
                            if (granted) HyperColors.Success else HyperColors.Warning
                        )
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = HyperColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (granted) Icons.Rounded.CheckCircle
                    else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (granted) "Granted" else "Not granted",
                    tint = if (granted) HyperColors.Success else HyperColors.TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = if (granted) "Granted" else "Not granted",
                style = MaterialTheme.typography.bodySmall,
                color = if (granted) HyperColors.Success else HyperColors.Warning
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = HyperColors.TextSecondary
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = HyperColors.Accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Open Settings",
                    style = MaterialTheme.typography.bodyMedium,
                    color = HyperColors.Accent
                )
            }
        }
    }
}

@Composable
private fun IslandPreview(settings: IslandSettings) {
    // Scale the persisted offsets down so the whole travel range stays visible.
    val previewX = (settings.xOffset * 0.4f).coerceIn(-90f, 90f)
    val previewY = (settings.yOffset * 0.25f).coerceIn(-50f, 50f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(150.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(HyperColors.SurfaceElevated)
            .border(1.dp, HyperColors.CardStroke, RoundedCornerShape(20.dp)),
        contentAlignment = Alignment.Center
    ) {
        // Simulated wallpaper strip so the black pill reads clearly.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(HyperColors.CardStroke)
        )

        Box(
            modifier = Modifier
                .offset(x = previewX.dp, y = previewY.dp)
                .size(width = settings.pillWidth.dp, height = settings.pillHeight.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(Color.Black)
                .border(1.dp, HyperColors.Accent, RoundedCornerShape(percent = 50))
        )
    }

    Text(
        text = "Width ${settings.pillWidth}dp · Height ${settings.pillHeight}dp · " +
            "X ${settings.xOffset}dp · Y ${settings.yOffset}dp",
        style = MaterialTheme.typography.bodySmall,
        color = HyperColors.TextSecondary
    )
}

@Composable
private fun SettingSlider(
    icon: ImageVector,
    label: String,
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
) {
    // Local state keeps the thumb smooth while dragging; the value is only
    // persisted once the drag finishes.
    var local by remember(value) { mutableFloatStateOf(value.toFloat()) }

    Column(modifier = Modifier.padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = HyperColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = HyperColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${local.toInt()} dp",
                style = MaterialTheme.typography.bodyMedium,
                color = HyperColors.Accent,
                fontWeight = FontWeight.SemiBold
            )
        }

        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onValueChange(local.toInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = HyperColors.Accent,
                activeTrackColor = HyperColors.Accent,
                inactiveTrackColor = HyperColors.CardStroke
            ),
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun FeatureToggle(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (checked) HyperColors.Accent else HyperColors.TextSecondary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = HyperColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = HyperColors.TextSecondary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF00202A),
                checkedTrackColor = HyperColors.Accent,
                uncheckedThumbColor = HyperColors.TextSecondary,
                uncheckedTrackColor = HyperColors.CardStroke,
                uncheckedBorderColor = HyperColors.CardStroke
            )
        )
    }
}
