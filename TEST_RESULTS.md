# Mag 7 Pulse — Test Results

Date: 2026-12-09  
Environment: Debian 13, JDK 21.0.13.1, Gradle 8.7, Android Gradle Plugin
8.5.2, Kotlin 1.9.24, Android SDK platform 34, build-tools 34.0.0.

## Commands

```bash
./gradlew testDebugUnitTest --no-daemon --console=plain
./gradlew assembleDebug --no-daemon --console=plain
```

Result:

```text
BUILD SUCCESSFUL
41 actionable tasks: 5 executed, 36 up-to-date
```

## Offline unit tests

| Test class | Tests | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|
| `SignalTest` | 12 | 0 | 0 | 0 |
| `RepositoryParseTest` | 22 | 0 | 0 | 0 |
| `NotifierTest` | 5 | 0 | 0 | 0 |
| `UiFormatTest` | 3 | 0 | 0 | 0 |
| `LiveProviderIntegrationTest` (opt-in) | 1 | 0 | 0 | 1 |
| **Total** | **43** | **0** | **0** | **1** |

The single skipped test is the opt-in network test. It is skipped by default
so normal runs are deterministic and offline. All 42 offline tests passed.

## What the offline tests verify

- CALL / PUT / WAIT, including exactly-at-level = WAIT.
- Prices just inside and just outside support/resistance.
- Zero, negative, NaN and infinite prices never produce CALL or PUT.
- Distance text and day-change calculation with zero/NaN previous close.
- Exactly eight tickers, with no duplicates: AAPL, MSFT, NVDA, AMZN, META,
  GOOGL, TSLA, SPY.
- Stooq live CSV parsing, whitespace handling, invalid rows and inconsistent
  high/low bars.
- Stooq daily previous-completed-day selection, including today-only and
  invalid-row cases.
- Yahoo live chart parsing, 1-hour change, zero price and malformed JSON.
- Yahoo daily previous-completed-day selection in the exchange timezone,
  including today-only and null-bar cases.
- Provider priority: Stooq first, Yahoo second, mock last.
- Exact source labels: `DELAYED • Stooq`, `DELAYED • Yahoo`, `MOCK DATA`,
  and `(est. levels)` when previous-day levels are estimated.
- Mock fallback produces a valid quote with a positive price and support
  below resistance.
- Notification duplicate prevention: first sight = no notification, same
  signal = no repeat, WAIT = none.
- Price/percent formatting and signal colors.

## Live provider test

Command:

```bash
MAG7_LIVE_TEST=1 ./gradlew testDebugUnitTest \
  --tests '*LiveProviderIntegrationTest' --rerun-tasks --no-daemon --console=plain --info
```

Result: **BUILD SUCCESSFUL**, test passed, all eight tickers returned real
Yahoo Finance data. Stooq was not available from the build network; the
fallback selected Yahoo for every ticker.

Captured output (2026-12-09):

```text
AAPL  price=352.27 support=348.16 resistance=354.70 prevClose=354.05 change1h=0.9543  signal=WAIT source=DELAYED • Yahoo
MSFT  price=457.89 support=460.69 resistance=477.83 prevClose=476.88 change1h=0.7547  signal=PUT  source=DELAYED • Yahoo
NVDA  price=132.82 support=128.75 resistance=132.93 prevClose=129.86 change1h=1.2193  signal=WAIT source=DELAYED • Yahoo
AMZN  price=257.55 support=255.66 resistance=261.56 prevClose=259.43 change1h=0.5466  signal=WAIT source=DELAYED • Yahoo
META  price=651.17 support=655.20 resistance=669.30 prevClose=660.62 change1h=0.5994  signal=PUT  source=DELAYED • Yahoo
GOOGL price=282.54 support=283.87 resistance=290.39 prevClose=284.55 change1h=0.8171  signal=PUT  source=DELAYED • Yahoo
TSLA  price=349.02 support=351.93 resistance=366.54 prevClose=364.70 change1h=-1.1758 signal=PUT  source=DELAYED • Yahoo
SPY   price=724.75 support=719.36 resistance=725.82 prevClose=724.36 change1h=0.6625  signal=WAIT source=DELAYED • Yahoo
```

Signal checks against the rule:

| Ticker | Price | Support | Resistance | Expected | Actual |
|---|---:|---:|---:|---|---|
| AAPL | 352.27 | 348.16 | 354.70 | WAIT | WAIT |
| MSFT | 457.89 | 460.69 | 477.83 | PUT | PUT |
| NVDA | 132.82 | 128.75 | 132.93 | WAIT | WAIT |
| AMZN | 257.55 | 255.66 | 261.56 | WAIT | WAIT |
| META | 651.17 | 655.20 | 669.30 | PUT | PUT |
| GOOGL | 282.54 | 283.87 | 290.39 | PUT | PUT |
| TSLA | 349.02 | 351.93 | 366.54 | PUT | PUT |
| SPY | 724.75 | 719.36 | 725.82 | WAIT | WAIT |

The AAPL support/resistance values were cross-checked against Yahoo daily
bars: 2026-12-08 High 354.70 / Low 348.16, while the 2026-12-09 bar
(High 353.84 / Low 348.14) was correctly excluded. This confirms that
today's changing high/low is not used as yesterday's levels.

## Stooq provider status

From the build network on 2026-12-09:

- Stooq live CSV: HTTP 404.
- Stooq daily CSV: HTTP 200 with a JavaScript bot-verification page, not CSV.

The app handles both as failures and falls through to Yahoo. Stooq parsing
and daily-level selection are verified with fixtures in
`RepositoryParseTest`, not with a live Stooq response.

## Mock fallback status

`mockSourceWhenBothRealProvidersFail` forces both real providers to return
nothing. The resulting quote is valid, has a positive price, support below
resistance, and the exact `MOCK DATA` label. `mockQuoteIsValidAndLabelled`
checks the same path directly.

## Device testing

No Android phone or emulator was attached to the build environment.
Physical installation was **not** tested. The APK was verified with
`aapt dump badging` and `apksigner verify`.
