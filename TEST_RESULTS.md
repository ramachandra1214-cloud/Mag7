# Mag 7 Pulse 1.3 — Test Results

Date: 2026-12-10

## Default offline suite

```text
BUILD SUCCESSFUL
105 tests, 0 failures, 0 errors, 5 skipped
```

The five skipped tests are opt-in network/data tests:

- `LiveProviderIntegrationTest`
- `BacktestIntegrationTest`
- `EngineAuditIntegrationTest` (2 tests)
- `PolicyValidationIntegrationTest`

## Test classes

| Test class | Tests | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|
| `AnalysisEngineTest` | 14 | 0 | 0 | 0 |
| `BacktestIntegrationTest` | 1 | 0 | 0 | 1 |
| `BacktestTest` | 6 | 0 | 0 | 0 |
| `DecisionDiagnosticsTest` | 4 | 0 | 0 | 0 |
| `DiagnosticsTest` | 7 | 0 | 0 | 0 |
| `EngineAuditIntegrationTest` | 2 | 0 | 0 | 2 |
| `IndicatorsTest` | 12 | 0 | 0 | 0 |
| `LiveProviderIntegrationTest` | 1 | 0 | 0 | 1 |
| `MarketDataValidatorTest` | 8 | 0 | 0 | 0 |
| `NotifierTest` | 4 | 0 | 0 | 0 |
| `PolicyValidationIntegrationTest` | 1 | 0 | 0 | 1 |
| `RefreshControllerTest` | 6 | 0 | 0 | 0 |
| `RepositoryTest` | 16 | 0 | 0 | 0 |
| `SessionClockTest` | 7 | 0 | 0 | 0 |
| `SignalTest` | 8 | 0 | 0 | 0 |
| `UiFormatTest` | 8 | 0 | 0 | 0 |
| **Total** | **105** | **0** | **0** | **5** |

## New v1.3 unit tests

- WAIT records all actual failed checks, the `NONE` candidate and applied
  thresholds.
- CALL records passed checks, the `BREAKOUT` basis and thresholds.
- The optional non-breakout mode produces a `TREND` candidate without requiring
  a previous-day breakout.
- Failed-breakout lookback is configurable: a two-day-old failure is ignored
  with lookback 1 but detected with lookback 3.
- Backtest diagnostics count candidates and rejection checks.
- Multi-timeframe backtest supplies all four timeframes and tags its mode.

## Opt-in network/data runs

### Live provider test

```bash
MAG7_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*LiveProviderIntegrationTest' --no-daemon --console=plain
```

Result: **passed**. All eight tickers returned a real regular-session price and
an analysis. The run was outside regular market hours, so all eight correctly
returned WAIT with intraday factors unavailable. Extended-hours values with
timestamps were parsed for AAPL/MSFT/NVDA/AMZN/META/GOOGL/TSLA/SPY. Stooq was
unavailable from the build network and was reported as a warning.

### Daily-only backtest

```bash
MAG7_BACKTEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*BacktestIntegrationTest' --no-daemon --console=plain
```

Result: **passed**. It produced 0–2 enhanced signals per ticker over the 100-bar
2-year daily out-of-sample window. Most signals were wrong in this sample. This
is a daily-only comparison and is not a full-engine validation. Full results are
in `BACKTEST.md`.

### Engine audit

```bash
MAG7_AUDIT=1 ./gradlew :app:testDebugUnitTest \
  --tests '*EngineAuditIntegrationTest' --no-daemon --console=plain
```

Result: **passed**. It produced the actual rejection counts in `SIGNAL_AUDIT.md`:

- 1,127 candidates / 2,000 daily-only bars; 16 signals.
- 270 candidates / 472 full four-timeframe decision points; 20 signals.
- Daily-only volume failures: 924.
- Four-timeframe volume failures: 19.
- Four-timeframe distance failures: 238.
- Four-timeframe confidence failures: 132.

### Chronological policy comparison

```bash
MAG7_POLICY=1 ./gradlew :app:testDebugUnitTest \
  --tests '*PolicyValidationIntegrationTest' --no-daemon --console=plain
```

Result: **passed**. Training/validation/test results are in `BACKTEST.md` and
`SIGNAL_AUDIT.md`. The v1.3 one-bar failed-breakout correction did not improve
the out-of-sample result.

## Build verification

```bash
./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

Both completed with `BUILD SUCCESSFUL`. APK details are in `BUILD_REPORT.md`.

## Physical device

No Android device or emulator was attached. `adb devices` showed no device.
Physical installation was **not** tested. The APK was inspected with `aapt`,
`apksigner` and `unzip`.
