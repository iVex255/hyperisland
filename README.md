# HyperIsland

A Dynamic Island / HyperOS-style floating overlay for Android, written in Kotlin with Jetpack Compose (Material 3).

Package: `com.vex.hyperisland`

## Status — Phase 1

This phase ships **project setup, CI, and the settings UI only**. The overlay window and
notification/media listeners are intentionally not implemented yet.

What works today:

- Dark HyperOS-style dashboard (Material 3, Compose)
- Permission cards for **Accessibility Service** and **Notification Access**, each with a
  button that opens the matching system settings screen, plus live granted/not-granted state
  that refreshes when you return to the app
- Live sliders for **Y-Offset**, **X-Offset**, **Pill Width**, and **Pill Height**, with an
  on-screen island preview
- Feature toggles: media controls, charging indicator, notification mirroring, auto expand
- A **Test Island** placeholder button
- All values persisted through Preferences DataStore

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

## Building

```bash
./gradlew assembleDebug
```

The debug APK lands at `app/build/outputs/apk/debug/app-debug.apk`.

CI (`.github/workflows/build.yml`) runs `assembleDebug` on every push and uploads the APK
as a workflow artifact.
