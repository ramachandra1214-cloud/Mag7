# Mag Pulse 1.6.3 — Test Results

- Branch: `v1.6.3-dynamic-watchlist`
- Version: `1.6.3` (versionCode `10`)
- Package: `com.mag7pulse.tracker`
- APK: `app/build/outputs/apk/debug/app-debug.apk`
- APK SHA-256: `75eed5c9966ab8e365c6bec064a91e4dff48d27991425a32269bb4923152ef59`
- APK size: `9,132,407` bytes

## Commands

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:$PATH

./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon --console=plain
```

Result: **BUILD SUCCESSFUL**.

## Offline suite

**236 tests, 0 failures, 0 errors, 6 skipped.**

The six skipped tests are the opt-in live-network and audit tests. The normal
suite is deterministic and does not require network access.

## v1.6.3 verification

| Requirement | Evidence |
| --- | --- |
| Eleven default tickers | `WatchlistTest.defaultWatchlistContainsAllElevenSymbols`, `RepositoryTest.onlyElevenDefaultTickers` |
| User-added symbols | `WatchlistTest.addingValidTickerNormalizesAndAppendsIt`, `duplicateDefaultOrAddedSymbolIsRejected`, `emptyAndInvalidSymbolsAreRejected` |
| Added symbol persistence | `WatchlistTest.addedTickerPersistsAcrossRepositoryRecreation` |
| Reset keeps added symbols | `WatchlistTest.resetRestoresDefaultOrderButKeepsAddedSymbols` |
| Move keeps custom symbol | `WatchlistTest.movingKeepsCustomSymbolAndOrderStable` |
| No mock for custom symbols | `WatchlistTest.userAddedSymbolWithoutProviderDataGetsNoMockQuote` |
| Mock fallback for defaults | `WatchlistTest.defaultSymbolStillHasExplicitMockFallback`, `QuoteRetentionTest` |
| Independent detail/history/diagnostics | `WatchlistTest.diagnosticsCanTrackAnAddedSymbolIndependently`, `signalHistoryIsIndependentForAnAddedSymbol`, `everyWatchlistSymbolHasAnIndependentDetailNavigationTarget` |
| CALL / PUT / WAIT calculations | `SignalTest`, `AnalysisEngineTest`, `RepositoryTest`, `EngineAuditIntegrationTest` (opt-in) |
| Stooq CSV parsing | `RepositoryTest.stooqCsvParsesSampleRows`, `stooqCsvSkipsInvalidRows`, `stooqDailyPicksPreviousCompletedDay` |
| Yahoo parsing | `RepositoryTest.yahooLiveParsesRegularPreAfterAndOvernight`, `yahooRejectsInvalidPayloads`, `yahooDailyPicksPreviousCompletedDay` |
| Accurate quality labels | `QuoteRetentionTest`, `ProviderLabelTest`, `HomePresentationTest` |
| 30-second foreground refresh | `RefreshControllerTest.autoRefreshRunsEveryThirtySecondsAndTracksActive` |
| WorkManager background check | `PollWorker` scheduled as unique 15-minute periodic work with a network constraint in `MainActivity` |
| Notification permission | `POST_NOTIFICATIONS` requested on Android 13+ in `MainActivity`; manifest contains the permission |
| Duplicate notification prevention | `SignalChangeTrackerTest.firstSightAndRepeatedSignalDoNotNotify`, `duplicateTransitionIsSuppressed`, `differentTickersNeverSharePreviousOrHistory` |
| Detail screen and chart | `PriceChart` renders the unavailable state when no candle data exists; chart parser tests pass |
| History for selected ticker | `SignalHistoryPresentationTest.lastFiveAreNewestFirstAndBelongToSelectedTicker` |

## Live provider run

Yahoo and Stooq were attempted from the build host during this run:

```text
https://query1.finance.yahoo.com/v8/finance/chart/MSFT -> HTTP 429
https://query2.finance.yahoo.com/v8/finance/chart/MSFT -> HTTP 429
https://stooq.com/q/l/?s=aapl.us&f=sd2t2ohlcv&h&e=csv -> HTTP 404
```

The app therefore exercised the labelled mock fallback on the emulator. The
opt-in live/audit tests were skipped in the normal suite. A previous v1.6.2
host-JVM run verified Yahoo live prices for all eight original symbols; the
provider code is unchanged. A successful live run for all eleven symbols could
not be repeated while Yahoo was rate-limiting this host.

## APK inspection

```text
package: name='com.mag7pulse.tracker' versionCode='10' versionName='1.6.3'
sdkVersion:'26'
targetSdkVersion:'34'
application-label:'Mag Pulse'
uses-permission: android.permission.INTERNET
uses-permission: android.permission.POST_NOTIFICATIONS
uses-permission: android.permission.WAKE_LOCK
uses-permission: android.permission.ACCESS_NETWORK_STATE
uses-permission: android.permission.RECEIVE_BOOT_COMPLETED
uses-permission: android.permission.FOREGROUND_SERVICE
```

`apksigner verify --verbose` reports **Verifies** with APK Signature Scheme v2
(debug key).

## Emulator verification

- AVD: `mag7_v163` (x86_64, API 34), software rendering.
- APK installed with `adb install -r`; package launched as
  `com.mag7pulse.tracker/.MainActivity`.
- Home screen rendered eleven tickers: AAPL, MSFT, NVDA, AMZN, META, GOOGL,
  TSLA, SPY, VEEV, GLD and SLV.
- The `11 tickers` header, **+** add action, `MOCK DATA` rows and the banner
  `No provider data. Showing MOCK DATA fallback.` were visible.
- The emulator's software-rendered Compose layout triggered Android ANR
  dialogs on cold start, and the headless touch input mapper was disabled.
  Interactive Add Ticker verification was therefore not reliable on this
  emulator. The Add Ticker screen and watchlist operations are covered by
  `WatchlistTest`; the APK contains the composable and compiles successfully.
- **No physical Android phone was attached, so physical installation and
  notification delivery were not tested.**

## Release

- Prerelease: https://github.com/ramachandra1214-cloud/Mag7/releases/tag/v1.6.3-debug
- APK asset: https://github.com/ramachandra1214-cloud/Mag7/releases/download/v1.6.3-debug/MagPulse-Android-v1.6.3-debug.apk
- Project ZIP asset: https://github.com/ramachandra1214-cloud/Mag7/releases/download/v1.6.3-debug/MagPulse-Android-v1.6.3-Project.zip
