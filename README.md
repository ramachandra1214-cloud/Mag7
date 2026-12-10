# Mag Pulse 1.5 — Consolidated Market Intelligence

Mag Pulse is an informational Android market monitor for the Magnificent 7 plus
four liquid instruments. **It is not financial advice. It does not place trades,
connect to a brokerage account, give options instructions or guarantee that any
price level will hold.**

- Official display name: **Mag Pulse**
- Package name: `com.mag7pulse.tracker` (unchanged for in-place upgrade)
- Version: **1.5** (versionCode **6**)
- Repository: `ramachandra1214-cloud/Mag7`
- Kotlin, Jetpack Compose + Material 3, MVVM, StateFlow, Coroutines, WorkManager
- minSdk 26, targetSdk 34, compileSdk 34
- Watchlist (11): AAPL, MSFT, NVDA, AMZN, META, GOOGL, TSLA, SPY, VEEV, GLD, SLV

The GitHub repository is still named `Mag7` for compatibility. Historical
documents may use “Mag 7 Pulse”; the v1.5 user-facing name is **Mag Pulse**.

## What v1.5 consolidates

v1.5 keeps the v1.3 daily signal engine and the v1.4 Alpaca/intraday/research
architecture, then restores the older detail-screen information and fixes the
reduced v1.4 watchlist experience.

### Restored from v1.3

- Daily signal explanation and contributing factors, including the decision
  diagnostics and factor scores.
- Daily price chart and previous completed-session high/low.
- Explicit last-update, provider and data-quality information.
- Extended-hours values only when a real timestamped price exists.
- Readable supporting evidence and reasons for caution.

### Retained and expanded from v1.4

- Alpaca IEX intraday analysis, with strict IEX/SIP separation.
- 14D/30D SIP historical research.
- Completed-candle confirmation, timeframe conflict reporting, freshness and
  per-symbol provider status.
- WorkManager background checks and notification deduplication.

### New in v1.5

- All **11** symbols are always represented, including unavailable placeholders.
- User-controlled ticker order with long-press drag and drop, persistent storage
  and **Reset to Default Order**.
- Visible manual refresh icon in the header, plus the existing footer refresh
  action. Manual and automatic refresh share one request gate.
- Prominent intraday alert banner on the main screen and ticker detail screen.
- Explicit `SUPPORT_APPROACHING`, `SUPPORT_BREAKDOWN`, `SUPPORT_RETEST` and
  `POSSIBLE_FALSE_BREAKDOWN` classifications.
- Calculated historical reference levels with method, period, source, timestamp
  and current/broken/retested/stale status.
- Official application name **Mag Pulse** in the launcher, manifest, header,
  settings, diagnostics and notifications.

## Watchlist and custom order

The default order is:

```text
AAPL, MSFT, NVDA, AMZN, META, GOOGL, TSLA, SPY, VEEV, GLD, SLV
```

To reorder:

1. Touch and hold a ticker row.
2. Drag upward or downward.
3. Drop it at the desired position.
4. The new order is saved immediately and survives app restarts, refreshes and
   provider response ordering.

Use **RESET ORDER** below the column header to return to the default order.
The order is stored as a stable symbol list in `SharedPreferences`; unknown or
duplicate symbols are removed and newly added default symbols are appended.
Ticker rows use stable symbol keys, and a completed drag does not open the
detail screen.

## Main screen

- All 11 tickers, including unavailable placeholders.
- Regular-session price and provider/quality/timestamp status.
- Daily CALL/PUT/WAIT signal.
- Independent intraday status and compact event label.
- Previous-day support and resistance.
- Visible manual refresh icon with spinner and last-successful-update footer.
- Intraday alert banner when a significant condition is present.
- Hold-and-drag reordering and reset control.

## Ticker detail screen

### Daily market information

- Current regular-session price.
- Daily CALL/PUT/WAIT badge, confidence, distance from support/resistance and
  data-quality/provider timestamp.
- Full daily analysis: regime, trend, momentum, volume, data quality, unavailable
  factors, supporting evidence, caution reasons, decision diagnostics, applied
  thresholds and factor scores.
- Open, day high, day low and previous close.
- Previous completed-session support/resistance.
- Daily chart of the last completed daily closes.
- Last successful update and provider.
- Valid, timestamped pre-market, after-hours and overnight prices only.

### Intraday Intelligence

- 1m, 5m and 15m analysis; primary completed timeframe is named.
- 5m, 10m, 15m and 30m price changes.
- EMA9/EMA20, RSI14, MACD histogram.
- Session VWAP, relative volume and ATR.
- Intraday high/low and intraday support/resistance references.
- Breakout, failed breakout, rejection and reversal state.
- Timeframe agreement or `TIMEFRAME CONFLICT`.
- Completed-candle confirmation and exclusion of incomplete candles.
- Provider, feed, bar timestamp, retrieval timestamp and freshness.
- Support monitor: level, source, actual price, percentage distance, first break,
  confirmation, retest, recovery and volume confirmation/insufficiency.

### Historical research

- Only the **14D** and **30D** tabs.
- Actual session count, bar count, first and last session dates.
- `INSUFFICIENT SAMPLE` warning when the requested window is incomplete.
- Realized volatility, average daily range, average/maximum 30-minute moves,
  average absolute moves and reversal frequency.
- Historical support/resistance references.
- Source and retrieval timestamp.
- No missing sessions or bars are filled or extrapolated.

## Intraday classifications and confirmation rules

The intraday engine is independent of the daily engine. The daily signal remains
CALL, PUT or WAIT and is never overwritten by an intraday classification.

| Classification | Rule |
|---|---|
| `SUPPORT_APPROACHING` | Price is above the applicable support, within 0.50%, and 5m or 15m movement is negative (or downward momentum is present). Not a breakdown. |
| `SUPPORT_BREAKDOWN` | At least **two consecutive completed** valid closes are below support minus the 0.05% breach buffer. The applicable support is the previous completed-session low, or a recent completed swing low when that is unavailable. |
| `SUPPORT_RETEST` | A confirmed breakdown is active and the latest completed bar trades back to the support level (high >= support) but closes below it. The breakdown remains active. |
| `POSSIBLE_FALSE_BREAKDOWN` | After a confirmed breakdown, a completed close recovers above support. The active breakdown is cleared and the recovery timestamp/price is shown. |
| `DOWNWARD_MOMENTUM` | 15m change <= -0.35%, EMA9 < EMA20, and at least two of: RSI <= 45, MACD histogram < 0, close < VWAP. |
| `UPWARD_MOMENTUM` | The mirror condition with 15m change >= +0.35%, EMA9 > EMA20 and at least two bullish confirmations. |
| `REVERSAL_DEVELOPING` | Short-term direction changes against the prior 30m move. |
| `MOMENTUM_WEAKENING` | Recent move and RSI/MACD momentum weaken versus the prior 30m move. |
| `VOLATILITY_EXPANSION` | ATR or current range is at least 1.5× its recent baseline. |
| `UNUSUAL_VOLUME` | Relative volume >= 2.0× with at least a 0.20% move. |
| `NO_CLEAR_INTRADAY_DIRECTION` | No rule is confirmed. |
| `INSUFFICIENT_DATA` | Missing, stale, non-fresh or insufficient completed bars. No condition is claimed. |

Volume confirmation compares the average volume of the move with the prior
20 completed bars. It is `CONFIRMED` at >= 1.20× baseline; otherwise it is
`INSUFFICIENT`. Volume confirmation never changes the price confirmation rule.

The incomplete current candle is always excluded. Stale or missing bars cannot
produce a confirmed breakdown. Timeframe disagreement is labelled, not silently
resolved.

### Deterministic SPY regression fixture

`IntradaySupportBreakdownTest` uses a synthetic SPY scenario starting near $724
with support near $713 and completed candles moving below $713 over 30 minutes.
It asserts that:

- the intraday engine reports the appropriate confirmed condition;
- the daily WAIT signal remains WAIT;
- the main-screen model keeps both the WAIT signal and the intraday alert;
- an incomplete candle below support is rejected;
- a recovery clears the active breakdown;
- normal volume is reported as insufficient and elevated volume as confirmed.

This is a deterministic test fixture, not a claim about a current market price.

## Historical reference levels

The detail screen shows calculated reference levels, not trading instructions:

- previous completed-session low and high;
- recent confirmed 2-bar daily swing lows and highs;
- session VWAP when completed 5-minute bars are available.

Each level shows the price, calculation method, historical period, source,
timestamp and a status: `CURRENT`, `BROKEN`, `RETESTED` or `STALE`. The wording
explicitly says these are possible reaction areas, not guaranteed bounce prices
or forecasts.

## Data sources and honesty labels

### Daily path

- **Yahoo Finance** consolidated regular-session data is the primary daily
  signal source.
- **Stooq** is the regular-session and daily-level fallback. The keyless Stooq
  CSV endpoint returned HTTP 404 during v1.4 validation, and its historical
  endpoint returned a JavaScript browser-verification page. Stooq now requires
  an API key for scripted access. Parser and fallback logic remain tested; live
  Stooq fallback is currently an external blocker.
- Extended-hours prices never change the daily signal.
- No mock, estimated or invented price is used in the production path.

### Alpaca optional path

- Endpoint: `GET https://data.alpaca.markets/v2/stocks/bars`.
- No trading, order, position or account endpoint is present.
- Credentials are sent only as headers, never in URLs, source, APK assets, logs
  or diagnostics.
- IEX requests use `feed=iex`; SIP requests use `feed=sip`.
- IEX is labelled `IEX — partial-market real-time`.
- SIP is labelled `SIP — consolidated, 15-minute delayed`; request end times are
  clamped to `now - 15 minutes`.
- Each symbol is verified independently. One successful symbol is not proof for
  the other ten.
- IEX and SIP are never silently substituted for one another.

The app builds and runs without Alpaca credentials. Without credentials, the
intraday and research sections show explicit unavailable/awaiting states; the
daily path still works.

## Refresh, WorkManager and notifications

- Foreground automatic refresh every 30 seconds between `onStart` and `onStop`.
- Manual refresh icon in the main header and a second refresh control in the
  footer.
- Manual and automatic refreshes share one mutex; overlapping requests are
  ignored and a spinner is shown while refreshing.
- The last successful update time is displayed in the footer.
- Manual refresh does not disable automatic refresh.
- WorkManager provides a 15-minute periodic background safety net. Android does
  not guarantee exact intervals, and WorkManager cannot provide 30-second
  background streaming.
- Alpaca background work runs only when credentials were explicitly remembered.
- Notification permission is requested on Android 13+. If denied, the app still
  works without notifications.
- Daily alerts fire only on a new CALL/PUT transition. Intraday alerts fire only
  on a new significant classification; repeated identical states are suppressed.

## Build and test

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH

./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

`local.properties` is machine-specific and excluded from the project ZIP.
Create it for a command-line build:

```properties
sdk.dir=/opt/android-sdk
```

The v1.5 local test result is **161 tests, 0 failures, 0 errors, 5 opt-in
integration tests skipped**. See `TEST_RESULTS.md` and `BUILD_REPORT.md`.

## APK and installation

```text
app/build/outputs/apk/debug/app-debug.apk
```

- Package: `com.mag7pulse.tracker`
- Version: 1.5 (versionCode 6)
- Launcher label: **Mag Pulse**
- Debug-signed with the standard Android debug key
- APK Signature Scheme v2 verified
- Same signing certificate as the v1.4 debug APK, so an in-place upgrade is
  compatible (same package, same certificate, higher versionCode)
- No API keys, tokens or credentials embedded

Install on a connected Android device:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The `-r` flag keeps existing app data. Do not uninstall first. The v1.5 build
uses the same package and certificate as v1.4, with versionCode 6 > 5.

No physical Android device or emulator was attached to this environment.
Hardware installation, runtime rendering, notification delivery and WorkManager
execution on a phone were **not** tested. The APK was inspected with `aapt` and
`apksigner`.

## Release

- Repository: https://github.com/ramachandra1214-cloud/Mag7
- Branch: `v1.5-consolidated`
- Tag: `mag7-pulse-v1.5-debug`
- APK: https://github.com/ramachandra1214-cloud/Mag7/releases/download/mag7-pulse-v1.5-debug/app-debug.apk
- Project ZIP: https://github.com/ramachandra1214-cloud/Mag7/releases/download/mag7-pulse-v1.5-debug/MagPulse-Android-v1.5-Project.zip

Earlier tags and releases, including `mag7-pulse`, `mag7-pulse-v1.3-debug` and
`mag7-pulse-v1.4-debug`, are preserved.

## Security and limitations

- Session-only credentials disappear when the app process ends.
- Persistent credentials use Android Keystore AES-256-GCM and are excluded from
  backup/device transfer.
- Any mobile app must hold the secret in memory while running. A rooted or
  compromised device, debugger, malicious keyboard or screen-capture tool can
  still expose it. Use a paper-only, read-only Alpaca key.
- Yahoo, Stooq and Alpaca are external services without an SLA. They can be
  delayed, rate-limited, changed or unavailable.
- IEX is partial-market. SIP free-plan history is delayed at least 15 minutes.
- Intraday classifications, reference levels and historical statistics are
  descriptive research outputs, not predictions, recommendations or options
  instructions.
- No Alpaca credentials were supplied to the build environment, so live
  authenticated Alpaca requests were not claimed as tested.
- No physical-device testing was performed.
