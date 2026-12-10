# Mag 7 Pulse 1.3 — Multi-Factor Signal Engine

The engine is deterministic and lives in
`app/src/main/java/com/mag7pulse/tracker/analysis/`. It is separate from the UI
and network access. It produces a **directional classification**
(`CALL`, `PUT`, `WAIT`), not a probability and not a trade recommendation.

## Components

| Component | Responsibility |
|---|---|
| `MarketDataValidator` | Ordering, duplicates, unfinished candles, invalid OHLC, gaps, stale data, missing volume |
| `TechnicalIndicatorCalculator` | EMA, SMA, RSI, MACD, ATR, Bollinger, ADX/+DI/-DI, ROC, relative volume, VWAP, swing points, slope |
| `TrendAnalyzer` | Daily, 1-hour, 15-minute and 5-minute EMA alignment, slope and ADX |
| `MomentumAnalyzer` | RSI, MACD, histogram direction and ROC |
| `VolumeAnalyzer` | Relative volume, volume average and VWAP |
| `VolatilityAnalyzer` | ATR%, Bollinger width, expansion, abnormal movement |
| `SupportResistanceAnalyzer` | Previous-day High/Low/Close, swings, breakouts, failed breakouts, ATR distance |
| `MarketRegimeAnalyzer` | Strong/weak up/down trend, sideways, high volatility |
| `SignalScoringEngine` | Normalized bullish/bearish scores, data quality, confidence |
| `SignalDecisionEngine` | CALL/PUT/WAIT rules, all-check diagnostics and conflict suppression |
| `SignalExplanationGenerator` | Supporting evidence, caution reasons and diagnostics |
| `BacktestEngine` | Daily-only and full four-timeframe chronological evaluation |

## Timeframes

| Timeframe | Yahoo interval/range | Use |
|---|---|---|
| Daily | `1d`, `1y` live / up to 5y in audit | Primary trend, levels, ATR, regime |
| 1-hour | `1h`, `3mo` live / up to 2y in audit | Intermediate trend and momentum |
| 15-minute | `15m`, `5d` live / up to 60d in audit | Intraday direction, volume, VWAP |
| 5-minute | `5m`, `1d` live / up to 60d in audit | Intraday confirmation |

Only completed candles are used. The last unfinished candle is dropped. If a
timeframe is missing, stale or invalid, its factor is marked unavailable. The
engine never fabricates or silently substitutes candles.

For historical multi-timeframe backtests, `AnalysisInput.intradayNowMillis`
lets daily bars use the next daily boundary while intraday bars use 16:00 ET on
the signal day. This keeps the daily candle complete and the intraday bars fresh
without exposing future bars.

## Indicator formulas

- **EMA**: seed with the SMA of the first `n` values, then
  `EMA_t = value_t * α + EMA_{t-1} * (1-α)`, `α = 2/(n+1)`.
- **RSI 14**: Wilder average gain/loss; `100 - 100/(1 + avgGain/avgLoss)`.
- **MACD**: EMA12 - EMA26; signal is EMA9 of the MACD line; histogram is
  MACD - signal.
- **ATR 14**: Wilder average of true range, where true range includes the
  previous close.
- **Bollinger**: 20-period SMA, population standard deviation, ±2σ; width is
  `(upper - lower) / middle`.
- **ADX 14**: Wilder-smoothed +DM, -DM and true range; +DI/-DI; DX; ADX.
- **ROC**: `(last - value[n]) / value[n] * 100`.
- **Relative volume**: last volume / average of the previous 20 volumes.
- **VWAP**: sum(typical price × volume) / sum(volume), where typical price is
  `(high + low + close)/3`.
- **Swing high/low**: a bar whose high/low is strictly beyond `lookback` bars
  on both sides. Default lookback is 2.

## Scoring

Factor weights are defined in `FactorWeights` and sum to 1.0:

| Factor | Weight |
|---|---:|
| Daily trend | 0.22 |
| 1-hour trend | 0.18 |
| Intraday 15m/5m trend | 0.12 |
| Momentum | 0.18 |
| Volume | 0.10 |
| Support/resistance | 0.12 |
| Volatility suitability | 0.08 |

Each available factor produces a bullish score and a bearish score from 0 to
100. The weighted average is computed only over available factors; unavailable
weights are not silently reassigned. Correlated indicators inside a timeframe
are combined into that timeframe's factor rather than counted as separate
independent votes.

`dataQualityScore` is built from timeframe availability (daily 30, 1-hour 20,
15-minute 10, 5-minute 10), momentum 10, volume 10, volatility 5 and levels 5,
with a penalty when fewer than the required timeframes are available.

```text
confidence = difference * 0.65 + dataQuality * 0.25 + trendStrength * 0.10
```

This is a heuristic score. It is **not calibrated** and is **not a
probability**. The audit found that it double-counts the score difference and
can make the 55 confidence threshold unreachable even with perfect data. It was
left unchanged because the out-of-sample evidence did not justify a replacement
formula. See `SIGNAL_AUDIT.md`.

## Decision policy

Default thresholds are in `AnalysisConfig`:

| Setting | Default |
|---|---:|
| Minimum data quality | 55 |
| Minimum confidence | 55 |
| Minimum bullish score | 58 |
| Minimum bearish score | 58 |
| Minimum score difference | 12 |
| Maximum opposing score | 45 |
| Maximum ATR% | 8.0 |
| Minimum ATR% | 0.10 |
| Minimum distance to opposing level (ATR) | 0.75 |
| Required trend timeframes | 2 |
| Volume confirmation required | true |
| Momentum confirmation required | true |
| Failed-breakout lookback | 1 daily bar |
| Non-breakout trend mode | disabled |

The parameter name `maxDistanceToOpposingLevelAtr` is historical. In the
decision check it is a **minimum required headroom**: a candidate must have at
least that many ATRs before the next opposing swing level.

### CALL checks

1. Regular price is valid.
2. Previous completed day High/Low are valid.
3. Data quality ≥ threshold.
4. Regime is not high-volatility or sideways.
5. Independent timeframe count ≥ threshold.
6. Volume factor is available and confirms bullish.
7. Momentum factor is available and confirms bullish.
8. Price is above the previous completed day's High (breakout basis), or the
   optional non-breakout trend mode is enabled and the trend is bullish.
9. Daily trend is not bearish.
10. 1-hour trend is not bearish.
11. No failed breakout in the configured lookback window (breakout basis only).
12. Bullish score ≥ threshold.
13. Bearish score ≤ opposing limit.
14. Score difference ≥ threshold.
15. Confidence ≥ threshold.
16. Enough ATR headroom before the next resistance.

PUT is the mirror below the previous completed day's Low. The default policy
does not force a trend-basis signal; `allowNonBreakoutDirectional` defaults to
`false` because the out-of-sample test did not support it.

### WAIT

WAIT is returned when any check fails, including:

- Price inside the previous-day range with no enabled trend candidate.
- Sideways or high-volatility regime.
- Conflicting higher-timeframe trend.
- Missing volume or momentum confirmation.
- Recent failed breakout.
- Weak score, low confidence or strong opposing evidence.
- Missing, stale, invalid or insufficient data.
- Too close to the next opposing level.

## Decision diagnostics

Every engine decision carries a `DecisionDiagnostics` object:

- Candidate: `BULLISH`, `BEARISH` or `NONE`
- Basis: `BREAKOUT`, `TREND` or `NONE`
- Every `DecisionCheck` with id, label, pass/fail and detail
- All rejection reasons
- Applied thresholds

This is shown on the detail screen and the Diagnostics screen, never on the
clean main screen. `BacktestDiagnostics` aggregates the same failed checks across
a backtest. Counts are not mutually exclusive because one candidate can fail
several checks.

## Data quality and limitations

- Yahoo/Stooq are free, unofficial, delayed sources.
- Daily/intraday data can be missing, stale or rate-limited.
- Outside market hours, intraday candles are stale and intraday factors become
  unavailable; the engine then returns WAIT.
- Volume may be missing; volume confirmation then fails and the engine waits.
- Yahoo adjusted vs unadjusted price consistency is not guaranteed; the engine
  does not silently mix sources within a single timeframe.
- Extended-hours prices are not part of the analysis engine and never change
  the signal.
- No AI model is used. This is a deterministic technical rule engine.
- The backtest does not establish that the engine is profitable or accurate.

See `SIGNAL_AUDIT.md` for the actual rejection counts and `BACKTEST.md` for the
chronological methodology and results.
