# Mag 7 Pulse — Build Report

Date: 2026-12-09
Project: Mag 7 Pulse
Repository: https://github.com/ramachandra1214-cloud/Mag7
Branch: `mag7-pulse`
Package: `com.mag7pulse.tracker`

## Result

**The Android debug APK builds successfully and the unit test suite passes.**

```text
app/build/outputs/apk/debug/app-debug.apk
```

| Property | Value |
|---|---|
| Package name | `com.mag7pulse.tracker` |
| Version | **1.1** (versionCode 2) |
| minSdk | 26 |
| targetSdk | 34 |
| compileSdk | 34 |
| APK size | 9,101,033 bytes (8.68 MiB) |
| SHA-256 | `3cfb2a1be356659d283d0a816b455a95525a32062a8d1102aadb2bf612182fd6` |
| Signature | APK Signature Scheme v2, Android Debug key |
| Launch activity | `com.mag7pulse.tracker.MainActivity` |
| App label | Mag 7 Pulse |
| Embedded API keys | None found |

`aapt dump badging` confirms:

```text
package: name='com.mag7pulse.tracker' versionCode='2' versionName='1.1'
sdkVersion:'26'
targetSdkVersion:'34'
application-label:'Mag 7 Pulse'
launchable-activity: name='com.mag7pulse.tracker.MainActivity'
```

`apksigner verify` confirms a valid v2 signature with the standard Android
Debug certificate. A string search of the APK and the tracked source found no
Alpaca key, secret, `APCA` key or private key material.

## Build environment

- OS: Debian GNU/Linux 13
- JDK: OpenJDK 21.0.13.1
- Gradle: 8.7 (wrapper)
- Android Gradle Plugin: 8.5.2
- Kotlin: 1.9.24
- Compose compiler: 1.5.14
- Android SDK platform: 34
- Android build-tools: 34.0.0
- No NDK/native code is used by this project.

## Commands

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH

./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

Final result:

```text
BUILD SUCCESSFUL
41 actionable tasks: 4 executed, 37 up-to-date
```

## Test result

- **76 tests, 0 failures, 0 errors, 0 skipped** in the run that included the
  opt-in live Yahoo/Stooq test.
- Without `MAG7_LIVE_TEST=1`, the suite runs 75 offline tests and skips the one
  live-network test.
- Test classes: `AlpacaStreamClientTest`, `MarketDataMergerTest`,
  `RefreshControllerTest`, `RepositoryParseTest`, `SessionClockTest`,
  `SignalTest`, `NotifierTest`, `UiFormatTest`, `LiveProviderIntegrationTest`.
- Full evidence is in `TEST_RESULTS.md`.

## What was fixed or implemented in 1.1

### Alpaca Basic free IEX WebSocket

- Added OkHttp WebSocket client with auth, subscription, trade/quote/bar
  parsing, bounded reconnect/backoff and auth-failure state.
- Subscribes only the eight app tickers.
- Uses `v2/iex` for pre/regular/after and `v1beta1/overnight` overnight.
- Maintains one connection and switches feed by session.
- Handles socket closing, failure and duplicate disconnect callbacks.
- Verified with `MockWebServer`; no live Alpaca account or keys were used.

### Signal separation

- The signal now uses the **Yahoo consolidated regular-session price only**.
- IEX streaming prices are display-only and cannot replace the signal price.
- Missing or stale Yahoo signal data or previous-day levels produces:
  `WAIT — SIGNAL DATA UNAVAILABLE`.
- Extended-hours prices never enter the signal calculation.
- Previous-day support/resistance still comes from completed daily bars.

### Sessions and labels

- Added `SessionClock` with pre-market, regular, after-hours, overnight and
  closed periods in `America/New_York`.
- Added weekend and daylight-saving tests.
- Every IEX display price carries `IEX ONLY • NOT CONSOLIDATED`.
- Added labels for real-time, delayed, indicative, stale, unavailable and
  mock quality.
- Missing pre/post/overnight values show `NOT AVAILABLE`; no substitution.
- Free Alpaca overnight quotes are labelled `INDICATIVE`; overnight trades are
  labelled `15-MIN DELAYED`.

### No fabricated data

- Removed automatic MOCK DATA from the production `fetchAll()` path.
- Removed estimated support/resistance.
- Missing providers now produce `NO DATA` / `NOT AVAILABLE` and a WAIT signal.
- The mock generator remains only as an internal test helper.

### Refresh and background behavior

- Added a bottom Refresh button with spinner, last-success time, errors and
  warnings.
- Added a shared refresh mutex so manual and automatic refreshes cannot overlap.
- Kept 30-second automatic REST fallback.
- Kept WebSocket updates while the app is open.
- WorkManager remains a 15-minute REST-only background check; no background
  real-time claim is made.

### Credentials

- Added optional runtime Alpaca key entry.
- Keys are stored with Android Keystore-backed AES-GCM encryption.
- `android:allowBackup="false"` is set.
- No key is in source, BuildConfig, resources, logs, the APK or Git.
- Without keys the app works with Yahoo/Stooq fallbacks.

### Notifications

- Notifications remain regular-session only and best-effort.
- Stale, mock, unavailable and extended-hours data cannot trigger alerts.
- Duplicate prevention remains one notification ID per ticker and transition
  into CALL/PUT.

## Live provider evidence

The opt-in live test passed all eight tickers with real Yahoo Finance data on
2026-12-09. Yahoo regular, pre-market and after-hours values were returned.
Stooq was unavailable from the build network and was correctly reported as a
warning while Yahoo supplied the fallback.

No live Alpaca connection was made. Alpaca WebSocket behavior is verified with
`MockWebServer`; live Alpaca behavior cannot be claimed without an eligible
account and credentials.

## APK installation verification

The APK was inspected with `aapt` and `apksigner`:

- Package: `com.mag7pulse.tracker`
- Version: 1.1 (2)
- Signature: valid APK Signature Scheme v2, Android Debug key
- Launch activity: `com.mag7pulse.tracker.MainActivity`

No physical Android phone or emulator was attached to this environment.
**Installation on hardware was not tested.** The command for a connected
device is:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Release handling

- The original v1.0 release and its assets were preserved.
- The v1.1 prerelease is created only after the tests and APK build passed.
- Assets: debug APK, complete project ZIP, `BUILD_REPORT.md`, `TEST_RESULTS.md`.
- The original `BUILD_REPORT.pdf` and `Mag7Pulse-Android-Complete.zip` are
  retained in the repository.

## Known $0 limitations

- IEX is a single venue (~2.5% of US volume), not full-market consolidated.
- Free Alpaca REST is 15-minute delayed; only the IEX WebSocket is real-time.
- Free Alpaca overnight data is indicative/15-minute delayed.
- Yahoo/Stooq are unofficial/delayed and may be blocked or rate-limited.
- Extended-hours coverage is best-effort; `NOT AVAILABLE` is a valid result.
- Background real-time streaming and guaranteed timely notifications are not
  possible with the free configuration.
- No paid subscription, paid hosting or backend was used.
