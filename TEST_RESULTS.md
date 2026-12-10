# Mag Pulse 1.6 — Test Results

Branch: `v1.6-yahoo-intraday-branding`
Version: `1.6` (versionCode `7`)
Package: `com.mag7pulse.tracker`

## Commands

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:$PATH

./gradlew :app:testDebugUnitTest --no-daemon --console=plain
```

## Offline suite

**204 tests, 0 failures, 0 errors, 6 skipped.**

The 6 skipped tests are the opt-in live-network and audit tests. They are skipped
by default so the normal suite is deterministic and does not depend on Yahoo.

## v1.6 test coverage

| Area | Test file / tests |
| --- | --- |
| Freshness boundaries, missing timestamp, stale cannot signal | `FreshnessPolicyTest` |
| Yahoo 1m extraction, 5m fallback, insufficient data, incomplete candle, labels | `YahooIntradaySourceTest` |
| No Alpaca, valid IEX preference, per-ticker fallback, batch failure, both unavailable, no provider mixing, daily independence | `IntradayCoordinatorTest` |
| WAIT stale/unavailable, actual failed values, all six transitions | `WaitExplanationTest` |
| Provider labels and IEX/SIP separation | `ProviderLabelTest` |
| Refresh timeout and partial-failure timestamp | `RefreshTimeoutTest` |
| Signal transitions, duplicates, first sight, stale suppression, failed refresh, persistence, history cap, JSON, disabled delivery | `SignalChangeTrackerTest` |
| Intraday enrichment does not rewrite daily signal/support/resistance | `DailyIndependenceTest` |

Existing tests for the daily engine, Yahoo/Stooq parsers, Alpaca client, chart,
notifier, settings, repository, session and UI formatting continue to run.

## Live Yahoo verification

Command:

```bash
MAG7_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest --tests '*LiveProviderIntegrationTest' --no-daemon --console=plain
```

Result: **2 tests passed, 0 failures**.

Observed on 2026-12-10 during the US regular session:

- All 11 tickers returned a Yahoo regular quote and an intraday analysis.
- Used timeframe was 1m for all 11.
- Completed 1m bar counts: 274–278.
- Live 5m candles: 57 per ticker.
- Live 15m candles: 124 per ticker.
- In the final live run, provider ages were 0.3–8.3 seconds and every quote was `DELAYED` (none stale).
- In an earlier live run, VEEV reached **65.7 seconds**.
- One ticker (VEEV) was initially marked `STALE` at the proposed 60-second
  regular threshold. That threshold was too aggressive for measured Yahoo
  behavior, so the regular threshold was changed to **120 seconds**.
- After the change, healthy measured quotes at 65.7 seconds are `DELAYED`, not
  `STALE`.
- No provider response was labelled `LIVE`.
- No Yahoo intraday response was labelled real-time.

The live run also showed a broad market-down day: the daily engine produced
WAIT for all 11 at that observation. This is reported as observed behavior, not
as a claim that the engine is always right.

## Signal audit

Command:

```bash
MAG7_AUDIT=1 ./gradlew :app:testDebugUnitTest --tests '*EngineAuditIntegrationTest' --no-daemon --console=plain
```

Result: **2 tests passed, 0 failures**.

Aggregate audit output for the run:

- Multi-timeframe audit: 649 bars, 378 candidates, 34 signals.
- Daily-only audit: 2,750 bars, 1,585 candidates, 54 signals.
- Rejection reasons remained dominated by confidence and distance.
- No engine threshold was changed in v1.6.

See `SIGNAL_AUDIT.md` for the full v1.6 audit section and the existing v1.3
analysis.

## APK build test

```bash
./gradlew :app:assembleDebug --no-daemon --console=plain
```

Result: **BUILD SUCCESSFUL**.

APK: `app/build/outputs/apk/debug/app-debug.apk`
- 8,813,728 bytes
- SHA-256 `3b3dd02a61df381acfcfa148a814f8a7abd44d0d04eb6412dedf6ec83c1e529d`
- `aapt dump badging`: `com.mag7pulse.tracker`, versionCode 7, versionName 1.6
- `apksigner verify`: debug certificate valid

## Not tested

- Physical-device installation, launch, notification delivery and WorkManager
  scheduling. No device was attached.
- Live Alpaca IEX/SIP requests. No credentials are available.
- Live Stooq requests. The endpoint is blocked by browser verification and is
  not used in production.

No result in this document should be read as proof that a physical phone
installation succeeded.
