# Mag Pulse 1.6.2 — stability and UI rework

Mag Pulse is an informational Android market monitor for the Magnificent 7 plus
the S&P 500 ETF. **It is not financial advice. It does not place trades,
connect to a brokerage account, give options instructions or guarantee that any
price level will hold.**

- Display name: **Mag Pulse**
- Package: `com.mag7pulse.tracker`
- Version: **1.6.2** (versionCode **9**)
- Branch: `v1.6.2-stability-ui-rework`
- Repository: `ramachandra1214-cloud/Mag7`
- Kotlin, Jetpack Compose + Material 3, MVVM, StateFlow, Coroutines, WorkManager
- minSdk 26, targetSdk 34, compileSdk 34
- Watchlist (only these eight): AAPL, MSFT, NVDA, AMZN, META, GOOGL, TSLA, SPY

## Download

- Debug APK: https://github.com/ramachandra1214-cloud/Mag7/releases/download/v1.6.2-debug/MagPulse-Android-v1.6.2-debug.apk
- Complete project ZIP: https://github.com/ramachandra1214-cloud/Mag7/releases/download/v1.6.2-debug/MagPulse-Android-v1.6.2-Project.zip
- Release page: https://github.com/ramachandra1214-cloud/Mag7/releases/tag/v1.6.2-debug
- APK SHA-256: `53305b85ff853265e13a7c937a6fceb2bd1ceb6b5943e1c68ca8380dd678890b`

## v1.6.2 changes

This release tightens the home screen and the detail screen without changing the
daily signal rule, provider fallback order or refresh cadence.

- The watchlist is limited to the eight specified instruments: the Magnificent 7
  plus SPY. VEEV, GLD and SLV are removed from the default list.
- Mock fallback rows stay labelled `MOCK DATA` even when their retained
  timestamp is stale; they never borrow a stale real-data label.
- The detail screen says `MOCK DATA fallback — no live provider quote` instead of
  claiming a last valid quote exists.
- Ticker rows widen the symbol column so `GOOGL` stays on one line on narrow
  screens.
- Yahoo requests try `query2.finance.yahoo.com` first, then
  `query1.finance.yahoo.com`, so one rate-limited edge host does not fail every
  ticker.
- Stooq batch quotes are attempted first; Yahoo remains the primary source for
  levels, candles and intraday analysis.

## v1.6.1 changes

This release was a UI and signal-history presentation update. It did not change
the daily signal engine, thresholds, provider routing, freshness policy, refresh
cadence or notification rules.

### Clean home page

Each home row shows only:

- Ticker symbol.
- Latest displayed price.
- Current CALL/PUT/WAIT signal.
- Provider/source.
- Data quality and freshness/status.

The home page no longer shows:

- WAIT explanations.
- Failed-condition lists.
- Threshold details.
- Intraday analysis blocks.
- Support/resistance details.
- Historical signal records.
- Repeated diagnostics.

The full WAIT explanation and technical detail remain available after tapping
the ticker.

### Stock detail screen

Tapping a row opens the existing detail screen with:

- Current ticker, price, current signal, provider, timestamp and freshness.
- The existing signal-engine explanation, including actual failed conditions,
  values and thresholds for WAIT.
- Daily analysis, intraday analysis, reference levels, chart and research.
- **Last 5 Signal Changes** for the selected ticker only.

Each history row shows:

- Date and time of the transition.
- Previous signal.
- New signal.
- Price recorded at the transition.
- Provider/source.
- Quality and freshness.
- The existing transition explanation.

Rows are sorted by transition timestamp, newest first. Only five rows are shown
in the detail default view. If fewer exist, only available rows are shown. If
none exist, the screen displays exactly:

`No recorded signal changes yet.`

Older records remain in local storage; the five-row limit is a display limit,
not a storage deletion rule.

## Signal history recording

The existing v1.6 tracker and SharedPreferences store are reused.

- History is separate per ticker.
- A record is created only when a validated signal genuinely changes.
- Supported transitions include CALL → WAIT, WAIT → CALL, PUT → WAIT,
  WAIT → PUT, CALL → PUT and PUT → CALL.
- Unchanged signals do not create records.
- Routine refreshes do not duplicate records.
- Price movement alone does not create a record.
- Missing, stale, unavailable, invalid or incomplete data does not create a
  record.
- Records persist locally across app restarts.
- v1.6.1 adds the transition price and freshness to newly recorded events.
- Old records without a stored price remain readable and show `—`; no price is
  reconstructed or invented.
- The current signal is shown separately under **CURRENT SIGNAL**; historical
  rows show the previous → new transition.

## Market data and engine preservation

Unchanged from v1.6:

- Daily CALL/PUT/WAIT thresholds and calculations.
- Daily signal engine.
- Stooq batch quote attempt, then Yahoo daily integration.
- Yahoo 1m, 5m and 15m intraday handling.
- Session-bound filtering.
- Per-ticker source fallback.
- Alpaca IEX validation and optional use.
- SIP separation and delayed-data handling.
- Stale-data protection.
- 30-second foreground refresh and 60-second timeout.
- 15-minute WorkManager background minimum.
- Signal-change detection rules and notification behavior.

Not present:

- Mixed IEX and SIP data.
- Delayed data labelled LIVE.
- Automatic trading, brokerage integration or order paths.
- Options contract recommendations or trading instructions.

## Data sources and labels

| Source | Use | Label |
| --- | --- | --- |
| Yahoo Finance chart | Daily and regular quote, 1m candles | `Yahoo — delayed`, `DELAYED` |
| Yahoo Finance history | 5m/15m candles and completed daily levels | `Yahoo 5m/15m — delayed` |
| Alpaca IEX | Optional validated intraday analysis | `Alpaca IEX — partial-market real-time` |
| Alpaca SIP | 14D/30D research only | `SIP consolidated — delayed at least 15 minutes` |
| Stooq | Batch regular-session quote attempt | `Stooq — delayed`, `DELAYED` |
| MOCK DATA | Labelled fallback when no provider returns a valid quote | `MOCK DATA`, `MOCK DATA FALLBACK` |
| No data | Placeholder before the first result | `UNAVAILABLE` with a reason |

Yahoo, Stooq and SIP are never labelled `LIVE`. Only validated IEX data can be
labelled `REALTIME`, and the label always says “partial-market”.

### Mock fallback

When Stooq and Yahoo both fail for a ticker, the app shows a deterministic mock
quote and labels it `MOCK DATA` / `MOCK DATA FALLBACK`. It does not produce a
CALL or PUT from mock data; the signal is WAIT. If a previous valid quote
exists, that quote is retained with a stale/failed-refresh label instead of
being replaced by mock data. Mock and real data are never mixed in one row.

## Build and test

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:/opt/android-sdk/cmake/3.22.1/bin:$PATH

./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

Opt-in live/audit tests:

```bash
MAG7_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest --tests '*LiveProviderIntegrationTest' --no-daemon --console=plain
MAG7_AUDIT=1 ./gradlew :app:testDebugUnitTest --tests '*EngineAuditIntegrationTest' --no-daemon --console=plain
```

## Install

1. Install `dist/MagPulse-Android-v1.6.2-debug.apk` with `adb install -r ...` or a
   file manager.
2. Allow notifications on Android 13+.
3. No brokerage account or API key is required. Alpaca credentials are optional
   and stored only in Android Keystore when requested.
4. The package name is unchanged, so installing over v1.5/v1.6 preserves app
   data, including local signal history and saved order.

## Release status and limitations

- The debug APK is built from this project and is published as a GitHub
  prerelease asset.
- **No physical-device installation or notification delivery was tested.** No
  Android device was attached; the APK was installed and exercised on an x86_64
  Android emulator.
- Alpaca IEX/SIP live access was not tested because no credentials are
  available. Offline feed separation and SIP delay tests pass.
- Yahoo is an external service without an SLA; the app reports delayed, stale
  and unavailable states rather than inventing prices.
- Stooq returned HTTP 404 from the build host during verification, so its live
  parser and fallback path are unit-tested but could not be verified against a
  successful Stooq response. Yahoo `query2` was verified live from the host.
- The signal is a deterministic heuristic, not a prediction. History records
  are informational only and are not trading instructions.
