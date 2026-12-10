# Mag 7 Pulse 1.3 — Signal-Frequency Root-Cause Audit

Date: 2026-12-10

This audit uses real Yahoo Finance history. No candles, prices or outcomes are
fabricated. The audit code is opt-in:

```bash
MAG7_AUDIT=1 ./gradlew :app:testDebugUnitTest \
  --tests '*EngineAuditIntegrationTest' --no-daemon --console=plain
```

## Executive summary

The low v1.2 signal count was **not** caused by a shortage of candidates.
Price was outside the previous completed day's High/Low on:

- **1,127 of 2,000 daily bars (56.4%)** across the eight tickers.
- **270 of 472 multi-timeframe daily decision points (57.2%)**.

The low output came from applying a long conjunction of independent hard gates.
A candidate had to pass data quality, regime, timeframe availability, volume,
momentum, trend, failed-breakout, score, opposing-score, score-difference,
confidence and distance-to-opposing-level checks at the same time.

Two specific findings changed the diagnosis:

1. **The v1.2 daily-only backtest made volume look like the main blocker.**
   With daily data only, volume confirmation failed 924 times across 1,127
   candidates. When the live engine's 15-minute volume input was supplied, the
   volume failure count fell to **19 of 270** candidates. The daily-only test
   was therefore not a valid test of the multi-timeframe engine.
2. **With the correct intraday inputs, distance-to-opposing-level and the
   confidence formula were the dominant blockers.** Distance failed 238 times
   and confidence failed 132 times out of 270 candidates. The confidence
   formula double-counts the bull/bear score difference, so a 55 confidence
   threshold can be mathematically unreachable even with perfect data quality.

The v1.2 failed-breakout rule also looked back three daily bars. That could veto
a fresh setup because of a two-day-old failure. v1.3 changes the default
lookback to one bar. This is a logic correction, not a threshold reduction.

## Data used

| Input | Yahoo interval | Range used | Notes |
|---|---|---|---|
| Daily | `1d` | 5 years | 1,254 bars for AAPL; 250 evaluated daily bars per ticker |
| 1-hour | `1h` | 2 years | 3,484 bars for AAPL |
| 15-minute | `15m` | 60 days | 1,550 bars for AAPL |
| 5-minute | `5m` | 60 days | 4,646 bars for AAPL |

The 15m/5m window is the free Yahoo limit. The full four-timeframe test therefore
has **59 daily decision points per ticker**, not years of history. That is a
real limitation, not a result to hide.

### Multi-timeframe alignment

For each daily decision bar:

- The daily prefix ends at that trading day.
- The daily validation clock is the next daily boundary, so the current daily
  candle is complete.
- 1h/15m/5m bars are filtered to timestamps **before 16:00 ET** on that day.
- The intraday validation clock is 16:00 ET, so the last intraday bar is fresh
  but no future bar is visible.
- The signal price is the daily close; the next daily close is used for the
  outcome.
- Execution assumes the next daily close, with 5 bps commission and 2 bps
  slippage.

No future candle is supplied to the analysis.

## Actual rejection counts — daily-only

These are the v1.3 audit counts on the last 250 daily bars per ticker. The
counts are **not mutually exclusive**: one candidate can fail several checks.

| Ticker | Bars | Candidates | Bull | Bear | None | Signals | Distance | Confidence | Daily trend | Volume | Momentum | Regime |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| AAPL | 250 | 136 | 78 | 58 | 114 | 2 | 99 | 93 | 43 | 116 | 49 | 21 |
| MSFT | 250 | 134 | 64 | 70 | 116 | 1 | 120 | 97 | 40 | 104 | 45 | 20 |
| NVDA | 250 | 152 | 71 | 81 | 98 | 3 | 121 | 120 | 57 | 120 | 57 | 35 |
| AMZN | 250 | 141 | 69 | 72 | 109 | 1 | 128 | 120 | 55 | 115 | 61 | 31 |
| META | 250 | 132 | 62 | 70 | 118 | 1 | 121 | 100 | 46 | 104 | 47 | 22 |
| GOOGL | 250 | 135 | 68 | 67 | 115 | 2 | 64 | 110 | 44 | 115 | 58 | 21 |
| TSLA | 250 | 151 | 71 | 80 | 99 | 3 | 144 | 127 | 51 | 125 | 61 | 32 |
| SPY | 250 | 146 | 83 | 63 | 104 | 3 | 83 | 105 | 40 | 125 | 55 | 32 |
| **Total** | **2,000** | **1,127** | **566** | **561** | **873** | **16** | **880** | **872** | **376** | **924** | **433** | **214** |

Other daily-only failures:

| Check | Failures |
|---|---:|
| Bullish score below threshold | 377 |
| Bearish score below threshold | 379 |
| Opposing score too strong | 163 |
| Score difference too small | 172 |
| Failed breakout | 0 after the v1.3 one-bar fix |
| Data quality below threshold | 0 |
| Timeframe count below threshold | 0 in daily-only mode |

## Actual rejection counts — full four-timeframe audit

These are the v1.3 default-policy counts with daily + 1h + 15m + 5m inputs.

| Ticker | Bars | Candidates | Bull | Bear | None | Signals | Distance | Confidence | Daily trend | Volume | Momentum | Regime |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| AAPL | 59 | 32 | 20 | 12 | 27 | 5 | 26 | 15 | 12 | 1 | 3 | 0 |
| MSFT | 59 | 28 | 11 | 17 | 31 | 2 | 24 | 11 | 10 | 1 | 0 | 4 |
| NVDA | 59 | 41 | 15 | 26 | 18 | 3 | 35 | 17 | 11 | 5 | 3 | 16 |
| AMZN | 59 | 33 | 17 | 16 | 26 | 0 | 33 | 19 | 12 | 2 | 3 | 11 |
| META | 59 | 32 | 15 | 17 | 27 | 0 | 32 | 17 | 10 | 2 | 4 | 4 |
| GOOGL | 59 | 33 | 12 | 21 | 26 | 6 | 25 | 13 | 9 | 2 | 2 | 5 |
| TSLA | 59 | 37 | 18 | 19 | 22 | 0 | 37 | 23 | 14 | 4 | 1 | 5 |
| SPY | 59 | 34 | 18 | 16 | 25 | 4 | 26 | 17 | 10 | 2 | 1 | 12 |
| **Total** | **472** | **270** | **126** | **144** | **202** | **20** | **238** | **132** | **88** | **19** | **17** | **57** |

Other four-timeframe failures:

| Check | Failures |
|---|---:|
| Bullish score below threshold | 50 |
| Bearish score below threshold | 63 |
| Opposing score too strong | 4 |
| Score difference too small | 31 |
| 1-hour trend conflict | 16 |
| Failed breakout | 0 after the v1.3 one-bar fix |
| Data quality below threshold | 0 |
| Timeframe count below threshold | 0 |

## Interpretation by condition

| Condition | Verdict |
|---|---|
| Previous-day breakout requirement | **Not the frequency bottleneck by itself.** 57% of bars had a breakout candidate. It is still a hard trigger for the default policy. |
| Minimum data-quality threshold | **Not the cause.** No candidate failed data quality in either audit. |
| Required timeframe availability | **Not the cause in the live configuration.** All four timeframes were available on 58/59 or 59/59 bars. |
| Volume confirmation | **Dominant in daily-only, minor with real intraday volume.** 924 daily-only failures versus 19 multi-timeframe failures. The daily-only test was the wrong design. |
| Momentum confirmation | **Secondary.** 433 daily-only failures; 17 multi-timeframe failures. |
| Market-regime filter | **Secondary.** 214 daily-only; 57 multi-timeframe. Mostly genuine high-volatility or sideways conditions. |
| Conflicting trend rules | **Material.** 376 daily-trend and 16 1-hour-trend conflicts in the full test. |
| Distance to opposing level | **Largest full-engine blocker.** 238/270 candidates failed the 0.75-ATR headroom rule. |
| Confidence threshold | **Material and structurally double-counted.** 132/270 failed; the formula uses score difference twice in effect. |
| Failed-breakout rule | **Implementation defect.** The three-bar lookback could veto a new setup using old evidence. Fixed to one bar by default. |
| Conjunction of all gates | **The real root cause.** Even generous per-gate pass rates produce a very small joint probability. |

## Why confidence is especially restrictive

The current formula is:

```text
confidence = difference * 0.65 + dataQuality * 0.25 + trendStrength * 0.10
```

With perfect data quality (100) and trend strength (100), a 55 confidence
threshold still needs:

```text
difference >= (55 - 25 - 10) / 0.65 = 30.8
```

The separate `minScoreDifference` is only 12. The confidence gate is therefore
a hidden, much stricter score-difference gate. It was left unchanged because
the out-of-sample test did not justify a replacement formula.

## Policy comparison and validation

Policies were compared chronologically:

- 60% training
- 20% validation
- 20% out-of-sample test

The test segment was never used to choose the policy.

### Aggregate full four-timeframe results

| Split | Policy | Signals | Accuracy | Average return | Average drawdown |
|---|---|---:|---:|---:|---:|
| Train | v1.2 (3-bar failed-breakout lookback) | 8 | 62.5% | -0.05% | 0.28% |
| Train | v1.3 (1-bar lookback) | 9 | 66.7% | +0.08% | 0.28% |
| Validation | v1.2 | 8 | 62.5% | +0.94% | 0.14% |
| Validation | v1.3 | 8 | 62.5% | +0.94% | 0.14% |
| Test | v1.2 | 3 | 33.3% | -0.76% | 0.87% |
| Test | v1.3 | 3 | 33.3% | -0.76% | 0.87% |

### Aggregate daily-only results

| Split | Policy | Signals | Accuracy | Average return | Average drawdown |
|---|---|---:|---:|---:|---:|
| Train | v1.2 | 28 | 50.0% | -1.63% | 3.38% |
| Train | v1.3 | 37 | 51.4% | -1.60% | 3.60% |
| Validation | v1.2 | 4 | 0.0% | -1.77% | 1.77% |
| Validation | v1.3 | 4 | 0.0% | -1.77% | 1.77% |
| Test | v1.2 | 5 | 0.0% | -1.18% | 1.18% |
| Test | v1.3 | 6 | 0.0% | -1.20% | 1.20% |

The one-bar failed-breakout correction increased training signals slightly. It
did **not** improve the out-of-sample result. v1.3 therefore makes no accuracy
or profitability claim.

### Evaluated but not enabled

The following were tested but not enabled because the out-of-sample evidence did
not support them:

- Lower confidence threshold (50): no full-timeframe test improvement.
- Relaxed distance threshold (0.50): more candidates, no reliable test edge.
- Stricter distance threshold (1.00 or 1.50): fewer signals, still no edge.
- Non-breakout trend candidate mode: more candidates, same test result.
- Non-breakout mode plus relaxed confidence/distance: no test improvement.

The default v1.3 policy keeps the v1.2 thresholds. Only the failed-breakout
lookback bug was corrected.

## Limitations

- Yahoo's free 15m/5m history is limited to about 60 days, so the full
  four-timeframe out-of-sample window is only about 12 trading days per ticker.
- The sample covers one recent market regime, not multiple years.
- Results are directional classifications on the next daily close, not option
  returns, spreads, fills or intraday exits.
- No paid intraday history was purchased.
- No physical Android device was available for installation testing.
- A small sample cannot establish accuracy, profitability or superiority.

---

# v1.6 audit addendum — 2026-12-10

This addendum records the v1.6 engine audit. It does **not** replace the v1.3
analysis above and does **not** claim the engine is profitable or reliable.

## Scope

- 11 symbols: AAPL, MSFT, NVDA, AMZN, META, GOOGL, TSLA, SPY, VEEV, GLD, SLV.
- Yahoo live history only; Stooq was not called.
- Two audit modes:
  - daily + H1 + 15m + 5m;
  - daily only.
- The v1.6 changes add Yahoo intraday, freshness, session bounds, wait
  explanations and signal-change history. They do not change the daily signal
  thresholds or scoring weights.

## Command and result

```bash
MAG7_AUDIT=1 ./gradlew :app:testDebugUnitTest --tests '*EngineAuditIntegrationTest' --no-daemon --console=plain
```

Result: **2 tests passed, 0 failures**.

## Aggregate output

| Audit | Bars | Candidates | Signals | Coverage |
| --- | ---: | ---: | ---: | --- |
| Multi-timeframe | 649 | 378 | 34 | daily + H1 + 15m + 5m |
| Daily only | 2,750 | 1,585 | 54 | daily only |

## Rejection reasons

Multi-timeframe rejection counts:

| Reason | Count |
| --- | ---: |
| confidence | 187 |
| distance | 313 |
| daily trend | 127 |
| bullish score | 85 |
| bearish score | 78 |
| regime | 65 |
| score difference | 52 |
| volume | 36 |
| momentum | 31 |
| hourly trend | 28 |
| opposing score | 10 |

Daily-only rejection counts:

| Reason | Count |
| --- | ---: |
| volume | 1,275 |
| distance | 1,192 |
| confidence | 1,189 |
| momentum | 595 |
| bullish score | 531 |
| daily trend | 523 |
| bearish score | 501 |
| regime | 284 |
| opposing score | 235 |
| score difference | 231 |

A check can fail for more than one reason, so counts are not mutually exclusive.

## Interpretation

- The engine remains highly selective. Most candidates are rejected by
  confidence and distance.
- The multi-timeframe mode produced 34 signals from 378 candidates; daily-only
  produced 54 from 1,585.
- The audit is a diagnostic, not evidence of edge. It does not include
  transaction costs, slippage, survivorship handling or a full backtest.
- No threshold was changed to make the output look better. The observed WAIT
  results during the live v1.6 run are reported honestly.

## Data-quality observations from the same v1.6 validation

- Yahoo returned 1m, 5m and 15m candles for all 11 symbols.
- Live provider ages were mostly 0.1–7.1 seconds; VEEV reached 65.7 seconds.
- The original 60-second regular stale threshold incorrectly marked that VEEV
  quote as stale. The regular threshold is now 120 seconds.
- The app never labels Yahoo or SIP as `LIVE`.
- Alpaca IEX is optional; if it is absent, Yahoo is used per ticker.
- SIP history remains research-only and is labelled delayed at least 15 minutes.

---

# v1.6.1 addendum — UI and signal-history presentation only

v1.6.1 does not change the signal engine or any signal threshold. The v1.6 audit
results above remain the latest engine evidence:

- Multi-timeframe audit: 649 bars, 378 candidates, 34 signals.
- Daily-only audit: 2,750 bars, 1,585 candidates, 54 signals.
- No threshold or scoring change was made.

The v1.6.1 work is limited to:

- A compact home row that shows only symbol, price, current signal, source,
  quality and freshness.
- WAIT explanations retained on the individual stock detail screen.
- A per-ticker **Last 5 Signal Changes** section on the detail screen.
- New signal-change records carrying the transition price and freshness.
- Legacy history records remaining readable without a fabricated price.

Signal history is still created only by the existing `SignalChangeTracker` when
a validated signal genuinely changes. Duplicate, unchanged, stale, unavailable,
invalid or partial-refresh observations do not create records. The current
signal is displayed separately from the historical rows.

The full v1.6.1 test suite reports **218 tests, 0 failures, 0 errors, 6 skipped**.
The six skipped tests are the opt-in live/audit tests. No engine audit result was
re-run or rewritten for this UI-only release.
