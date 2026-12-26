# HyperIsland

A Dynamic Island / HyperOS-style floating overlay for Android, written in Kotlin with Jetpack Compose (Material 3).

Package: `com.vex.hyperisland`

## Status — Phase 2

Phase 1 (settings UI) is complete, and Phase 2 adds the **core accessibility overlay
engine**, the **HyperOS 4 soft-glass physics** and **charging events**. Media and
notification mirroring remain Phase 3 work.

What works today:

- `HyperIslandAccessibilityService` — owns a single `TYPE_ACCESSIBILITY_OVERLAY` window
  (`FLAG_NOT_FOCUSABLE | FLAG_LAYOUT_IN_SCREEN | FLAG_LAYOUT_NO_LIMITS`,
  `LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES`, plus `setBackgroundBlurRadius(30)` on
  Android 12+). The window is attached, resized and removed as island state changes, and
  its geometry follows `IslandPreferences` live.
- `IslandOverlayHost` — a `FrameLayout` hosting a `ComposeView` and supplying its own
  `LifecycleOwner`, `ViewModelStoreOwner` and `SavedStateRegistryOwner`, so Compose can
  compose inside a service-owned window (`ComposeView` is final and cannot be subclassed).
- `IslandState` / `IslandStateManager` — a singleton `StateFlow` state machine with
  `Hidden` / `Compact` / `Expanded` sizes and `Idle` / `Charging` / `Notification` /
  `Media` / `Test` activities.
- `HyperIslandComposable` — HyperOS 4 soft-glass pill: `#EB0B0B0E` body, 1dp `#26FFFFFF`
  border, specular top sheen, 120 Hz-tuned `spring(dampingRatio = 0.72f, stiffness = 380f)`
  transitions, tap to expand, tap outside to dismiss, 5 second auto-collapse.
- A dynamic `BroadcastReceiver` inside the service handling `ACTION_POWER_CONNECTED`,
  `ACTION_POWER_DISCONNECTED` and `ACTION_BATTERY_CHANGED`, showing a charging pill with
  the battery percentage and a green accent.
- The dashboard **Test Island** button now triggers a real live preview on the overlay.
- Dark HyperOS-style dashboard (Material 3, Compose) with permission cards, geometry
  sliders, feature toggles and DataStore persistence.

## How it works

1. Enable **HyperIsland Overlay** in System settings → Accessibility. The service connects
   and registers its charging receiver.
2. Plug in a charger — the island attaches above the status bar, shows the battery
   percentage and expands if *Auto Expand* is on.
3. Tap the island to expand it, tap anywhere outside (or wait 5 seconds) to collapse.
4. Use **Test Island** in the app to fire a live preview at any time.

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
| `Permissions.kt` | Permission detection + settings intents |

## Building

```bash
./gradlew assembleDebug
```

The debug APK lands at `app/build/outputs/apk/debug/app-debug.apk`.

CI (`.github/workflows/build.yml`) runs `assembleDebug` on every push and uploads the APK
as a workflow artifact.
