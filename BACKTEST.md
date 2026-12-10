# Mag 7 Pulse — Backtest Methodology and Results

## Scope

The backtest evaluates the 1.2 multi-factor engine against the simple
previous-day High/Low baseline. It is a research tool, not proof of future
performance. No result here is a promise of accuracy or profit.

## Data

- Yahoo Finance daily candles, `interval=1d`, `range=2y`.
- Eight tickers: AAPL, MSFT, NVDA, AMZN, META, GOOGL, TSLA, SPY.
- Chronological order only.
- A warm-up of 220 daily bars is required before a signal can be evaluated.
- Evaluation window: the final 20% of each series (indices 400–498 for the
  2-year sample used on 2026-12-10).
- The test window was not used to choose thresholds. The configuration is
  fixed in `BacktestConfig` and `AnalysisConfig`.

## No-look-ahead rules

For a signal at bar `i`:

- The engine receives only candles `0..i`.
- The last candle is completed at its close; no future candle is present.
- The next bar `i+1` is used only after the signal is recorded, to evaluate
  the outcome.
- `BacktestTest.futureCandlesDoNotChangeEarlierSignals` changes future candles
  and confirms earlier trades are unchanged.
- Indicator functions use only data at or before the current index.

## Simulated execution

- Directional signal at the close of bar `i`.
- Next-bar close return: `(close[i+1] - close[i]) / close[i]`.
- CALL earns the return; PUT earns the negative return.
- Costs: 5 bps commission + 2 bps slippage = 7 bps per directional trade.
- No leverage, no position sizing, no compounding beyond the reported equity
  curve, no dividends, no taxes.
- WAIT means no position.
- The baseline uses the same costs and evaluation window.

## Metrics

- **Directional accuracy**: correct CALL/PUT trades / all directional trades.
- **CALL precision**: correct CALLs / all CALLs.
- **CALL recall**: correct CALLs / all up days in the window.
- **PUT precision**: correct PUTs / all PUTs.
- **PUT recall**: correct PUTs / all down days in the window.
- **False-signal rate**: incorrect directional trades / all directional trades.
- **Signal frequency**: directional trades / evaluated bars.
- **Total return**: compounded equity curve from directional trades after costs.
- **Maximum drawdown**: largest peak-to-trough equity decline.
- **Sharpe**: mean trade return / standard deviation × √252, annualized from
  the trade-return series.
- **Average trade**: mean net return per directional trade.

## Real-data results (2026-12-10 run)

Test window: 99 daily bars. Costs included.

| Ticker | Engine | Trades | Accuracy | CALL precision | PUT precision | False-signal rate | Signal frequency | Total return | Max drawdown |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| AAPL | Enhanced | 1 | 0.0% | 0.0% | — | 100.0% | 1.0% | -0.21% | 0.21% |
| AAPL | Baseline | 52 | 48.1% | 46.7% | 50.0% | 51.9% | 52.5% | -4.11% | 12.84% |
| MSFT | Enhanced | 0 | — | — | — | — | 0.0% | 0.00% | 0.00% |
| MSFT | Baseline | 52 | 40.4% | 44.4% | 36.0% | 59.6% | 52.5% | -19.24% | 25.15% |
| NVDA | Enhanced | 1 | 0.0% | 0.0% | — | 100.0% | 1.0% | -0.17% | 0.17% |
| NVDA | Baseline | 65 | 60.0% | 57.7% | 61.5% | 40.0% | 65.7% | -7.07% | 35.61% |
| AMZN | Enhanced | 1 | 0.0% | 0.0% | — | 100.0% | 1.0% | -2.39% | 2.39% |
| AMZN | Baseline | 57 | 52.6% | 41.7% | 60.6% | 47.4% | 57.6% | +14.14% | 15.63% |
| META | Enhanced | 0 | — | — | — | — | 0.0% | 0.00% | 0.00% |
| META | Baseline | 50 | 50.0% | 41.7% | 57.7% | 50.0% | 50.5% | -15.49% | 34.04% |
| GOOGL | Enhanced | 1 | 0.0% | — | 0.0% | 100.0% | 1.0% | -6.41% | 6.41% |
| GOOGL | Baseline | 58 | 44.8% | 46.2% | 43.8% | 55.2% | 58.6% | -6.51% | 22.21% |
| TSLA | Enhanced | 0 | — | — | — | — | 0.0% | 0.00% | 0.00% |
| TSLA | Baseline | 62 | 46.8% | 45.2% | 48.4% | 53.2% | 62.6% | -15.58% | 32.78% |
| SPY | Enhanced | 1 | 0.0% | 0.0% | — | 100.0% | 1.0% | -0.27% | 0.27% |
| SPY | Baseline | 59 | 40.7% | 32.1% | 48.4% | 59.3% | 59.6% | -8.12% | 10.59% |

`—` means no signal of that type, so the metric is not defined.

## Interpretation

- The enhanced engine produced **0–1 trades per ticker** in this 99-bar
  out-of-sample window. That is too small a sample to estimate accuracy,
  precision or expected return.
- The baseline produced 50–65 trades per ticker. It was profitable only for
  AMZN in this window and lost money for the other seven tickers after costs.
- The enhanced engine's one-trade results are not evidence of superiority. The
  low frequency comes from its data-quality, volume, momentum, regime and
  conflict filters. Those filters may be too strict for this sample.
- No threshold was tuned on this test window. A future validation should use a
  longer history, multiple market regimes, intraday data and a separate
  validation period before any claim is made.
- This backtest does not model slippage by order size, borrow, taxes,
  dividends, survivorship or corporate actions beyond Yahoo's adjusted data.

## Reproduce

```bash
MAG7_BACKTEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*BacktestIntegrationTest' --no-daemon --console=plain
```

The test prints a `BACKTEST_RESULTS_BEGIN` / `BACKTEST_RESULTS_END` block. The
unit-test report is under
`app/build/test-results/testDebugUnitTest/`.

## Honest conclusion

The 1.2 engine is deterministic, explainable and test-covered, but the current
real-data out-of-sample evidence does **not** establish that it is more accurate
or more profitable than the simple baseline. It should be treated as an
informational classification engine, not a validated prediction model.
