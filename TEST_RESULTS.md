# Mag Pulse 1.6.1 — Test Results

Branch: `v1.6.1-signal-history-ui`
Commit: `9d71862`
Version: `1.6.1` (versionCode `8`)
Package: `com.mag7pulse.tracker`

## Commands

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:$PATH

./gradlew :app:testDebugUnitTest --rerun-tasks --no-daemon --console=plain
```

## Offline suite

**218 tests, 0 failures, 0 errors, 6 skipped.**

The six skipped tests are the opt-in live-network and audit tests. The normal
suite remains deterministic and does not require Yahoo access.

## New v1.6.1 coverage

| Requirement | Test coverage |
| --- | --- |
| Home page does not show long WAIT explanations | `HomePresentationTest.homeSummaryContainsOnlyCompactFields` |
| Home page uses compact fields only | `HomePresentationTest` |
| Tapping/selecting a ticker resolves that ticker's detail | `HomePresentationTest.selectingTickerResolvesOnlyThatDetailQuote` |
| WAIT explanation remains available for detail | `HomePresentationTest.waitExplanationIsAvailableForTheDetailScreen` |
| Detail history is per selected ticker | `SignalHistoryPresentationTest.historyIsIndependentPerTicker` |
| CALL → WAIT | `SignalChangeTrackerTest.everyTransitionProducesOneEvent` |
| WAIT → PUT | `SignalChangeTrackerTest.everyTransitionProducesOneEvent` |
| PUT → WAIT | `SignalChangeTrackerTest.everyTransitionProducesOneEvent` |
| Unchanged signals do not create history | `SignalChangeTrackerTest.firstSightAndRepeatedSignalDoNotNotify` |
| Repeated refreshes do not duplicate | `SignalChangeTrackerTest.duplicateTransitionIsSuppressed` |
| Different tickers never share history | `SignalChangeTrackerTest.differentTickersNeverSharePreviousOrHistory` |
| Latest five newest first | `SignalHistoryPresentationTest.lastFiveAreNewestFirstAndBelongToSelectedTicker` |
| Fewer than five | `SignalHistoryPresentationTest.fewerThanFiveAndEmptyHistoryAreDisplayedWithoutFabrication` |
| Empty history message | `SignalHistoryPresentationTest` and `SignalHistoryPresentation.EMPTY_MESSAGE` |
| Persistence format survives restart | `SignalChangeTrackerTest.eventJsonRoundTripsWithoutPersonalData` and the existing `historyAndPreviousSurviveNewTrackerInstance` |
| Missing/stale/invalid data cannot create transitions | `SignalChangeTrackerTest.unavailableOrInvalidQuoteCannotCreateEvent`, `staleQuoteDoesNotCreateEventOrReplacePrevious` |
| Current signal distinguished from history | Detail `CURRENT SIGNAL` heading plus `Last 5 Signal Changes` rows; `HomePresentationTest` current-signal check |
| Transition price/source/quality recorded | `SignalChangeTrackerTest.recordedEventCarriesTransitionPriceAndFreshness` |
| Old records without price remain readable | `SignalHistoryPresentationTest.legacyEventWithoutPriceOrFreshnessLoadsAsUnknownPrice` |

## Existing tests

All existing tests were retained. The suite still covers the daily engine,
thresholds, Yahoo/Stooq parsers, Yahoo intraday, Alpaca separation, freshness,
session bounds, refresh timeout, notifications, repository, UI formatting and
watchlist behavior.

## Opt-in live verification

These tests were already run in v1.6 and were not changed by v1.6.1:

```bash
MAG7_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest --tests '*LiveProviderIntegrationTest' --no-daemon --console=plain
MAG7_AUDIT=1 ./gradlew :app:testDebugUnitTest --tests '*EngineAuditIntegrationTest' --no-daemon --console=plain
```

Recorded results: **2 live tests passed** and **2 audit tests passed** in the
v1.6 baseline. v1.6.1 does not modify the engine, so those results remain the
baseline evidence.

## APK build

```bash
./gradlew :app:assembleDebug --no-daemon --console=plain
```

Result: **BUILD SUCCESSFUL**.

APK: `app/build/outputs/apk/debug/app-debug.apk`
- Size: **8,813,448 bytes**
- SHA-256: `0675ec869b44ca51a2ebc0353a14da6dfcf4289356dbd724e703ad4d8dc6bb32`
- Package: `com.mag7pulse.tracker`
- versionCode: `8`
- versionName: `1.6.1`
- minSdk: `26`
- targetSdk: `34`
- Launcher: `com.mag7pulse.tracker.MainActivity`

## Not tested

- Physical-device installation, launch, notification delivery and WorkManager
  scheduling. No device was attached.
- Live Alpaca IEX/SIP requests. No credentials are available.
- Live Stooq requests. The endpoint is blocked and is not used in production.

No result here should be read as proof that a physical phone installation
succeeded.
