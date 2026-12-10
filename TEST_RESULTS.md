# Mag 7 Pulse 1.2 — Test Results

Date: 2026-12-10
Environment: Debian GNU/Linux 13, JDK 21.0.13.1, Gradle 8.7, Android Gradle
Plugin 8.5.2, Kotlin 1.9.24, Android SDK platform 34, build-tools 34.0.0.

## Commands

```bash
./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

## Default offline suite

```text
BUILD SUCCESSFUL
96 tests, 0 failures, 0 errors, 2 skipped
```

The two skipped tests are opt-in network tests:
`LiveProviderIntegrationTest` and `BacktestIntegrationTest`. They are skipped
unless `MAG7_LIVE_TEST=1` or `MAG7_BACKTEST=1` is set.

## Test classes

| Test class | Tests | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|
| `AnalysisEngineTest` | 14 | 0 | 0 | 0 |
| `BacktestIntegrationTest` | 1 | 0 | 0 | 1 |
| `BacktestTest` | 4 | 0 | 0 | 0 |
| `DiagnosticsTest` | 7 | 0 | 0 | 0 |
| `IndicatorsTest` | 12 | 0 | 0 | 0 |
| `LiveProviderIntegrationTest` | 1 | 0 | 0 | 1 |
| `MarketDataValidatorTest` | 8 | 0 | 0 | 0 |
| `NotifierTest` | 4 | 0 | 0 | 0 |
| `RefreshControllerTest` | 6 | 0 | 0 | 0 |
| `RepositoryTest` | 16 | 0 | 0 | 0 |
| `SessionClockTest` | 7 | 0 | 0 | 0 |
| `SignalTest` | 8 | 0 | 0 | 0 |
| `UiFormatTest` | 8 | 0 | 0 | 0 |
| **Total** | **96** | **0** | **0** | **2** |

## Verified behaviour

### v1.2 UI and data rules

- Exactly eight tickers: AAPL, MSFT, NVDA, AMZN, META, GOOGL, TSLA, SPY.
- Main row exposes only ticker, price, signal and support/resistance.
- Extended-hours line shows only actual, timestamped provider values.
- Unavailable pre/after/overnight sessions are hidden, not replaced by
  `NOT AVAILABLE`.
- An overnight bar is accepted only inside 20:00–04:00 America/New_York.
- Yahoo `hasPrePostMarketData=false` produces no extended snapshots.
- Stooq regular price can be combined with Yahoo extended-hours data.
- No data produces no display price and WAIT; no mock or estimated price.
- Previous completed daily High/Low remain support/resistance; today's
  unfinished daily bar is excluded.
- Extended-hours prices never change the signal.

### Multi-factor engine

- SMA, EMA, RSI, MACD, ATR, Bollinger, ADX/+DI/-DI, ROC, relative volume,
  VWAP, swing highs/lows and slope calculations.
- Strong bullish synthetic scenario produces CALL.
- Strong bearish synthetic scenario produces PUT.
- Sideways, conflicting timeframes, high volatility, missing volume, missing
  timeframes, stale data and invalid candles produce WAIT.
- All eight supported tickers use the same engine.
- Factor weights must sum to 1.0.
- Validation rejects out-of-order, duplicate and invalid-OHLC candles, drops
  unfinished candles, reports missing volume and marks stale data invalid.

### Backtest

- Chronological trades are produced on synthetic history.
- Changing future candles does not change earlier trades.
- Metrics are deterministic.
- Insufficient history is rejected.
- Opt-in real-data backtest across all eight tickers completed with actual
  Yahoo 2-year daily data. Results are in `BACKTEST.md`.

### Diagnostics and refresh

- Per-ticker status Pending/Fetching/Success/Failed.
- Last regular and extended success timestamps.
- Provider names and provider timestamps.
- Fetch duration per ticker and overall refresh duration.
- Success/failure counts and last full successful refresh.
- Auto-refresh active flag.
- Error sanitization redacts `key`, `secret`, `token` and `authorization`
  values.
- Structured logger is bounded and redacts sensitive values.
- Duplicate refresh while running is ignored.
- Partial failure keeps the previous full-success timestamp.
- 30-second automatic refresh runs and records active state.

### Providers and formatting

- Stooq CSV live and daily parsing, invalid rows, previous completed day.
- Yahoo live chart parsing, pre/after/overnight, previous close.
- Yahoo daily previous completed day.
- Yahoo candle series parsing.
- Price and percentage formatting, signal colors, quality labels.
- Detail chart series carries the last 60 completed daily closes.
- Notifications only on a new CALL/PUT transition; no first-sight or duplicate
  notification.

## Live Yahoo/Stooq test

Command:

```bash
MAG7_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*LiveProviderIntegrationTest' --no-daemon --console=plain
```

Result: **passed** on 2026-12-10. All eight tickers returned real Yahoo data
and a multi-factor analysis. Yahoo pre-market and after-hours values were
present; overnight was null because no valid 20:00–04:00 ET bar was returned at
the test time. Stooq was unavailable from the build network and was correctly
reported as a warning.

Captured values:

```text
AAPL regular=352.27 support=348.16 resistance=354.70 pre=353.62 after=348.90 overnight=null regime=WEAK_UPTREND
MSFT regular=457.89 support=460.69 resistance=477.83 pre=465.51 after=456.00 overnight=null regime=STRONG_DOWNTREND
NVDA regular=132.82 support=128.75 resistance=132.93 pre=129.95 after=134.33 overnight=null regime=HIGH_VOLATILITY
AMZN regular=257.55 support=255.66 resistance=261.56 pre=259.99 after=256.35 overnight=null regime=WEAK_UPTREND
META regular=651.17 support=655.20 resistance=669.30 pre=661.65 after=648.91 overnight=null regime=WEAK_UPTREND
GOOGL regular=282.54 support=283.87 resistance=290.39 pre=284.43 after=282.88 overnight=null regime=WEAK_DOWNTREND
TSLA regular=349.02 support=351.93 resistance=366.54 pre=359.20 after=351.56 overnight=null regime=SIDEWAYS
SPY regular=724.75 support=719.36 resistance=725.82 pre=723.84 after=723.83 overnight=null regime=STRONG_DOWNTREND
Warnings: [Stooq unavailable, ... Intraday trend unavailable]
```

The live run happened outside regular market hours. Intraday 5m/15m candles
were stale, so the intraday factor was marked unavailable and signals were
WAIT. That is the intended safe behaviour, not a fabricated signal.

## Real-data backtest

Command:

```bash
MAG7_BACKTEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*BacktestIntegrationTest' --no-daemon --console=plain
```

Result: **passed**. Actual out-of-sample results are in `BACKTEST.md`. The
enhanced engine produced 0–1 trades per ticker in the 99-bar test window; that
sample is too small to claim accuracy or superiority. The baseline produced
50–65 trades per ticker. No result was invented or tuned on the test window.

## Not tested

- **No physical Android device or emulator was attached.** Hardware
  installation and on-device notifications were not tested.
- No live Alpaca connection exists because Alpaca was removed in 1.2.
- Stooq live was unavailable from the build network; its parser and fallback
  are covered by unit tests.
- The live test cannot observe a regular-session intraday signal outside market
  hours.

## APK verification

`aapt` and `apksigner` were run against the built APK:

```text
package: name='com.mag7pulse.tracker' versionCode='3' versionName='1.2'
sdkVersion:'26'
targetSdkVersion:'34'
Verified using v2 scheme (APK Signature Scheme v2): true
```

See `BUILD_REPORT.md` for the final size and SHA-256.
