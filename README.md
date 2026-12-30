# HR Zones Extension for XCADEY Alpha 800

A full-screen heart rate zone extension for the **XCADEY Alpha 800** bike computer, built with the [XCADEY SDK for Alpha 800](https://github.com/XCADEY-Studio/xcadey-sdk).

It displays your live heart rate, active zone badge, total time in zones, and accumulated time + percentage across **Z1–Z5** — and keeps counting accurately throughout the entire ride even when you switch to other data pages.

## Features

- **Full-screen HR Zones layout (`hr-zones-page`)** with live BPM, active zone badge (`Z1 · RECUP` … `Z5 · VO2`, or `SIN PULSO` when unavailable), progress bars, duration (`MM:SS` / `H:MM:SS`), percentage per zone, and total footer.
- **Tracks across all screens:** uses a persistent `XcadeySystem` connection owned by `HrZonesApp` subscribed to `LiveRideListener.Event.METRICS`, so zone time continues accumulating when the host unbinds `HrZonesExtension` after switching to another ride page.
- **Automatic zone thresholds:** subscribes to `ConfigurationListener.Scope.RIDER_PROFILE` to update Z1–Z4 upper bounds from your Alpha 800 rider profile (falling back to built-in defaults if unavailable).
- **Automatic Day / Night theme:** adapts colors to Android's system light/dark mode via `res/values/colors.xml` and `res/values-night/colors.xml` (using resource IDs on Android 12+ and resolved colors on Android 8.1–11).
- **Ride-state aware & persistent:** ignores paused time (`PAUSED_MANUALLY` / `PAUSED_AUTOMATICALLY`), ignores large elapsed-time gaps (`> 10 s`), saves progress in `SharedPreferences` across service restarts, and resets automatically when the ride returns to `IDLE` or a new ride begins.
- **Editor preview support:** renders representative sample data in the host page editor without affecting live totals.

## Default Heart Rate Zones

If `RIDER_PROFILE` is not granted or returns fewer than four zones, the extension uses these upper bounds:

| Zone | Label | Default range |
| --- | --- | --- |
| Z1 | `Z1 · RECUP` | ≤ 122 bpm |
| Z2 | `Z2 · AERÓB` | 123–142 bpm |
| Z3 | `Z3 · TEMPO` | 143–160 bpm |
| Z4 | `Z4 · UMBRAL` | 161–176 bpm |
| Z5 | `Z5 · VO2` | > 176 bpm |

## Extension Details

| Property | Value |
| --- | --- |
| Application ID | `com.cgasper79.xcadey.hrzones` |
| Extension ID | `hr-zones-fullscreen` |
| Data Field ID | `hr-zones-screen` (graphical, inputs: `heartRateBpm`, `elapsedSeconds`) |
| Ride Layout ID | `hr-zones-page` (`rows="1:1"`) |
| Min / Compile / Target SDK | API 27 (Android 8.1) / API 36 / API 36 |
| Product Flavors | `alpha800` (`com.xcadey.bike_computer`), `development` (`com.xcadey.sdk.development`) |

### Permissions declared in `extension_info.xml`

- **`LIVE_RIDE`** — required to receive `RideMetrics` continuously in the background when viewing other data pages.
- **`RIDER_PROFILE`** — optional, used to sync your configured heart rate zones from the Alpha 800 profile.

## Architecture

| File | Responsibility |
| --- | --- |
| [`HrZonesApp.java`](src/main/java/com/cgasper79/xcadey/hrzones/HrZonesApp.java) | `Application` subclass that holds the process-wide `HrZonesTracker` so the `XcadeySystem` connection survives page switches. |
| [`HrZonesTracker.java`](src/main/java/com/cgasper79/xcadey/hrzones/HrZonesTracker.java) | Manages `XcadeySystem` connection & reconnection, `LiveRideListener`, `ConfigurationListener`, whole-second delta accumulation, and `SharedPreferences` persistence. |
| [`HrZonesExtension.java`](src/main/java/com/cgasper79/xcadey/hrzones/HrZonesExtension.java) | `XcadeyExtension` service that builds and returns the `RemoteViews` (`view_hr_zones.xml`) for live updates and editor previews. |
| [`extension_info.xml`](src/main/res/xml/extension_info.xml) | Declares the extension ID, permissions, graphical field, and full-screen ride layout. |
| [`view_hr_zones.xml`](src/main/res/layout/view_hr_zones.xml) | `RemoteViews` layout using theme-aware `@color/...` resources. |
| [`values/colors.xml`](src/main/res/values/colors.xml) / [`values-night/colors.xml`](src/main/res/values-night/colors.xml) | Day and night color palettes. |

> **Note:** On Android 11+, `<queries>` for `${hostPackage}` is declared in `AndroidManifest.xml` so `XcadeySystem` can bind to the host service under `targetSdk = 36`.

## Build & Install

Requirements: **JDK 17+**, **Android SDK Platform 36**, and the root project containing `:sdk` (or the published `com.xcadey:xcadey-sdk` artifact).

```bash
# Build Alpha 800 debug APK
./gradlew :hrZones:assembleAlpha800Debug

# Install onto a connected Alpha 800 via ADB
adb install -r hrZones/build/outputs/apk/alpha800/debug/hrZones-alpha800-debug.apk

# Build Alpha 800 release APK (sign with your own keystore)
./gradlew :hrZones:assembleAlpha800Release

# Build development host flavor (for testing with the SDK development host)
./gradlew :hrZones:assembleDevelopmentDebug
```

### Signed APK from GitHub Actions

The `Signed APK` workflow builds `:hrZones:assembleAlpha800Release` on pushes to `main` and on manual runs. It uploads `hrZones-alpha800-release` as a downloadable workflow artifact.

Add these repository Actions secrets under **Settings → Secrets and variables → Actions**:

- `ANDROID_KEYSTORE_BASE64` — the keystore file encoded as Base64.
- `ANDROID_KEYSTORE_PASSWORD` — the keystore password.
- `ANDROID_KEY_ALIAS` — the signing key alias.
- `ANDROID_KEY_PASSWORD` — the signing key password.

For example, encode the keystore on Linux with `base64 -w 0 release.jks`. Keep a secure backup of this keystore: future APK updates must use the same signing key. Without signing environment variables, local release builds remain unsigned.

## Setup on Alpha 800

1. Install the APK on your Alpha 800.
2. Open **Extensions → Ride extensions**, enable **Zonas FC Alpha 800**, and turn on:
   - **LIVE_RIDE** (required for tracking time outside the HR Zones screen)
   - **RIDER_PROFILE** (recommended to use your personal HR zones)
3. Add the **Zonas FC** layout (or the **Tiempo en Zonas FC** field) under **Activity modes → Data pages → Extension fields**.

### First-run note

After installing, updating, or rebooting the device, Android starts the extension process the first time the host binds `HrZonesExtension` (when you open the **Zonas FC** page once). Once started, the tracker stays connected and counts every second from the start of each ride regardless of which screen is visible.

## Troubleshooting

Check connection status and `LIVE_RIDE` permission grant over ADB:

```bash
adb logcat -s HrZonesTracker
```

Expected log lines on startup:

```text
D/HrZonesTracker: Estado de conexión con host: CONNECTING
D/HrZonesTracker: Estado de conexión con host: READY
D/HrZonesTracker: Acceso LIVE_RIDE concedido: true
```

## License

Replace this section with your chosen license (e.g., MIT) before publishing.
