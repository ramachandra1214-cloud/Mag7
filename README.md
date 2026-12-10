# Mag 7 Pulse 1.3

Informational market monitor for the Magnificent 7 plus the S&P 500 ETF.
**Not financial advice. No trades, no brokerage connection, no guaranteed
accuracy.**

- Package: `com.mag7pulse.tracker`
- Version: **1.3** (versionCode **4**)
- Kotlin, Jetpack Compose + Material 3, MVVM, StateFlow, Coroutines, WorkManager
- minSdk 26, targetSdk 34, compileSdk 34
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Tickers: AAPL, MSFT, NVDA, AMZN, META, GOOGL, TSLA, SPY

## What is new in 1.3

The Muse-style main screen, Yahoo/Stooq-only data path, refresh behaviour and
diagnostics from 1.2 are preserved. v1.3 focuses on signal validation:

- Every WAIT now records the actual failed policy checks, not only the first
  one. The detail screen and Diagnostics screen show the candidate, breakout or
  trend basis, every check, the rejection reasons and the applied thresholds.
- The failed-breakout veto now checks only the configured recent bar window
  (default: the latest daily bar). The v1.2 three-bar lookback could veto a new
  setup because of a two-day-old failure. This is a logic correction, not a
  threshold change.
- Added a real multi-timeframe backtest that supplies daily, 1-hour, 15-minute
  and 5-minute candles with historical intraday clocks. The old daily-only
  backtest is explicitly labelled as incomplete.
- Added a root-cause audit with actual rejection counts for all eight tickers.
  See `SIGNAL_AUDIT.md`.
- Added chronological train/validation/test policy comparison and per-ticker
  v1.2 comparison. See `BACKTEST.md`.
- A non-breakout trend candidate mode exists behind
  `allowNonBreakoutDirectional` but is **disabled by default**. It was evaluated
  and did not improve the out-of-sample result, so it was not enabled.
- No thresholds were lowered to manufacture signals. The default confidence,
  distance, score, momentum, volume and regime gates remain unchanged.

## Main screen

Rows contain exactly:

```text
Ticker    Price        Signal    Sup / Res
AAPL      $232.45      CALL      SUP 228.10
          Pre $233.10             RES 231.80
```

- Only provider-returned extended-hours values with valid timestamps are shown.
- Missing sessions are hidden completely.
- No source, API status, warnings, technical messages or `NOT AVAILABLE` text
  appear on the main screen.
- Tap a row for the detail screen.

## Detail screen

- Ticker and name
- Large regular-session price
- Canvas price chart of the last 60 completed daily closes
- CALL / PUT / WAIT badge
- Support and Resistance cards
- Available extended-hours prices
- Last successful update time
- Analysis: bullish/bearish scores, confidence, regime, trend, momentum,
  volume, data quality, supporting evidence and caution reasons
- **Decision diagnostics**: candidate direction, breakout/trend basis, every
  policy check with pass/fail detail, all rejection reasons and the applied
  thresholds

The confidence value is a heuristic score from 0 to 100, not a calibrated
probability.

## Diagnostics

Open the gear action in the top-right of the main screen. It shows:

- Refresh status, timing, duration and success/failure counts
- Per-ticker provider, provider timestamp, last regular/extended success and
  sanitized error
- 30-second auto-refresh status
- Recent structured logs
- Latest decision diagnostics for all eight tickers: candidate, basis, failed
  checks and the current thresholds

## Data sources

### Yahoo Finance

- Primary regular-session price and history.
- `includePrePost=true` 1-minute chart data for pre-market and after-hours.
- Overnight only from a real 1-minute bar timestamped 20:00–04:00
  America/New_York and no older than 18 hours.
- Unofficial, free, personal-use source with no SLA. It can be delayed,
  rate-limited or blocked.

### Stooq

- Regular-session fallback and daily-level fallback.
- No pre-market, after-hours or overnight data.
- May return bot-verification pages or errors from some networks.

### No mock data

The production path never generates a mock or estimated price. Missing data is
shown as a dash or hidden, and the signal becomes WAIT.

Extended-hours prices never change the signal. Previous completed day's
High/Low remain the visible Support/Resistance.

## Signal engine

The engine uses daily, 1-hour, 15-minute and 5-minute completed candles where
available:

- EMA 9/20/50/200, slope, ADX and +DI/-DI
- RSI 14, MACD 12/26/9, ROC
- Relative volume, volume average, VWAP
- ATR 14, Bollinger Bands, volatility expansion and abnormal moves
- Previous-day High/Low/Close, swing highs/lows, breakouts, failed breakouts
  and ATR distance to levels
- Market regime: strong/weak up/down trend, sideways, high volatility
- Data validation: ordering, duplicates, missing candles, invalid/zero prices,
  abnormal gaps, stale data and missing volume

CALL requires price above the previous completed day's High plus aligned
higher-timeframe trend, momentum, volume, data quality, score, confidence and
distance-to-opposing-level checks. PUT is the mirror below the previous day's
Low. WAIT is used when evidence is weak, conflicting, incomplete or stale.

The previous-day High/Low rule is retained as the primary support/resistance
reference and as the default breakout trigger. The non-breakout trend mode is
available but disabled by default because the out-of-sample evidence did not
support it.

See `SIGNAL_ENGINE.md` and `SIGNAL_AUDIT.md`.

## Backtesting

`BacktestEngine` supports:

- `run(...)`: daily-only, retained for comparison and explicitly incomplete
- `runMultiTimeframe(...)`: daily + 1h + 15m + 5m with correctly aligned
  historical timestamps and no future intraday bars

The backtest is chronological, uses the next daily close for execution, applies
5 bps commission plus 2 bps slippage, and reports signal counts, accuracy,
CALL/PUT precision and recall, false-signal rate, frequency, return, drawdown
and Sharpe. Results are in `BACKTEST.md`.

The free Yahoo history limits 15m/5m data to about 60 calendar days, so the
full four-timeframe test has only 59 daily decision points. It is not enough to
prove predictive accuracy or profitability. No such claim is made.

Run the opt-in tests:

```bash
MAG7_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*LiveProviderIntegrationTest' --no-daemon --console=plain
MAG7_BACKTEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*BacktestIntegrationTest' --no-daemon --console=plain
MAG7_AUDIT=1 ./gradlew :app:testDebugUnitTest \
  --tests '*EngineAuditIntegrationTest' --no-daemon --console=plain
MAG7_POLICY=1 ./gradlew :app:testDebugUnitTest \
  --tests '*PolicyValidationIntegrationTest' --no-daemon --console=plain
```

## Refresh and background behavior

- Foreground automatic refresh every 30 seconds.
- Manual refresh refreshes all eight tickers.
- Manual and automatic refreshes share one mutex; overlapping requests are
  ignored.
- The footer timestamp updates only after a full successful cycle.
- WorkManager performs a 15-minute REST-only background check. It does not
  provide real-time background streaming.
- Notifications are regular-session only and best-effort.

## Build and test

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH

./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

## APK

```text
app/build/outputs/apk/debug/app-debug.apk
```

- Package: `com.mag7pulse.tracker`
- Version: 1.3 (versionCode 4)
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

## Release links

- https://github.com/ramachandra1214-cloud/Mag7/releases/tag/mag7-pulse-v1.3-debug
- https://github.com/ramachandra1214-cloud/Mag7/releases/download/mag7-pulse-v1.3-debug/app-debug.apk
- https://github.com/ramachandra1214-cloud/Mag7/releases/download/mag7-pulse-v1.3-debug/Mag7Pulse-Android-v1.3-Project.zip

v1.0, v1.1 and v1.2 releases are preserved.

## Limitations

- Yahoo and Stooq are free, unofficial, delayed sources with no SLA.
- Stooq was unavailable from the build network during live verification.
- Intraday factors are unavailable when the market is closed and the last
  intraday bar is stale; the engine then returns WAIT.
- Overnight data depends on Yahoo returning a real bar in the 20:00–04:00 ET
  window. Otherwise it is hidden.
- Full four-timeframe history is limited to about 60 days by the free provider.
- The out-of-sample signal sample is too small to claim accuracy or superiority.
- No paid service, subscription, hosting or backend is used.
- This is a personal, non-commercial build. Provider terms may require a
  commercial/display licence if redistributed.

See `TEST_RESULTS.md`, `BUILD_REPORT.md`, `SIGNAL_ENGINE.md`, `SIGNAL_AUDIT.md`
and `BACKTEST.md`.
