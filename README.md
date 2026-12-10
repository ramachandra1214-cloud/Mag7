# Mag 7 Pulse 1.2

Informational market monitor for the Magnificent 7 plus the S&P 500 ETF.
**Not financial advice. No trades, no brokerage connection, no guaranteed
accuracy.**

- Package: `com.mag7pulse.tracker`
- Version: **1.2** (versionCode **3**)
- Kotlin, Jetpack Compose + Material 3, MVVM, StateFlow, Coroutines, WorkManager
- minSdk 26, targetSdk 34, compileSdk 34
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`

## What is new in 1.2

- Muse-style clean main screen: **Ticker / Price / Signal / Sup-Res** only.
- Removed Alpaca, IEX streaming, API-key setup and all Alpaca credentials.
- Yahoo and Stooq only.
- Extended-hours prices are one small line under the price, shown only when the
  provider returned a valid timestamped value. Unavailable sessions are hidden;
  there is no `NOT AVAILABLE` placeholder on the main screen.
- Bottom bar contains only a refresh icon and `Updated h:mm AM/PM`.
- Manual refresh refreshes all eight tickers, shows a spinner, and ignores
  repeat taps while running. Automatic foreground refresh remains every 30s.
- New Diagnostics screen with actual per-ticker refresh status, provider,
  timestamps, duration and errors, plus overall refresh timing and structured
  logs.
- New deterministic multi-factor analysis engine with trend, momentum, volume,
  volatility, support/resistance and market-regime factors.
- New chronological backtest framework and an opt-in real-data backtest.
- Previous completed trading day's Low/High remain the visible Support and
  Resistance on the main screen.

## Main screen

Rows contain exactly:

```text
Ticker    Price        Signal    Sup / Res
AAPL      $232.45      CALL      SUP 228.10
          Pre $233.10             RES 231.80
```

Extended line format when real data exists:

```text
Pre $233.10 (+0.3%) • After $231.90 (-0.2%) • Overnight $234.00 (+0.7%)
```

- Only provider-returned values with valid timestamps are displayed.
- Missing sessions are hidden completely.
- No source, API status, warnings, technical messages or `NOT AVAILABLE` text
  appear on the main screen.
- Tap a row for the detail screen.

## Detail screen

- Ticker and name
- Large regular-session price
- CALL / PUT / WAIT badge
- Support and Resistance cards
- Available extended-hours prices
- Price chart of the last 60 completed daily closes
- Last successful update time
- Analysis section: bullish/bearish scores, confidence score, market regime,
  trend, momentum, volume status, data quality, supporting evidence, caution
  reasons and factor scores

The confidence value is a **heuristic score from 0 to 100, not a calibrated
probability**. It is not presented as a probability of success.

## Diagnostics

Open the small gear action in the top-right of the main screen.

For each ticker, the screen shows:

- Pending / Fetching / Success / Failed
- Last successful regular-price update
- Last successful extended-hours update
- Provider timestamp returned by the provider
- Provider used for regular price
- Provider used for extended-hours data
- Last error category and sanitized message
- Time taken to fetch

Overall:

- Refresh start and finish times
- Total refresh duration
- Successful and failed ticker counts
- Last successful full refresh
- Whether a refresh is currently running
- Whether 30-second automatic refresh is active
- Recent structured log entries

Logs contain timestamps, category, ticker and a sanitized message. Credentials
and request headers are not logged. There are no credentials in this build.

## Data sources

### Yahoo Finance

- Primary regular-session price and daily history.
- `includePrePost=true` 1-minute chart data for pre-market and after-hours.
- Overnight is accepted only from a real 1-minute bar timestamped between
  20:00 and 04:00 America/New_York and no older than 18 hours.
- Yahoo is an unofficial, free, personal-use source with no SLA. It can be
  delayed, rate-limited or blocked.

### Stooq

- Regular-session fallback and daily-level fallback.
- No pre-market, after-hours or overnight data.
- Stooq may return bot-verification pages or errors from some networks.

### No mock data

The production path never generates a mock or estimated price. Missing data is
shown as a dash or hidden, and the signal becomes WAIT.

## Extended hours

- Pre-market: 04:00–09:30 ET
- Regular: 09:30–16:00 ET
- After-hours: 16:00–20:00 ET
- Overnight: 20:00–04:00 ET

Yahoo extended-hours data is fetched independently of Stooq. If Stooq supplies
the regular price, Yahoo can still supply pre/after/overnight values. Extended
prices never change the signal.

## Signal engine

The old simple rule remains the visible reference:

- Support = previous completed trading day's Low
- Resistance = previous completed trading day's High
- Price above resistance is a CALL candidate
- Price below support is a PUT candidate
- Price inside the range is WAIT

The 1.2 engine adds confirmation and can return WAIT even when price crosses a
level if the evidence is weak, conflicting or low quality. It uses daily,
1-hour, 15-minute and 5-minute completed candles where available:

- EMA 9/20/50/200, slope, ADX and +DI/-DI
- RSI 14, MACD 12/26/9, ROC
- Relative volume, volume moving average, VWAP and breakout volume
- ATR 14, Bollinger Bands, volatility expansion and abnormal moves
- Previous-day High/Low/Close, swing highs/lows, multi-day zones, breakouts and
  failed breakouts, distance from levels in ATR
- Market regime: strong/weak up/down trend, sideways, high volatility
- Data validation: ordering, duplicates, missing candles, invalid/zero prices,
  abnormal gaps, stale data and missing volume

All thresholds and weights are in `AnalysisConfig` and `FactorWeights` under
`app/src/main/java/com/mag7pulse/tracker/analysis/AnalysisModels.kt`.

Decision rules:

- **CALL**: bullish evidence above threshold, higher-timeframe trend support,
  momentum confirmation, volume confirmation, acceptable data quality, no
  severe conflicting bearish evidence, and price above previous-day resistance.
- **PUT**: the mirror condition below previous-day support.
- **WAIT**: conflict, sideways regime, high volatility, missing volume,
  missing/stale/invalid data, price inside the range, too close to an opposing
  level, or confidence below threshold.

CALL and PUT are directional classifications, not recommendations for a
specific option contract. No options execution exists.

See `SIGNAL_ENGINE.md` for formulas, weights and thresholds.

## Backtesting

`BacktestEngine` is chronological, uses only candles up to the signal bar, and
applies commission and slippage. It compares the enhanced engine against the
simple previous-day High/Low baseline. Metrics include directional accuracy,
CALL/PUT precision and recall, false-signal rate, signal frequency, total
return, maximum drawdown and Sharpe ratio.

A fixed configuration is used; no threshold is fitted on the test window.
Real-data results are in `BACKTEST.md`. They are **not** evidence of predictive
accuracy; the out-of-sample enhanced sample was very small.

Run the opt-in real-data backtest:

```bash
MAG7_BACKTEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*BacktestIntegrationTest' --no-daemon --console=plain
```

## Refresh and background behavior

- Foreground automatic refresh every 30 seconds.
- Manual refresh refreshes all eight tickers.
- Manual and automatic refreshes share one mutex; overlapping requests are
  ignored.
- The footer timestamp updates only after a full successful cycle.
- WorkManager performs a 15-minute REST-only background check. It does not
  provide real-time background streaming.
- Notifications are regular-session only and best-effort; they are not claimed
  as guaranteed timely alerts.

## Build and test

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH

./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

Opt-in network tests:

```bash
MAG7_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*LiveProviderIntegrationTest' --no-daemon --console=plain
MAG7_BACKTEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*BacktestIntegrationTest' --no-daemon --console=plain
```

## APK

```text
app/build/outputs/apk/debug/app-debug.apk
```

- Package: `com.mag7pulse.tracker`
- Version: 1.2 (versionCode 3)
- Debug-signed with the standard Android debug key
- APK Signature Scheme v2 verified
- No API keys, tokens or credentials embedded

Install on a connected Android device:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

No physical Android device or emulator was attached to this build environment.
Hardware installation was **not** tested. The APK was inspected with `aapt`,
`apksigner` and `unzip`.

Release page and APK link:

- https://github.com/ramachandra1214-cloud/Mag7/releases/tag/mag7-pulse-v1.2-debug
- https://github.com/ramachandra1214-cloud/Mag7/releases/download/mag7-pulse-v1.2-debug/app-debug.apk

## Limitations

- Yahoo and Stooq are free, unofficial, delayed sources with no SLA.
- Stooq was unavailable from the build network during live verification.
- Intraday factors are unavailable when the market is closed and the last
  intraday bar is stale; the engine then returns WAIT.
- Overnight data depends on Yahoo returning a real bar in the 20:00–04:00 ET
  window. Otherwise it is hidden.
- The enhanced engine's real-data out-of-sample sample was too small to claim
  accuracy or superiority over the baseline.
- No paid service, subscription, hosting or backend is used.
- This is a personal, non-commercial build. Provider terms may require a
  commercial/display licence if redistributed.

See `TEST_RESULTS.md`, `BUILD_REPORT.md`, `SIGNAL_ENGINE.md` and `BACKTEST.md`.
