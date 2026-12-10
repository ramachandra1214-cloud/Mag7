# Mag Pulse 1.6.2 — Test Results

- Branch: `v1.6.2-stability-ui-rework`
- Version: `1.6.2` (versionCode `9`)
- Package: `com.mag7pulse.tracker`
- APK: `app/build/outputs/apk/debug/app-debug.apk`
- APK SHA-256: `53305b85ff853265e13a7c937a6fceb2bd1ceb6b5943e1c68ca8380dd678890b`
- APK size: `9,100,225` bytes (8.7 MiB)

## Commands

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:$PATH

./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon --console=plain
```

Result: **BUILD SUCCESSFUL**.

## Offline suite

**229 tests, 0 failures, 0 errors, 6 skipped.**

The six skipped tests are the opt-in live-network and audit tests. The normal
suite is deterministic and does not require network access.

## v1.6.2 verification

| Requirement | Evidence |
| --- | --- |
| Only the eight specified tickers | `UiFormatTest.eightTickersAreExact`, `RepositoryTest.onlyEightTickers`, `TickerOrderTest.defaultOrderContainsAllEightSymbols` |
| CALL / PUT / WAIT calculations | `SignalEngineTest`, `AnalysisEngineTest`, `RepositoryTest` and the existing engine audit tests |
| Stooq CSV parsing | `RepositoryTest.stooqCsvParsesAllEight`, `RepositoryTest.stooqCsvSkipsInvalidRows`, `RepositoryTest.stooqDailyPicksPreviousCompletedDay` |
| Stooq live endpoint | Attempted from the build host; returned HTTP 404. The app falls through to Yahoo. Parser/fallback path is unit-tested. |
| Yahoo live provider | `LiveProviderIntegrationTest.liveFetchCoversAllEightTickersWithAnalysis` ran with `MAG7_LIVE_TEST=1`: 8/8 tickers returned real Yahoo prices and completed daily levels. |
| Mock fallback | `QuoteRetentionTest` plus emulator screenshots show `MOCK DATA FALLBACK`, WAIT-only signals and no fabricated CALL/PUT. |
| Accurate quality labels | `QuoteRetentionTest.mockFallbackIsUsedOnlyWhenNoLastValidQuoteExists`, `QuoteRetentionTest.mockFallbackIsClearlyLabelledAndNeverSignals`, `HomePresentationTest` |
| 30-second foreground refresh | `RefreshControllerTest.autoRefreshRunsEveryThirtySecondsAndTracksActive` |
| WorkManager background check | `PollWorker` scheduled as unique 15-minute periodic work with a network constraint in `MainActivity` |
| Notification permission | `POST_NOTIFICATIONS` requested on Android 13+ in `MainActivity`; manifest contains the permission |
| Duplicate notification prevention | `SignalChangeTrackerTest.firstSightAndRepeatedSignalDoNotNotify`, `duplicateTransitionIsSuppressed`, `differentTickersNeverSharePreviousOrHistory` |
| Detail screen and chart | Emulator detail screen opened; `PriceChart` renders the unavailable state when no candle data exists. Chart parser tests pass. |
| History for selected ticker | `SignalHistoryPresentationTest.lastFiveAreNewestFirstAndBelongToSelectedTicker` |

## Live provider run (host JVM)

```bash
MAG7_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*LiveProviderIntegrationTest.liveFetchCoversAllEightTickersWithAnalysis' \
  --no-daemon --console=plain
```

Result: **1 test, 0 failures**.

All eight symbols returned Yahoo regular-session prices and previous-day
levels. The market was closed at test time, so freshness was correctly
reported as `STALE` with `Regular session is closed`; no CALL/PUT was produced
from stale data.

Example values from the run:

```
AAPL 341.43  MSFT 441.60  NVDA 125.57  AMZN 249.89
META 649.34  GOOGL 271.98 TSLA 347.87  SPY 703.50
```

## Release

- Prerelease: https://github.com/ramachandra1214-cloud/Mag7/releases/tag/v1.6.2-debug
- APK asset: https://github.com/ramachandra1214-cloud/Mag7/releases/download/v1.6.2-debug/MagPulse-Android-v1.6.2-debug.apk
- Project ZIP asset: https://github.com/ramachandra1214-cloud/Mag7/releases/download/v1.6.2-debug/MagPulse-Android-v1.6.2-Project.zip
- The release APK was downloaded and its SHA-256 matched the local build.

## APK inspection

```text
package: name='com.mag7pulse.tracker' versionCode='9' versionName='1.6.2'
sdkVersion:'26'
targetSdkVersion:'34'
application-label:'Mag Pulse'
uses-permission: android.permission.INTERNET
uses-permission: android.permission.POST_NOTIFICATIONS
```

`apksigner verify --verbose` reports **Verifies** with APK Signature Scheme v2
(debug key).

## Emulator verification

- AVD: `mag7_api34` (x86_64, API 34), software rendering.
- APK installed with `adb install -r`; package launched as
  `com.mag7pulse.tracker/.MainActivity`.
- Home screen showed eight tickers: AAPL, MSFT, NVDA, AMZN, META, GOOGL, TSLA,
  SPY.
- With emulator networking unavailable, all rows correctly showed
  `MOCK DATA FALLBACK`, `WAIT`, and `8 ticker(s) failed`.
- Detail screen opened and showed the mock-fallback explanation, current WAIT
  signal and unavailable chart state.
- No physical Android phone was attached, so physical-device install and
  notification delivery were not tested.
