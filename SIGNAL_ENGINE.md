# Mag 7 Pulse — Multi-Factor Signal Engine

The engine is deterministic and lives in
`app/src/main/java/com/mag7pulse/tracker/analysis/`. It is separate from the
UI and from network access.

It produces a **directional classification** (`CALL`, `PUT`, `WAIT`), not a
probability and not a trade recommendation. `CALL` means bullish directional
evidence; `PUT` means bearish directional evidence. There is no options
execution.

## Components

| Component | Responsibility |
|---|---|
| `MarketDataValidator` | Ordering, duplicates, unfinished candles, invalid OHLC, gaps, stale data, missing volume |
| `TechnicalIndicatorCalculator` | EMA, SMA, RSI, MACD, ATR, Bollinger, ADX/+DI/-DI, ROC, relative volume, VWAP, swing points, slope |
| `TrendAnalyzer` | Daily, 1-hour, 15-minute and 5-minute EMA alignment, slope and ADX |
| `MomentumAnalyzer` | RSI, MACD, histogram direction and ROC |
| `VolumeAnalyzer` | Relative volume, volume average, VWAP and breakout volume |
| `VolatilityAnalyzer` | ATR%, Bollinger width, expansion, abnormal movement |
| `SupportResistanceAnalyzer` | Previous-day High/Low/Close, swings, zones, breakouts, failed breakouts, ATR distance |
| `MarketRegimeAnalyzer` | Strong/weak up/down trend, sideways, high volatility |
| `SignalScoringEngine` | Normalized bullish/bearish scores, data quality, confidence |
| `SignalDecisionEngine` | CALL/PUT/WAIT rules and conflict suppression |
| `SignalExplanationGenerator` | Supporting and opposing evidence for the detail screen |
| `BacktestEngine` | Chronological no-look-ahead evaluation and metrics |

## Timeframes

| Timeframe | Yahoo interval/range | Use |
|---|---|---|
| Daily | `1d`, `1y` | Primary trend, levels, ATR, regime |
| 1-hour | `1h`, `3mo` | Intermediate trend and momentum |
| 15-minute | `15m`, `5d` | Intraday direction, volume, VWAP |
| 5-minute | `5m`, `1d` | Entry confirmation |

Only completed candles are used. The last unfinished candle is dropped. If a
timeframe is missing, stale or invalid, its factor is marked unavailable. The
engine never fabricates or silently substitutes candles.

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
with a penalty when fewer than the required timeframes are available. Missing
validation data lowers it.

`confidence = min(100, max(0, difference * 0.65 + dataQuality * 0.25 +
trendStrength * 0.10))`.

This is a heuristic score. It is **not calibrated** and is **not a
probability**.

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
| Maximum distance to opposing level (ATR) | 0.75 |
| Required trend timeframes | 2 |
| Volume confirmation required | true |
| Momentum confirmation required | true |

CALL requires:

1. Price above previous completed day's High.
2. Daily trend not bearish.
3. 1-hour trend not bearish.
4. Momentum status bullish.
5. Volume confirmed bullish.
6. No recent failed breakout.
7. Bullish score ≥ threshold.
8. Bearish score ≤ opposing limit.
9. Score difference ≥ threshold.
10. Confidence ≥ threshold.
11. Not too close to the next opposing level.

PUT is the mirror condition below previous completed day's Low.

WAIT is returned for:

- Price inside previous day's High/Low range.
- Sideways or high-volatility regime.
- Conflicting higher-timeframe trend.
- Missing volume or momentum confirmation.
- Failed breakout.
- Weak score, low confidence or strong opposing evidence.
- Missing, stale, invalid or insufficient data.
- Too close to the next opposing level.

The previous-day High/Low rule is preserved as the visible support/resistance
reference and as a necessary condition for CALL/PUT. The engine can suppress a
raw breakout to WAIT when confirmation is weak.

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
