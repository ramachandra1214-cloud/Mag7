# Mag Pulse 1.6.3 — Build Report

Status: **debug APK built, inspected, signed and installed on an x86_64 Android
emulator.** No physical Android phone was attached.

## Project and isolation

- Project: Mag Pulse (Mag7Pulse)
- Repository: `ramachandra1214-cloud/Mag7`
- Branch: `v1.6.3-dynamic-watchlist`
- Package: `com.mag7pulse.tracker`
- User-facing name: **Mag Pulse**
- Version: `1.6.3`, versionCode `10`
- No files in the AURA repository were read, modified or committed.
- Existing v1.6.2/v1.6.1/v1.6/v1.5 APKs, release tags and git history are
  preserved.

## What was implemented and fixed

- Expanded the default watchlist from eight to eleven symbols: AAPL, MSFT,
  NVDA, AMZN, META, GOOGL, TSLA, SPY, VEEV, GLD and SLV.
- Added a dynamic watchlist repository with persisted custom symbols, order
  persistence and a reset that restores defaults without deleting custom
  symbols.
- Added the **Add Ticker** screen with format validation, duplicate detection,
  cancel and back handling.
- Added per-symbol detail navigation, signal history and diagnostics for
  user-added symbols.
- User-added symbols do not use mock data. A failed lookup remains `NO DATA`
  with the provider error; default symbols keep the labelled mock fallback.
- Pinned the **+** action to the top-right with an overlay so it remains
  visible while the refresh spinner is active and when the header row is under
  width pressure.
- Moved the exchange-timezone initialization off the main startup path
  (`Repository.NEW_YORK` and `YahooData.NY` are now lazy) to avoid a cold-start
  stall on slow/software-rendered devices.
- Updated version metadata, README, test report and this build report.
- Replaced `TickerOrderTest` with `WatchlistTest`; updated repository,
  diagnostics, live-provider and backtest tests for eleven symbols.

## Build commands and results

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:$PATH

./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon --console=plain
```

- Tests: **236 tests, 0 failures, 0 errors, 6 skipped** (opt-in live/audit
  tests).
- Build: **BUILD SUCCESSFUL**.
- APK: `app/build/outputs/apk/debug/app-debug.apk`
- Size: `9,132,407` bytes
- SHA-256: `75eed5c9966ab8e365c6bec064a91e4dff48d27991425a32269bb4923152ef59`
- `aapt dump badging`: package `com.mag7pulse.tracker`, versionCode `10`,
  versionName `1.6.3`, minSdk `26`, targetSdk `34`.
- `apksigner verify`: **Verifies**, APK Signature Scheme v2, debug key.

## Emulator verification

- AVD `mag7_v163`, x86_64 API 34, software rendering (`-accel off`).
- APK installed with `adb install -r`; launch reached
  `topResumedActivity=com.mag7pulse.tracker/.MainActivity`.
- The home screen rendered the eleven default tickers, the `11 tickers`
  header, the **+** action, `MOCK DATA` / `MOCK DATA FALLBACK` rows and the
  banner `No provider data. Showing MOCK DATA fallback.`
- The emulator's software-rendered Compose layout was slow enough to trigger
  Android ANR dialogs during cold start, and its headless touch input mapper
  was disabled. Interactive Add Ticker verification on this emulator was
  therefore not reliable. Add/remove/persist/order/reset logic is covered by
  `WatchlistTest`; the Add Ticker composable compiles in the release APK.
- **No physical phone was attached, so physical installation and notification
  delivery were not tested.**

## Provider verification

- Yahoo chart endpoints (`query1` and `query2`) returned HTTP 429
  (`Edge: Too Many Requests`) from the build host during this run.
- Stooq's public CSV endpoint returned HTTP 404 from the build host.
- The app therefore correctly exercised its mock fallback on the emulator.
- Stooq CSV/daily parsing and Yahoo JSON parsing are covered by unit tests;
  the live-provider and audit tests remain opt-in and were skipped in the
  normal suite.
- A previous v1.6.2 host-JVM run verified Yahoo live prices for all eight
  original symbols. The provider code is unchanged; a successful live run for
  all eleven symbols could not be repeated while Yahoo was rate-limiting this
  host.
- Alpaca IEX/SIP live access was not tested because no credentials are
  available. Offline feed separation and SIP delay tests pass.

## Release

- Prerelease: https://github.com/ramachandra1214-cloud/Mag7/releases/tag/v1.6.3-debug
- APK: https://github.com/ramachandra1214-cloud/Mag7/releases/download/v1.6.3-debug/MagPulse-Android-v1.6.3-debug.apk
- Project ZIP: https://github.com/ramachandra1214-cloud/Mag7/releases/download/v1.6.3-debug/MagPulse-Android-v1.6.3-Project.zip

## Deliverables

- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Complete Android Studio project: this repository/branch
- Project ZIP: `MagPulse-Android-v1.6.3-Project.zip`
- Install instructions: `README.md`
- Test evidence: `TEST_RESULTS.md`
- Build evidence: this file
