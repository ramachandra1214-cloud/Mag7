# Mag 7 Pulse

Informational market-monitoring app for the Magnificent 7 plus the S&P 500 ETF.
Dark, black TradingView-style interface. **Not financial advice. It does not
execute trades, connect to a brokerage, or present signals as guaranteed
trading recommendations.**

- App name: Mag 7 Pulse
- Package: `com.mag7pulse.tracker`
- Language: Kotlin, Jetpack Compose + Material 3, MVVM + Repository, StateFlow, Coroutines, WorkManager
- minSdk 26, targetSdk 34, compileSdk 34
- Version 1.0 (versionCode 1)

## Tickers — only these eight

AAPL Apple, MSFT Microsoft, NVDA NVIDIA, AMZN Amazon, META Meta Platforms,
GOOGL Alphabet, TSLA Tesla, SPY S&P 500 ETF. No other tickers, no crypto,
no search.

## Signal rule (exact)

Support = previous completed trading day's Low.
Resistance = previous completed trading day's High.
Today's changing high/low are never used as yesterday's levels.

- Current price > Resistance = **CALL** (▲, green)
- Current price < Support = **PUT** (▼, red)
- Otherwise = **WAIT** (●, yellow)

The table shows the percentage distance to support or resistance below the
price. A price rise flashes green briefly, a fall flashes red briefly.
Invalid or zero prices never produce CALL or PUT — they show WAIT.

Tap a ticker for its detail screen: large price, signal badge, a chart with
support / resistance / current-price lines, Day High, Day Low, Open,
Previous Close, 1-hour % change (only when reliable hourly data is
available, otherwise "—") and Day % change.

## Data sources and fallback

No API key is needed. Sources are tried in this order, per ticker:

1. **Stooq CSV** — `https://stooq.com/q/l/?s=aapl.us,msft.us,…&f=sd2t2ohlcv&h&e=csv`
   (live prices) and Stooq daily CSV for previous-day levels.
2. **Yahoo Finance chart API** — `https://query1.finance.yahoo.com/v8/finance/chart/<SYM>?interval=1m&range=1d`
   (live prices, 1-hour change) and `interval=1d&range=5d` for previous-day levels.
3. **Mock data** — a simulated random-walk price, only if both real sources
   fail for that ticker.

Each ticker carries its own source label, shown in the footer and on its
detail screen. Free Stooq/Yahoo data is **delayed, not real-time** — the app
labels it `DELAYED • Stooq` / `DELAYED • Yahoo` and never calls it live.
Mock data is labelled `MOCK DATA`. Mock and real data are never mixed for
one ticker. A price is never left blank because an API failed: the mock
fallback fills it, clearly labelled.

Requests use 8-second connect/read timeouts, run off the main thread
(Dispatchers.IO), and are validated: non-positive or inconsistent prices
are discarded and fall through to the next source.

## Automatic updates

- While the app is open: prices refresh automatically every 30 seconds
  (coroutine loop in `MainViewModel`, lifecycle-aware). No refresh button
  is needed.
- Background: WorkManager periodic work, 15 minutes — Android's minimum
  periodic interval. WorkManager does **not** guarantee 30-second
  background updates, and the app does not claim it does. No permanent
  foreground service is used.

## Notifications

Toggle "Alerts" in the top bar (default on). When enabled, a notification
is sent when a ticker **newly** crosses above resistance or below support,
e.g. `NVDA broke Resistance $142.50 – CALL signal`. The previous signal
for each ticker is stored, so the same breakout is not notified twice;
a new notification needs a genuine signal change into CALL or PUT.

On Android 13+ the app requests `POST_NOTIFICATIONS` at launch. If you
deny it, the app keeps working normally, just without notifications.

## Open in Android Studio

1. Open Android Studio (Hedgehog or newer, JDK 17).
2. File > Open > select this folder (`Mag7Pulse`).
3. Let Gradle sync (Gradle 8.7, Android Gradle Plugin 8.5.2, Kotlin 1.9.24).
   The Gradle wrapper (`gradlew`) downloads Gradle 8.7 on first use.
4. Run on a phone/emulator, or Build > Build APK(s).

## Build the APK (command line)

```bash
./gradlew testDebugUnitTest assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

Or build in the cloud with GitHub Actions: push this folder (including
`.github/`) to a GitHub repository, open Actions > "Build debug APK",
wait for green, then download the `mag7-pulse-debug-apk` artifact.

## Install on a phone

1. Copy `app-debug.apk` to the phone (or download it there).
2. Tap it. If asked, allow "Install unknown apps" for your browser/Files app.
3. Open "Mag 7 Pulse" and allow notifications if you want breakout alerts.

## Required permissions

- `INTERNET` — fetch market data.
- `POST_NOTIFICATIONS` (Android 13+) — breakout alerts only; optional.

## Tests

```bash
./gradlew testDebugUnitTest
```

Unit tests cover: CALL / PUT / WAIT (including exactly-at-level = WAIT),
invalid/zero prices never producing CALL or PUT, distance text, day-change
with a zero previous close, the eight-ticker list, Stooq CSV parsing
(including skipping invalid rows), and notification duplicate prevention
(first sight = no notification, same signal = no repeat, WAIT = none).

## Known limitations

- Free Stooq/Yahoo data is delayed and can be unavailable, slow, or
  rate-limited; Stooq in particular timed out from some networks during
  development, so the app usually falls through to Yahoo, then to mock.
- Yahoo's free chart endpoint is undocumented and can change or block
  requests; the app falls back rather than failing.
- 1-hour change is shown only when reliable hourly bars are available.
- Background checks run at most every 15 minutes (WorkManager minimum),
  not every 30 seconds.
- Signals are a mechanical breakout rule from yesterday's range, not
  advice. Prices can move through support/resistance and reverse.
- No launcher icon resource is bundled; the system default icon is used.
