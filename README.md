# Mag 7 Pulse 1.4 — Intraday Intelligence

Informational market monitor for the Magnificent 7 plus four liquid
instruments. **Not financial advice. No trades, no brokerage connection, no
guaranteed accuracy, no options instructions.**

- Package: `com.mag7pulse.tracker`
- Version: **1.4** (versionCode **5**)
- Kotlin, Jetpack Compose + Material 3, MVVM, StateFlow, Coroutines, WorkManager
- minSdk 26, targetSdk 34, compileSdk 34
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Watchlist (11): AAPL, MSFT, NVDA, AMZN, META, GOOGL, TSLA, SPY, VEEV, GLD, SLV

## What is new in 1.4

The v1.3 daily signal engine is preserved. v1.4 adds a separate intraday
research layer, optional Alpaca market data and 14D/30D historical statistics.

- **Intraday intelligence** for detecting significant intraday movement,
  momentum changes, reversals and volatility expansion even when the daily
  signal is WAIT.
- **Alpaca Basic is optional.** The app compiles, installs and runs without
  credentials. Live features clearly show as awaiting configuration.
- **IEX live feed** for intraday analysis. IEX is partial-market real-time.
- **SIP historical feed** for 14D/30D research. SIP is consolidated but delayed
  by at least 15 minutes on the free plan. Request end times are clamped to
  `now - 15 minutes`.
- **Strict feed separation.** IEX and SIP are fetched by separate calls,
  parsed into separate series and passed to separate analysis paths. There is no
  silent substitution between them.
- **Explicit timeframe conflict label.** 1m, 5m and 15m directions are reported
  independently. If they disagree, the detail screen says `TIMEFRAME CONFLICT`
  and names the primary timeframe used for the displayed metrics.
- **Credential protection**: session-only by default; optional Android Keystore
  AES-GCM persistence; masked fields; `FLAG_SECURE`; tapjacking protection.
- **Background Alpaca checks only when credentials were explicitly remembered.**
  WorkManager remains a 15-minute safety net, not a 30-second background feed.
- **Foreground 30-second updates** now start in `onStart` and stop in `onStop`.
- **Duplicate notification prevention** for both daily signal changes and new
  significant intraday classifications.

## Data sources and labels

### Daily signal (v1.3 path, unchanged)

- **Yahoo Finance** consolidated regular-session data is the primary daily
  signal source.
- **Stooq** is the regular-session and daily-level fallback. As of 2026-12-10
  Stooq's keyless CSV endpoint returns HTTP 404 and its historical endpoint
  returns a JavaScript browser-verification page; Stooq now requires an API key
  for scripted CSV access. The parser and fallback logic remain tested, but the
  live fallback is currently unavailable without a key. No mock or estimated
  price is substituted.
- Extended-hours prices never change the daily signal.
- Missing data is shown as unavailable and the signal becomes WAIT. No price is
  invented.

### Alpaca (optional, read-only)

- Endpoint used: `GET https://data.alpaca.markets/v2/stocks/bars`.
- No trading, order, position or account endpoint is present.
- `APCA-API-KEY-ID` and `APCA-API-SECRET-KEY` are sent as request headers, never
  in URLs, source, APK assets, logs or diagnostics.
- IEX requests use `feed=iex`; SIP requests use `feed=sip`.
- IEX data is labelled `IEX — partial-market real-time`.
- SIP data is labelled `SIP — consolidated, 15-minute delayed`.
- A successful AAPL check is **not** treated as proof for the other ten symbols.
  Each symbol is verified independently and displayed separately.

### No mock data

The production path has no mock or estimated price. `DataQuality.MOCK` remains
only as an explicit label for completeness, but no production code assigns it.
Missing or stale data is labelled `NOT AVAILABLE` or `STALE` and cannot produce
a live intraday classification.

## Intraday intelligence

The intraday engine consumes completed regular-session bars only. The current
incomplete candle is excluded from confirmed calculations.

Metrics include:

- 5m, 10m, 15m and 30m percentage change
- EMA 9/20, RSI 14, MACD histogram, session VWAP
- Relative volume versus a 20-bar baseline
- ATR and ATR percent, range expansion
- Intraday high/low, previous-day support/resistance, swing levels
- Breakout, failed breakout and prior-day level rejection
- Consecutive candle direction and acceleration
- Data freshness and quality

Classifications are descriptive, not predictions:

- `UPWARD_MOMENTUM`
- `DOWNWARD_MOMENTUM`
- `REVERSAL_DEVELOPING`
- `MOMENTUM_WEAKENING`
- `VOLATILITY_EXPANSION`
- `UNUSUAL_VOLUME`
- `NO_CLEAR_INTRADAY_DIRECTION`
- `INSUFFICIENT_DATA`

The daily CALL/PUT/WAIT signal is not changed by any intraday result.

## 14D / 30D historical research

Only these two windows are offered. The research engine:

- uses completed 5-minute and 15-minute regular-session bars
- excludes pre-market and after-hours bars
- respects the exchange calendar and early closes
- reports the actual first and last session dates
- reports how many sessions were actually available, without filling gaps
- calculates realized volatility, average daily range, average/ maximum 30-minute
  moves, average absolute moves and 15-minute EMA9/EMA20 reversal frequency
- marks `INSUFFICIENT SAMPLE` when fewer than 14 or 30 sessions are available
- labels the source as SIP and never blends it with IEX

These are historical statistics, not forecasts or price targets.

## Screens

### Main screen

Rows show ticker, regular price, daily signal, intraday summary and previous-day
support/resistance. `ALPACA OFF` means no credentials are configured. The
intraday column shows `awaiting` or `no data` rather than inventing a value.

### Detail screen

- Daily price chart of the last completed daily closes
- Daily CALL/PUT/WAIT badge and analysis
- Intraday classification, flags, changes, EMA/RSI/VWAP/volume/ATR/freshness
- Explicit timeframe conflict or agreement
- 14D/30D tabs with SIP historical statistics
- All limitations and non-advice wording

### Alpaca settings

Open the `ALPACA OFF` / `ALPACA` action in the header. The screen has
`FLAG_SECURE`, masked secret input, obscured-touch rejection and an optional
encrypted persistent store. Credentials are entered on the phone.

### Diagnostics

The gear action shows refresh state, per-ticker provider details, Alpaca
credential state, feed labels, independent per-symbol verification and recent
sanitized logs.

## Refresh, background and notifications

- Foreground automatic refresh every 30 seconds, active between `onStart` and
  `onStop`.
- Manual and automatic refreshes share one mutex; overlapping requests are
  ignored.
- WorkManager runs a 15-minute periodic check. Android does not guarantee
  exact timing and WorkManager cannot provide 30-second background streaming.
- Alpaca background work runs only when credentials were saved with the
  “Remember on this device” option.
- Notification permission is requested on Android 13+. If denied, the app still
  works, without notifications.
- Notifications are regular-session only. Daily alerts fire only on a new CALL
  or PUT transition. Intraday alerts fire only when a new significant
  classification appears; repeated identical states are suppressed.

## Build and test

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH

./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

`local.properties` is intentionally excluded from the project ZIP because it is
machine-specific. Android Studio creates it automatically. For a command-line
build, create it with:

```properties
sdk.dir=/opt/android-sdk
```

Latest local result: **139 tests, 0 failures, 0 errors, 5 skipped** (21 test
result files). The live Yahoo/Stooq test was also run with `MAG7_LIVE_TEST=1`
and passed for all 11 instruments. See `TEST_RESULTS.md` and `BUILD_REPORT.md`.

## APK

```text
app/build/outputs/apk/debug/app-debug.apk
```

- Package: `com.mag7pulse.tracker`
- Version: 1.4 (versionCode 5)
- Debug-signed with the standard Android debug key
- APK Signature Scheme v2 verified
- No API keys, tokens or credentials embedded

Install on a connected Android device:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

No physical Android device or emulator was attached to this environment.
Hardware installation was **not** tested. The APK was inspected with `aapt` and
`apksigner`.

## Release

- Repository: https://github.com/ramachandra1214-cloud/Mag7
- Branch: `v1.4-intraday`
- Release tag: `mag7-pulse-v1.4-debug`
- APK: https://github.com/ramachandra1214-cloud/Mag7/releases/download/mag7-pulse-v1.4-debug/app-debug.apk
- Project ZIP: https://github.com/ramachandra1214-cloud/Mag7/releases/download/mag7-pulse-v1.4-debug/Mag7Pulse-Android-v1.4-Project.zip

The existing `mag7-pulse` tag and all earlier releases are preserved.

## Security and limitations

- Session-only credentials disappear when the app process ends.
- Persistent credentials are encrypted with an Android Keystore AES-256-GCM key
  and excluded from Android backup/transfer rules.
- Any mobile app must hold the secret in memory while running. A rooted or
  compromised device, debugger, malicious keyboard or screen-capture tool can
  still expose it. Use a paper-only, read-only Alpaca key.
- Alpaca Basic, Yahoo and Stooq are external services with no SLA. They can be
  delayed, rate-limited, changed or unavailable. Stooq's keyless CSV access was
  blocked during the final validation; Yahoo remained available.
- IEX is partial-market. SIP free-plan history is delayed at least 15 minutes.
- Intraday classifications and historical statistics are descriptive research
  outputs, not predictions, recommendations or options instructions.
- This build was not installed on a physical phone because no device was
  attached to the build environment.
