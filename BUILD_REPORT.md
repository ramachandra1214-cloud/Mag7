# Mag Pulse 1.6.2 — Build Report

Status: **debug APK built, inspected, signed, installed on an x86_64 Android
emulator and exercised.** No physical Android phone was attached.

## Project and isolation

- Project: Mag Pulse (Mag7Pulse)
- Repository: `ramachandra1214-cloud/Mag7`
- Branch: `v1.6.2-stability-ui-rework`
- Package: `com.mag7pulse.tracker`
- User-facing name: **Mag Pulse**
- Version: `1.6.2`, versionCode `9`
- No files in the AURA repository were read, modified or committed.
- Existing v1.6.1 APK, release tags and history are preserved.

## Baseline inspection

The supplied project is a Kotlin/Jetpack Compose Android app using MVVM,
StateFlow, Coroutines, WorkManager, Room-adjacent local stores and optional
Alpaca integration. The original Muse ZIP defined exactly eight tickers:
AAPL, MSFT, NVDA, AMZN, META, GOOGL, TSLA and SPY.

The working project had drifted to an eleven-instrument watchlist and had
regressed mock-fallback labelling: retained mock rows became `STALE` instead of
remaining `MOCK DATA`. The detail screen also claimed “Showing the last valid
quote” for mock data that had no live quote.

## What was fixed

- Restored the watchlist to the eight specified tickers only; removed VEEV, GLD
  and SLV from the default list and updated all ticker-dependent tests.
- Preserved the `MOCK DATA` quality label when a retained mock quote becomes
  stale, so the home banner and row status stay accurate.
- Changed the detail status to `MOCK DATA fallback — no live provider quote`
  instead of claiming a last valid quote.
- Widened the ticker column so `GOOGL` renders on one line on a 320 dp screen.
- Added Yahoo host failover: `query2.finance.yahoo.com` first, then
  `query1.finance.yahoo.com`. `query1` was returning HTTP 429/401 from the
  build host while `query2` returned valid chart JSON.
- Added a Stooq batch quote attempt before Yahoo. Stooq returned HTTP 404 from
  the build host, so the app falls through to Yahoo; Stooq parsing and fallback
  remain unit-tested.
- Added a regression test proving retained mock quotes keep the mock label.
- Updated README, test report and build report for v1.6.2.

## Build commands and results

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:/opt/android-sdk/platform-tools:$PATH

./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon --console=plain
```

- Tests: **229 tests, 0 failures, 0 errors, 6 skipped** (opt-in live/audit tests).
- Build: **BUILD SUCCESSFUL**.
- APK: `app/build/outputs/apk/debug/app-debug.apk`
- Size: `9,100,225` bytes (8.7 MiB)
- SHA-256: `53305b85ff853265e13a7c937a6fceb2bd1ceb6b5943e1c68ca8380dd678890b`
- `aapt dump badging`: package `com.mag7pulse.tracker`, versionCode `9`,
  versionName `1.6.2`, minSdk `26`, targetSdk `34`.
- `apksigner verify`: **Verifies**, APK Signature Scheme v2, debug key.

## Live provider verification

A host-JVM opt-in test fetched all eight tickers through the real Yahoo path:

```bash
MAG7_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*LiveProviderIntegrationTest.liveFetchCoversAllEightTickersWithAnalysis' \
  --no-daemon --console=plain
```

Result: **1 test, 0 failures**. All eight symbols returned real prices and
previous-day support/resistance levels. The market was closed, so the app
correctly marked the quotes `STALE` and produced WAIT rather than CALL/PUT.

Stooq's public CSV endpoint returned HTTP 404 from the build host on repeated
attempts (including `stooq.com` and `stooq.pl`). The app therefore cannot claim
a successful live Stooq response; its parser, daily parser and fallback path
are covered by unit tests.

## Emulator verification

- AVD `mag7_api34`, x86_64 API 34, software rendering.
- APK installed with `adb install -r`; launch succeeded with
  `topResumedActivity=com.mag7pulse.tracker/.MainActivity`.
- Home screen showed eight tickers and the `8 tickers` header.
- Emulator networking was unavailable (`Network is unreachable`), so all rows
  correctly showed `MOCK DATA FALLBACK`, `WAIT`, and the banner
  `No provider data. Showing MOCK DATA fallback.`
- Detail screen opened and showed the mock-fallback explanation, WAIT signal
  and unavailable chart state.
- The 30-second foreground loop and WorkManager 15-minute background worker are
  present and covered by tests. Notification permission is requested on
  Android 13+ and duplicate prevention is unit-tested.
- **No physical phone was attached, so physical-device installation and
  notification delivery were not tested.**

## Release

- Prerelease: https://github.com/ramachandra1214-cloud/Mag7/releases/tag/v1.6.2-debug
- APK: https://github.com/ramachandra1214-cloud/Mag7/releases/download/v1.6.2-debug/MagPulse-Android-v1.6.2-debug.apk
- Project ZIP: https://github.com/ramachandra1214-cloud/Mag7/releases/download/v1.6.2-debug/MagPulse-Android-v1.6.2-Project.zip
- The downloaded APK was re-checked: SHA-256 matched and package metadata was
  `com.mag7pulse.tracker`, versionCode `9`, versionName `1.6.2`.

## Deliverables

- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Complete Android Studio project: this repository/branch
- Project ZIP: generated alongside the release asset
- Install instructions: `README.md`
- Test evidence: `TEST_RESULTS.md`
- Build evidence: this file
