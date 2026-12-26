# HyperIsland

A Dynamic Island / HyperOS-style floating overlay for Android, written in Kotlin with Jetpack Compose (Material 3).

Package: `com.vex.hyperisland`

## Status — Phase 3 (feature complete)

Phase 1 (settings UI) and Phase 2 (accessibility overlay engine, soft-glass physics,
charging events) are complete. Phase 3 adds **notification mirroring**, **media session
controls** and the **split pill** for two simultaneous activities.

What works today:

- `HyperIslandAccessibilityService` — owns a single `TYPE_ACCESSIBILITY_OVERLAY` window
  (`FLAG_NOT_FOCUSABLE | FLAG_LAYOUT_IN_SCREEN | FLAG_LAYOUT_NO_LIMITS`,
  `LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES`, plus `setBackgroundBlurRadius(30)` on
  Android 12+). The window is attached, resized and removed as island state changes, and
  its geometry follows `IslandPreferences` live. It also tracks the foreground package
  (`TYPE_WINDOW_STATE_CHANGED`) so the listener can skip notifications the user can
  already see.
- `HyperNotificationListener` — a `NotificationListenerService`
  (`BIND_NOTIFICATION_LISTENER_SERVICE`) that mirrors title, text, app icon bitmap,
  `PendingIntent` and action buttons into the island, plus ongoing progress bars and
  chronometers. It filters out group summaries, ongoing noise, its own notifications,
  duplicate re-posts and anything from the foreground app. Notifications linger for 7
  seconds, then the pill falls back to whatever else is live.
- `HyperMediaController` — tracks active sessions through `MediaSessionManager` using the
  listener's `ComponentName` (the only key the platform accepts), mirrors album art /
  title / artist / `STATE_PLAYING` and accepts `play`, `pause`, `skipToNext` and
  `skipToPrevious`. Artwork is downscaled off the main thread and cached per track.
- **Split pill** — when two activities are live at once (e.g. media playing *and*
  charging) the island renders the primary pill plus a detached circular bubble beside it
  with a bouncy spring entrance and a slow breathing drift. Tapping the bubble opens a
  card for that activity. The accessibility window widens to fit the bubble so it is
  never clipped.
- `IslandOverlayHost` — a `FrameLayout` hosting a `ComposeView` and supplying its own
  `LifecycleOwner`, `ViewModelStoreOwner` and `SavedStateRegistryOwner`, so Compose can
  compose inside a service-owned window (`ComposeView` is final and cannot be subclassed).
- `IslandState` / `IslandStateManager` — a singleton `StateFlow` state machine with
  `Hidden` / `Compact` / `Expanded` sizes, `Idle` / `Charging` / `Notification` /
  `Media` / `Test` activities, and the priority/split policies. Activity priority is
  charging → media → notification; an already-open card keeps its topic while new events
  ride the bubble.
- `HyperIslandComposable` — HyperOS 4 soft-glass pill: `#EB0B0B0E` body, 1dp `#26FFFFFF`
  border, specular top sheen, 120 Hz-tuned `spring(dampingRatio = 0.72f, stiffness = 380f)`
  transitions, tap to expand, tap outside to dismiss, 5 second auto-collapse. Compact
  states include animated equalizer bars with inline transport controls while media
  plays, and a hairline progress bar for downloads. Expanded states render a full **media
  card** (album art, title/artist, play/pause/next/prev) and **notification card** (app
  icon, message, quick action chips, tap-to-open).
- A dynamic `BroadcastReceiver` inside the service handling `ACTION_POWER_CONNECTED`,
  `ACTION_POWER_DISCONNECTED` and `ACTION_BATTERY_CHANGED`, showing a charging pill with
  the battery percentage and a green accent.
- The dashboard **Test Island** button triggers a real live preview on the overlay.
- Dark HyperOS-style dashboard (Material 3, Compose) with permission cards, geometry
  sliders, feature toggles and DataStore persistence.

## How it works

1. Enable **HyperIsland Overlay** in System settings → Accessibility. The service connects
   and registers its charging receiver.
2. Enable **HyperIsland Media & Notifications** in System settings → Notification access.
   This powers both notification mirroring and the media session controls.
3. Plug in a charger — the island attaches above the status bar, shows the battery
   percentage and expands if *Auto Expand* is on. Start playing music and the media pill
   joins it as a detached bubble (the split pill).
4. Tap the pill (or the bubble) to expand, tap anywhere outside — or wait 5 seconds — to
   collapse. The play/pause and skip buttons steer the real media session, and notification
   action chips fire the app's own `PendingIntent`s.
5. Use **Test Island** in the app to fire a live preview at any time.

## Build configuration

| Setting | Value |
| --- | --- |
| Min SDK | 31 |
| Compile / Target SDK | 35 |
| Java | 17 |
| Kotlin | 2.0.21 |
| AGP | 8.7.3 |
| Gradle | 8.9 |
| UI | Compose BOM 2024.12.01 + Material 3 + material-icons-extended |
| Persistence | DataStore Preferences 1.1.1 |

## Default settings

| Key | Default |
| --- | --- |
| `yOffset` | 12 |
| `xOffset` | 0 |
| `pillWidth` | 140 |
| `pillHeight` | 36 |
| `mediaEnabled` | true |
| `chargingEnabled` | true |
| `notificationsEnabled` | true |
| `autoExpand` | true |

## Source layout

| File | Purpose |
| --- | --- |
| `MainActivity.kt` | Compose host for the dashboard |
| `DashboardScreen.kt` | Settings UI |
| `IslandPreferences.kt` | DataStore-backed settings |
| `IslandViewModel.kt` | Settings + test-event bridge |
| `IslandState.kt` | Immutable island state model |
| `IslandStateManager.kt` | Singleton `StateFlow` state machine |
| `HyperIslandComposable.kt` | HyperOS 4 soft-glass island UI |
| `IslandOverlayHost.kt` | FrameLayout hosting the ComposeView + owners |
| `HyperIslandAccessibilityService.kt` | Overlay window + charging receiver |
| `HyperNotificationListener.kt` | Notification mirroring + filtering |
| `HyperMediaController.kt` | Media session tracking + transport controls |
| `Permissions.kt` | Permission detection + settings intents |

## Building

```bash
./gradlew assembleDebug
```

The debug APK lands at `app/build/outputs/apk/debug/app-debug.apk`.

CI (`.github/workflows/build.yml`) runs `assembleDebug` on every push and uploads the APK
as a workflow artifact.
