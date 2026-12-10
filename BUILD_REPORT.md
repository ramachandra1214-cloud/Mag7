# Mag 7 Pulse 1.2 — Build Report

Date: 2026-12-10
Repository: https://github.com/ramachandra1214-cloud/Mag7
Branch: `mag7-pulse`
Package: `com.mag7pulse.tracker`

## Result

**The debug APK builds successfully and the default unit test suite passes.**

```text
app/build/outputs/apk/debug/app-debug.apk
```

| Property | Value |
|---|---|
| Package name | `com.mag7pulse.tracker` |
| Version | **1.2** (versionCode **3**) |
| minSdk | 26 |
| targetSdk | 34 |
| compileSdk | 34 |
| APK size | 8,637,337 bytes |
| SHA-256 | `8e0807553881186bd0579d98594a775173b2b876635d17dd417bf4aaf760ce87` |
| Signature | APK Signature Scheme v2, Android Debug key |
| Launch activity | `com.mag7pulse.tracker.MainActivity` |
| App label | Mag 7 Pulse |

`aapt dump badging` confirmed:

```text
package: name='com.mag7pulse.tracker' versionCode='3' versionName='1.2'
sdkVersion:'26'
targetSdkVersion:'34'
```

`apksigner verify` confirmed:

```text
Verified using v2 scheme (APK Signature Scheme v2): true
Number of signers: 1
```

No API key, token or credential is embedded. Alpaca and the optional API-key
setup were removed in 1.2.

## Build environment

- Debian GNU/Linux 13
- OpenJDK 21.0.13.1
- Gradle 8.7 wrapper
- Android Gradle Plugin 8.5.2
- Kotlin 1.9.24
- Compose compiler 1.5.14
- Android SDK platform 34
- Android build-tools 34.0.0
- No NDK/native code in this project

## Commands

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH

./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

Final result:

```text
BUILD SUCCESSFUL
```

## Test result

Default offline suite:

```text
96 tests, 0 failures, 0 errors, 2 skipped
```

The two skipped tests are opt-in network tests:
`LiveProviderIntegrationTest` and `BacktestIntegrationTest`.

Additional runs:

- `MAG7_LIVE_TEST=1` live provider test: **passed** with real Yahoo data for
  all eight tickers.
- `MAG7_BACKTEST=1` real-data backtest: **passed** and produced the results in
  `BACKTEST.md`.
- No physical Android device or emulator was attached.

Full evidence: `TEST_RESULTS.md`.

## What changed in 1.2

### Muse-style UI

- Replaced the cluttered v1.1 screen with a minimal dark layout:
  Ticker, Price, Signal, Sup/Res.
- No source, API status, warnings or technical messages on the main screen.
- Extended-hours values appear only as one small line under the price, only
  when the provider returned a valid timestamped value.
- Unavailable sessions are hidden; no `NOT AVAILABLE` text on the main screen.
- Bottom bar contains only the refresh icon and `Updated h:mm AM/PM`.
- Manual refresh uses a spinner, refreshes all eight tickers and ignores
  overlapping taps.
- Automatic foreground refresh remains every 30 seconds.
- Detail screen shows ticker, large regular price, a Canvas price chart of the
  last 60 completed daily closes, signal, support/resistance, available
  extended prices, last successful update and analysis.
- Diagnostics screen is reachable from the small gear action.

### Alpaca removal

- Deleted `AlpacaStreamClient`, `AlpacaCredentials`, `MarketDataMerger` and
  their tests.
- Removed OkHttp and MockWebServer dependencies.
- Removed API-key UI and credential storage.
- Yahoo and Stooq only.
- No live Alpaca connection or account exists.

### Extended-hours data

- Yahoo chart data is fetched independently of the Stooq regular quote.
- `includePrePost=true` provides pre-market and after-hours bars.
- Overnight is accepted only from a real 1-minute bar timestamped 20:00–04:00
  America/New_York and no older than 18 hours.
- Yahoo `hasPrePostMarketData=false` hides extended values.
- Stooq regular + Yahoo extended is covered by a unit test.
- Extended prices never affect the signal.

### Diagnostics and structured logging

- Per-ticker Pending/Fetching/Success/Failed.
- Last regular and extended success times.
- Provider used for regular and extended data.
- Provider timestamps.
- Fetch duration.
- Overall refresh start, finish, duration, success/failure counts and last
  successful full refresh.
- Current refreshing and automatic-refresh active flags.
- Sanitized error categories/messages and bounded structured logs.
- No credentials or request headers are logged.

### Multi-factor signal engine

- New `analysis/` package with separate validator, indicator calculator, trend,
  momentum, volume, volatility, support/resistance, regime, scoring, decision
  and explanation components.
- Daily, 1-hour, 15-minute and 5-minute completed candles.
- EMA 9/20/50/200, ADX/+DI/-DI, RSI 14, MACD, ROC, ATR, Bollinger, relative
  volume, VWAP, swing points and ATR-distance levels.
- Configurable weights and thresholds in `AnalysisConfig`/`FactorWeights`.
- CALL/PUT require price beyond the previous completed day's High/Low plus
  trend, momentum, volume and data-quality confirmation.
- Sideways, high volatility, conflicts, missing volume, stale/invalid data and
  low confidence produce WAIT.
- Confidence is explicitly documented as a heuristic score, not a probability.
- Previous-day High/Low remain visible as support/resistance.

### Backtesting

- Chronological `BacktestEngine`.
- No future candles in the signal path; a future-candle mutation test verifies
  earlier trades are unchanged.
- Commission 5 bps + slippage 2 bps.
- Metrics: accuracy, CALL/PUT precision and recall, false-signal rate,
  frequency, return, drawdown, Sharpe and average trade.
- Compared with the simple previous-day High/Low baseline.
- Real-data results are in `BACKTEST.md`; they do not establish accuracy or
  superiority. The enhanced out-of-sample sample was too small.

## Live provider evidence

`MAG7_LIVE_TEST=1` passed all eight tickers with real Yahoo data on
2026-12-10. Yahoo regular, pre-market and after-hours values were returned.
Overnight was null at the test time because no valid 20:00–04:00 ET bar was
available. Stooq was unavailable from the build network and was correctly
reported as a warning.

The live run happened outside regular market hours. Intraday 5m/15m candles
were stale, so the intraday factor was marked unavailable and the engine
returned WAIT. This is the intended safe behavior, not a fabricated signal.

## APK installation verification

The APK was inspected with `aapt`, `apksigner` and `unzip`.

No physical Android phone or emulator was attached to this environment.
**Installation on hardware was not tested.** The command for a connected
device is:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Release handling

- v1.0 and v1.1 releases and their assets are preserved.
- v1.2 is a separate prerelease: `mag7-pulse-v1.2-debug`.
- Assets: debug APK, complete project ZIP, `BUILD_REPORT.md`, `TEST_RESULTS.md`,
  `SIGNAL_ENGINE.md`, `BACKTEST.md`.
- The original `Mag7Pulse-Android-Complete.zip` and `BUILD_REPORT.pdf` remain
  in the repository.

## Known limitations

- Yahoo and Stooq are free, unofficial, delayed sources with no SLA.
- Stooq live was blocked from the build network.
- Intraday factors are unavailable outside market hours when the last
  intraday candle is stale; the engine returns WAIT.
- Overnight data is hidden unless Yahoo returns a real bar in the 20:00–04:00
  ET window.
- The enhanced engine's real-data out-of-sample sample was too small to claim
  accuracy or improvement over the baseline.
- No paid service, subscription, hosting or backend is used.
- This is a personal, non-commercial build; provider terms may require a
  commercial/display licence if redistributed.
