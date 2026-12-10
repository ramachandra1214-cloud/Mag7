# Mag Pulse 1.6.1 — Build Report

Status: **debug APK built and inspected locally**. No physical-device install was
performed because no Android device was attached.

## Baseline and branch

- Repository: `ramachandra1214-cloud/Mag7`
- Baseline branch: `v1.6-yahoo-intraday-branding`
- Baseline commit: `ce615c8` (v1.6 debug work)
- Implementation branch: `v1.6.1-signal-history-ui`
- Implementation commit: `9d71862`
- Version: `1.6.1`, versionCode `8`
- Package: `com.mag7pulse.tracker`
- User-facing name: **Mag Pulse**
- Original v1.6 APK preserved at `dist/MagPulse-Android-v1.6-debug.apk`
- Protected `mag7-pulse` branch and v1.3/v1.5 tags untouched

## Scope

v1.6.1 is a UI and signal-history presentation release. It does not modify:

- CALL/PUT/WAIT thresholds or calculations.
- Daily signal engine.
- Yahoo daily or 1m/5m/15m intraday handling.
- Session bounds.
- Per-ticker provider fallback.
- Alpaca IEX validation.
- SIP separation or delayed-data handling.
- Stale-data protection.
- Refresh intervals or timeout behavior.
- Signal-change detection rules or notification rules.

## What changed

### Home page

- Removed WAIT explanation text from home rows.
- Removed intraday blocks and support/resistance columns from the home rows.
- Removed the home-page intraday alert banner.
- Home rows now show only symbol, latest displayed price, current signal,
  provider/source, quality and freshness/status.
- Header now labels the compact columns `TICKER`, `PRICE`, `SIGNAL`,
  `SOURCE / FRESHNESS`.
- Row height was reduced for a compact scan.

### Detail screen

- Added an explicit `CURRENT SIGNAL` label before the current badge.
- Kept the existing WAIT explanation and full technical analysis.
- Added **Last 5 Signal Changes** for the selected ticker only.
- History rows show date/time, previous → new signal, price at transition,
  provider, quality/freshness and the existing explanation.
- History is sorted by timestamp, newest first.
- Empty history shows exactly `No recorded signal changes yet.`
- Fewer than five records show only available records.
- Older records remain stored; five is a display limit only.

### History recording

- Reused the existing `SignalChangeTracker` and
  `SharedPreferencesSignalChangeStore`.
- Added `price` and `freshness` to new `SignalChangeEvent` records.
- Old records without price/freshness remain readable and show `—`.
- Per-ticker filtering is performed by `SignalHistoryPresentation`.
- Current signal remains separate from historical rows.

## APK evidence

Path: `app/build/outputs/apk/debug/app-debug.apk`
Copy: `dist/MagPulse-Android-v1.6.1-debug.apk`

- Size: **8,813,448 bytes**
- SHA-256: `0675ec869b44ca51a2ebc0353a14da6dfcf4289356dbd724e703ad4d8dc6bb32`
- Package: `com.mag7pulse.tracker`
- versionCode: `8`
- versionName: `1.6.1`
- minSdk: `26`
- targetSdk: `34`
- compileSdk: `34`
- Launcher: `com.mag7pulse.tracker.MainActivity`
- Application label: `Mag Pulse`
- Debug signature verified with `apksigner`
- Metadata inspected with `aapt dump badging`

The original v1.6 APK remains untouched at
`dist/MagPulse-Android-v1.6-debug.apk` with SHA-256
`3b3dd02a61df381acfcfa148a814f8a7abd44d0d04eb6412dedf6ec83c1e529d`.

## Build commands

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:/opt/android-sdk/cmake/3.22.1/bin:$PATH

./gradlew :app:testDebugUnitTest --rerun-tasks --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

Results:

- Unit tests: **BUILD SUCCESSFUL**
- Debug APK: **BUILD SUCCESSFUL**

## Test evidence

Offline suite: **218 tests, 0 failures, 0 errors, 6 skipped**.

The new tests cover compact home presentation, detail navigation resolution,
WAIT explanation availability, per-ticker history, all six transitions,
duplicate suppression, unchanged-signal suppression, newest-first five-row
display, fewer-than-five and empty states, stale/unavailable/invalid rejection,
transition price/freshness recording, legacy record compatibility and current
versus historical signal separation.

See `TEST_RESULTS.md` for the requirement-to-test map.

## Honest limitations

- **No physical-device installation was tested.** `adb devices` had no device.
- Notification delivery and WorkManager scheduling were not observed on a phone.
- Alpaca IEX/SIP live access was not tested; no credentials are available.
- Stooq live access remains blocked by browser verification and is not used.
- Yahoo is an external service without an SLA.
- No GitHub release or push was made for v1.6.1.

## Installation

1. Install `dist/MagPulse-Android-v1.6.1-debug.apk` with `adb install -r ...` or a
   file manager.
2. Allow notifications on Android 13+.
3. No brokerage account is required. Alpaca credentials are optional and stored
   in Android Keystore when requested.
4. Package name is unchanged, so installing over v1.5/v1.6 preserves app data,
   including local signal history and saved order.

This app is informational only. It is not financial advice and does not execute
trades or options instructions.
