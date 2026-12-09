# Mag 7 Pulse — Test Results

Date: 2026-12-09
Environment: Debian GNU/Linux 13, JDK 21.0.13.1, Gradle 8.7, Android Gradle
Plugin 8.5.2, Kotlin 1.9.24, Android SDK platform 34, build-tools 34.0.0.

## Commands

```bash
./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

## Result

```text
BUILD SUCCESSFUL
76 tests, 0 failures, 0 errors, 0 skipped
```

The run above included the opt-in live Yahoo/Stooq test because
`MAG7_LIVE_TEST=1` was set. Without that environment variable the same suite
runs 75 offline tests and skips the single live-network test.

## Test classes

| Test class | Tests | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|
| `AlpacaStreamClientTest` | 5 | 0 | 0 | 0 |
| `LiveProviderIntegrationTest` | 1 | 0 | 0 | 0 |
| `MarketDataMergerTest` | 6 | 0 | 0 | 0 |
| `NotifierTest` | 5 | 0 | 0 | 0 |
| `RefreshControllerTest` | 4 | 0 | 0 | 0 |
| `RepositoryParseTest` | 24 | 0 | 0 | 0 |
| `SessionClockTest` | 8 | 0 | 0 | 0 |
| `SignalTest` | 15 | 0 | 0 | 0 |
| `UiFormatTest` | 8 | 0 | 0 | 0 |
| **Total** | **76** | **0** | **0** | **0** |

## What is verified

### Signal and calculations

- CALL when price is above resistance, PUT below support, WAIT inside the range.
- Exactly-at-level prices are WAIT; just-inside/just-outside boundaries are tested.
- Zero, negative, NaN and infinite prices never produce CALL or PUT.
- The signal uses the Yahoo consolidated regular-session price only.
- An IEX display price far above resistance does not change a WAIT signal.
- Stale and mock signal quality force WAIT and `WAIT — SIGNAL DATA UNAVAILABLE`.
- Extended pre/after prices do not change the signal.
- Missing Yahoo price or missing previous-day levels makes the signal unavailable.
- Day change and distance text handle zero/NaN previous close safely.
- Exactly eight tickers, no duplicates: AAPL, MSFT, NVDA, AMZN, META, GOOGL,
  TSLA, SPY.

### Sessions and daylight-saving time

- 04:00 ET pre-market, 09:30 regular, 16:00 after-hours, 20:00 overnight.
- Overnight continues until 04:00 ET.
- Friday night, Saturday and Sunday before 20:00 are closed.
- Sunday 20:00 starts the overnight session.
- Spring-forward and fall-back dates keep 09:30/16:00 ET local boundaries.
- Weekend sessions are not reported as regular.

### Stale and missing data

- Yahoo signal freshness: 20 minutes during regular, four days outside regular.
- Old previous-day levels are rejected as stale.
- Missing Yahoo price does not fall back to Stooq for the signal.
- Stooq may supply display/levels, but the signal remains unavailable without
  Yahoo.
- No data produces zero price/levels, no display snapshot and no fabricated
  replacement.
- Missing extended sessions remain null / `NOT AVAILABLE`.
- Old IEX ticks do not replace newer Yahoo display data.

### Provider parsing and fallback

- Stooq live CSV parsing, whitespace, invalid rows and inconsistent high/low.
- Stooq daily previous-completed-day selection and dates.
- Yahoo live chart parsing: regular price, open, high/low, previous close,
  1-hour change, pre-market and after-hours bars.
- Yahoo live payload without periods or with `hasPrePostMarketData=false`
  produces no extended snapshots.
- Invalid Yahoo payloads are rejected.
- Yahoo daily previous-completed-day selection and dates.
- Source labels: `YAHOO • DELAYED`, `STOOQ • DELAYED`, `ALPACA IEX`,
  `IEX ONLY • NOT CONSOLIDATED`, `ALPACA OVERNIGHT`, `NO DATA`.
- No automatic mock or estimated-level path is used by `fetchAll()`.

### Alpaca WebSocket (MockWebServer, not live)

- Authentication message and subscription request.
- Subscription includes all eight tickers in trades, quotes and bars.
- Trade and quote parsing; quote midpoint fallback.
- Auth failure surfaces `AUTH_FAILED`.
- Socket close triggers reconnect and a second successful subscription.
- Missing credentials do not connect and report `NO_CREDENTIALS`.
- No credential values are logged or asserted into source.

### Refresh and concurrency

- Duplicate manual refresh while one is running is ignored.
- Success updates last-success time and warnings.
- Failure keeps the last-success time and records the error.
- Auto-refresh runs on the 30-second interval.
- Manual and automatic refreshes share the same mutex.

### UI formatting

- Price and percentage formatting.
- Signal colors.
- Session labels.
- Real-time, delayed, indicative, stale and unavailable quality labels.
- Connection/fallback labels include `IEX ONLY` and `NOT CONSOLIDATED`.
- Unavailable snapshots have no price.
- IEX, overnight and Yahoo source colors.

## Live Yahoo/Stooq test

Command:

```bash
MAG7_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*LiveProviderIntegrationTest' --no-daemon --console=plain
```

Result: **passed**. All eight tickers returned real Yahoo Finance data.
Stooq was unavailable from the build network (the app correctly fell back to
Yahoo and reported `Stooq unavailable`).

Captured output (2026-12-09):

```text
AAPL signal=352.27 support=348.16 resistance=354.70 signalSource=YAHOO • DELAYED displaySource=YAHOO • DELAYED pre=353.62 post=349.90 overnight=null
MSFT signal=457.89 support=460.69 resistance=477.83 signalSource=YAHOO • DELAYED displaySource=YAHOO • DELAYED pre=465.51 post=457.77 overnight=null
NVDA signal=132.82 support=128.75 resistance=132.93 signalSource=YAHOO • DELAYED displaySource=YAHOO • DELAYED pre=129.95 post=136.11 overnight=null
AMZN signal=257.55 support=255.66 resistance=261.56 signalSource=YAHOO • DELAYED displaySource=YAHOO • DELAYED pre=259.99 post=257.70 overnight=null
META signal=651.17 support=655.20 resistance=669.30 signalSource=YAHOO • DELAYED displaySource=YAHOO • DELAYED pre=661.65 post=651.00 overnight=null
GOOGL signal=282.54 support=283.87 resistance=290.39 signalSource=YAHOO • DELAYED displaySource=YAHOO • DELAYED pre=284.43 post=284.57 overnight=null
TSLA signal=349.02 support=351.93 resistance=366.54 signalSource=YAHOO • DELAYED displaySource=YAHOO • DELAYED pre=359.20 post=352.90 overnight=null
SPY signal=724.75 support=719.36 resistance=725.82 signalSource=YAHOO • DELAYED displaySource=YAHOO • DELAYED pre=723.84 post=726.85 overnight=null
Warnings: [Stooq unavailable]
```

This confirms:

- Yahoo regular, pre-market and after-hours values were available.
- Signal support/resistance came from completed daily bars.
- No mock data was used.
- Overnight was `null` because no Alpaca credentials/connection were available;
  the app did not fabricate an overnight price.
- Stooq was unavailable and was correctly reported as a warning.

## What was not tested live

- **No live Alpaca connection** was made. No Alpaca account was created, no
  credentials were requested, and no paid service was used. The Alpaca
  WebSocket client is verified against OkHttp `MockWebServer` for auth,
  subscription, parsing, failure and reconnection.
- **No physical Android device or emulator was attached.** Installation on
  hardware was not tested. The APK was inspected with `aapt` and `apksigner`.
- Live Yahoo/Stooq extended-hours behavior depends on provider availability
  and can change. The app handles missing data with `NOT AVAILABLE`.

## Mock data status

The production path no longer calls a mock generator. `Repository.mockQuote`
is retained as an internal test-only helper and is covered by
`mockQuoteIsDebugOnlyAndCannotProduceSignal`; it is never called by
`fetchAll()`, the UI, or notifications. No estimated support/resistance path
remains.
