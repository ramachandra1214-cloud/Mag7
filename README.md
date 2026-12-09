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
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`

## Build status

Verified on 2026-12-09 with JDK 21, Gradle 8.7, Android Gradle Plugin 8.5.2,
Kotlin 1.9.24, Android SDK platform 34 and build-tools 34.0.0.

- `./gradlew testDebugUnitTest` — **42 offline unit tests, 0 failures**.
- `./gradlew assembleDebug` — **BUILD SUCCESSFUL**, debug APK produced.
- Opt-in live provider test — **all eight tickers returned real Yahoo data**
  (see `TEST_RESULTS.md`).
- APK package verified as `com.mag7pulse.tracker`, version 1.0 (1), debug-signed.
- No physical Android device was attached, so installation on hardware was
  **not** tested. The APK was inspected with `aapt` and `apksigner`.

See `BUILD_REPORT.md` and `TEST_RESULTS.md` for the complete evidence.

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
Invalid, zero or non-finite prices never produce CALL or PUT — they show WAIT.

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

Each ticker carries its own source label. The table footer groups the eight
tickers by source, and each detail screen shows the full label. Free
Stooq/Yahoo data is **delayed, not real-time** — the app labels it
`DELAYED • Stooq` / `DELAYED • Yahoo` and never calls it live. Mock data is
labelled `MOCK DATA`. Mock and real data are never mixed for one ticker.
A price is never left blank because an API failed: the mock fallback fills
it, clearly labelled.

Requests use 8-second connect/read timeouts, run off the main thread
(Dispatchers.IO), and are validated: non-positive, non-finite or
inconsistent prices are discarded and fall through to the next source.
If live prices are available but previous-day levels are not, the source is
marked `(est. levels)`.

### Provider verification

- **Yahoo Finance:** verified live from the build environment on 2026-12-09.
  All eight tickers returned valid quotes and previous-day levels.
- **Stooq:** the CSV endpoints returned HTTP 404 or a JavaScript bot
  challenge from the build network. The app handles this as designed and
  falls through to Yahoo. Stooq CSV parsing and previous-day selection are
  covered by unit tests with fixtures.
- **Mock fallback:** covered by unit tests that force both real providers to
  fail and assert a valid, clearly labelled `MOCK DATA` quote.

## Automatic updates

- While the app is open: prices refresh automatically every 30 seconds
  (cancellation-safe coroutine loop in `MainViewModel`). No refresh button
  is needed. The footer shows the last update time.
- Background: WorkManager periodic work, 15 minutes — Android's minimum
  periodic interval — with a network-connected constraint. WorkManager does
  **not** guarantee 30-second background updates, and the app does not claim
  it does. No permanent foreground service is used.

## Notifications

Toggle "Alerts" in the top bar (default on). When enabled, a notification
is sent when a ticker **newly** crosses above resistance or below support,
e.g. `NVDA broke Resistance $142.50 – CALL signal`. The previous signal
for each ticker is stored in SharedPreferences, so the same breakout is not
notified twice; a new notification needs a genuine signal change into CALL
or PUT. Tapping the notification opens the app.

On Android 13+ the app requests `POST_NOTIFICATIONS` at launch. If you
deny it, the app keeps working normally, just without notifications.

## Open in Android Studio

1. Open Android Studio (Hedgehog or newer, JDK 17 or newer).
2. File > Open > select this folder.
3. Let Gradle sync (Gradle 8.7, Android Gradle Plugin 8.5.2, Kotlin 1.9.24).
   The Gradle wrapper (`gradlew`) downloads Gradle 8.7 on first use.
4. Run on a phone/emulator, or Build > Build APK(s).

On a fresh machine, create `local.properties` with your SDK path:

```properties
sdk.dir=/path/to/Android/Sdk
```

## Build the APK (command line)

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=/path/to/Android/Sdk
export ANDROID_SDK_ROOT=$ANDROID_HOME
./gradlew testDebugUnitTest assembleDebug --no-daemon
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

The checked-in GitHub Actions workflow (`.github/workflows/build.yml`) also
runs the unit tests and uploads the debug APK as the
`mag7-pulse-debug-apk` artifact.

## Install on a phone

1. Copy `app-debug.apk` to the phone (or download it there).
2. Tap it. If asked, allow "Install unknown apps" for your browser/Files app.
3. Open "Mag 7 Pulse" and allow notifications if you want breakout alerts.

The debug APK is signed with the standard Android debug key. It is for
testing and sideloading, not for Play Store distribution.

## Required permissions

- `INTERNET` — fetch market data.
- `POST_NOTIFICATIONS` (Android 13+) — breakout alerts only; optional.

WorkManager also contributes its normal `WAKE_LOCK`, `ACCESS_NETWORK_STATE`,
`RECEIVE_BOOT_COMPLETED` and `FOREGROUND_SERVICE` permissions.

## Tests

```bash
./gradlew testDebugUnitTest
```

42 offline unit tests cover:

- CALL / PUT / WAIT, including exactly-at-level and just-inside/just-outside
  boundaries.
- Invalid, zero, NaN and infinite prices never producing CALL or PUT.
- Distance text, day change with zero/NaN previous close, the eight-ticker list.
- Stooq live CSV parsing, whitespace handling and invalid-row skipping.
- Stooq daily previous-completed-day selection, including today-only and
  invalid-row cases.
- Yahoo live chart parsing, 1-hour change, zero price and malformed JSON.
- Yahoo daily previous-completed-day selection in the exchange timezone.
- Source selection: Stooq first, Yahoo second, mock last; exact source labels
  and estimated-level labels.
- Notification duplicate prevention (first sight = no notification, same
  signal = no repeat, WAIT = none).
- Price/percent formatting and signal colors.

An opt-in network test checks the real providers:

```bash
MAG7_LIVE_TEST=1 ./gradlew testDebugUnitTest --tests '*LiveProviderIntegrationTest'
```

## Known limitations

- Free Stooq/Yahoo data is delayed and can be unavailable, slow, or
  rate-limited. Stooq returned HTTP 404 or a JavaScript challenge from the
  build network, so the app used Yahoo there.
- Yahoo's free chart endpoint is undocumented and can change or block
  requests; the app falls back rather than failing.
- 1-hour change is shown only when reliable hourly bars are available.
- Background checks run at most every 15 minutes (WorkManager minimum),
  not every 30 seconds.
- Signals are a mechanical breakout rule from the previous day's range, not
  advice. Prices can move through support/resistance and reverse.
- No launcher icon resource is bundled; the system default icon is used.
