# Mag 7 Pulse 1.3 — Backtesting Methodology and Results

Date: 2026-12-10

## What changed from v1.2

The v1.2 backtest used daily candles only. It could not validate an engine that
reads daily, 1-hour, 15-minute and 5-minute data. In particular, the daily-only
test made volume confirmation look like the main blocker: 924 volume failures
across 1,127 candidates. When the live engine's 15-minute volume input was
supplied, volume failed only 19 times across 270 candidates.

v1.3 adds `BacktestEngine.runMultiTimeframe(...)`. It supplies all four real
timeframe inputs and filters intraday bars to before 16:00 ET on each decision
day. The daily-only `run(...)` remains available for comparison and is labelled
`daily-only`; it must not be presented as a full-engine validation.

## Data and execution assumptions

| Item | Assumption |
|---|---|
| Daily history | Yahoo `1d`, 5 years |
| 1-hour history | Yahoo `1h`, 2 years |
| 15-minute history | Yahoo `15m`, 60 days |
| 5-minute history | Yahoo `5m`, 60 days |
| Signal timing | Daily close |
| Execution | Next daily close |
| Commission | 5 bps |
| Slippage | 2 bps |
| Position | One unit per signal; long for CALL, short for PUT |
| Costs | Applied to every directional signal |
| Look-ahead | No; intraday bars are cut before 16:00 ET and the daily prefix ends at the signal day |

The free 15m/5m history limits the full four-timeframe test to 59 daily decision
points per ticker. That is a small sample and one market regime. No accuracy or
profitability claim is made from it.

## Chronological splits

The full multi-timeframe window was split 60% training, 20% validation and 20%
out-of-sample test. The test segment was never used to choose a policy.

For 59 bars per ticker:

- Training: 35 decision points
- Validation: 12 decision points
- Test: 12 decision points

The daily-only comparison used a longer window from the same 5-year history.

## Aggregate results

### Full four-timeframe, v1.2 policy vs v1.3 default

v1.2 is reproduced with the old three-bar failed-breakout lookback. v1.3 uses
the corrected one-bar lookback. All other thresholds are unchanged.

| Split | Policy | Signals | Accuracy | Average return | Average drawdown |
|---|---|---:|---:|---:|---:|
| Train | v1.2 | 8 | 62.5% | -0.05% | 0.28% |
| Train | v1.3 | 9 | 66.7% | +0.08% | 0.28% |
| Validation | v1.2 | 8 | 62.5% | +0.94% | 0.14% |
| Validation | v1.3 | 8 | 62.5% | +0.94% | 0.14% |
| Test | v1.2 | 3 | 33.3% | -0.76% | 0.87% |
| Test | v1.3 | 3 | 33.3% | -0.76% | 0.87% |

The test sample has only three signals across all eight tickers. That is not
enough to establish an edge. The v1.3 change does not improve the out-of-sample
result.

### Daily-only comparison

| Split | Policy | Signals | Accuracy | Average return | Average drawdown |
|---|---|---:|---:|---:|---:|
| Train | v1.2 | 28 | 50.0% | -1.63% | 3.38% |
| Train | v1.3 | 37 | 51.4% | -1.60% | 3.60% |
| Validation | v1.2 | 4 | 0.0% | -1.77% | 1.77% |
| Validation | v1.3 | 4 | 0.0% | -1.77% | 1.77% |
| Test | v1.2 | 5 | 0.0% | -1.18% | 1.18% |
| Test | v1.3 | 6 | 0.0% | -1.20% | 1.20% |

Daily-only test signals were all wrong in this sample. This reinforces that the
daily-only design is not a valid proxy for the full engine.

## Per-ticker out-of-sample comparison

Full four-timeframe test, 12 decision points per ticker. Return is the average
per-ticker strategy return after costs; drawdown is per-ticker maximum drawdown.

| Ticker | v1.2 signals | v1.2 accuracy | v1.2 false rate | v1.2 return | v1.3 signals | v1.3 accuracy | v1.3 false rate | v1.3 return | Candidates |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| AAPL | 0 | — | — | +0.00% | 0 | — | — | +0.00% | 8 |
| MSFT | 0 | — | — | +0.00% | 0 | — | — | +0.00% | 6 |
| NVDA | 0 | — | — | +0.00% | 0 | — | — | +0.00% | 10 |
| AMZN | 0 | — | — | +0.00% | 0 | — | — | +0.00% | 8 |
| META | 0 | — | — | +0.00% | 0 | — | — | +0.00% | 7 |
| GOOGL | 1 | 0.0% | 100.0% | -6.41% | 1 | 0.0% | 100.0% | -6.41% | 8 |
| TSLA | 0 | — | — | +0.00% | 0 | — | — | +0.00% | 7 |
| SPY | 2 | 50.0% | 50.0% | +0.36% | 2 | 50.0% | 50.0% | +0.36% | 7 |

There is no per-ticker out-of-sample improvement. AAPL, MSFT, NVDA, AMZN, META
and TSLA produced no test signal under either policy. GOOGL produced one losing
PUT. SPY produced two PUTs, one correct.

## Policies evaluated but not enabled

The following were tested on the same chronological split and rejected because
the out-of-sample result did not support them:

| Variant | Test signals | Test accuracy | Decision |
|---|---:|---:|---|
| v1.2 (3-bar failed-breakout lookback) | 3 | 33.3% | baseline |
| v1.3 one-bar failed-breakout lookback | 3 | 33.3% | enabled as a logic fix |
| Confidence threshold 50 | 3 | 33.3% | not enabled |
| Distance threshold 1.00 ATR (stricter) | 2 | 0.0% | not enabled |
| Distance threshold 1.50 ATR (stricter) | 1 | 0.0% | not enabled |
| Non-breakout trend mode | 3 | 33.3% | not enabled |
| Trend mode + 1.00 ATR distance | 2 | 0.0% | not enabled |

The non-breakout mode exists in `AnalysisConfig.allowNonBreakoutDirectional` so
the experiment is reproducible, but the production default is `false`.

## Metrics reported

`BacktestMetrics` reports:

- Directional signals, CALL count, PUT count, WAIT count
- Directional accuracy
- CALL precision and recall
- PUT precision and recall
- False-signal rate
- Signal frequency
- Total return after costs
- Maximum drawdown
- Sharpe ratio
- Average trade return

`BacktestDiagnostics` additionally reports candidate counts, per-check failure
counts and timeframe coverage. Failure counts are not mutually exclusive.

## How to reproduce

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH

MAG7_AUDIT=1 ./gradlew :app:testDebugUnitTest \
  --tests '*EngineAuditIntegrationTest' --no-daemon --console=plain

MAG7_POLICY=1 ./gradlew :app:testDebugUnitTest \
  --tests '*PolicyValidationIntegrationTest' --no-daemon --console=plain
```

## Limitations

- 15m/5m history is limited to about 60 days by the free provider.
- The out-of-sample test has 12 trading days per ticker.
- One recent regime is represented.
- Results are next-daily-close directional outcomes, not option P/L.
- No intraday stop, target, spread, liquidity or fill model is included.
- The sample cannot establish accuracy, profitability or superiority.
