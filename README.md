# Mag 7 Pulse

Informational market-monitoring app for the Magnificent 7 plus the S&P 500 ETF.
Dark, black TradingView-style interface. **Not financial advice. It does not
execute trades, connect to a brokerage, or present signals as guaranteed
trading recommendations.**

- App name: Mag 7 Pulse
- Package: `com.mag7pulse.tracker`
- Version: **1.1** (versionCode 2)
- Language: Kotlin, Jetpack Compose + Material 3, MVVM, StateFlow, Coroutines,
  WorkManager, OkHttp WebSocket
- minSdk 26, targetSdk 34, compileSdk 34
- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`

## What is new in 1.1

- **Alpaca Basic free IEX WebSocket** is the primary streaming display source.
  It is optional: the app still runs with Yahoo/Stooq when no Alpaca keys are
  configured.
- Every IEX price is labelled **`IEX ONLY • NOT CONSOLIDATED`**. IEX is a single
  venue, not the full-market consolidated tape.
- **Yahoo Finance is the only signal source.** The signal uses a valid,
  sufficiently fresh Yahoo consolidated regular-session price. IEX streaming
  prices never silently replace the signal.
- Pre-market, after-hours and overnight prices are supported **only when a
  provider returns a valid timestamped value**. Missing data shows
  `NOT AVAILABLE`; no price is fabricated.
- **Automatic MOCK DATA and estimated support/resistance were removed** from
  the production path. A mock generator remains only in isolated tests.
- The bottom **manual Refresh** button was added, with a spinner, last-success
  time, errors and data notes.
- 30-second REST fallback remains alongside WebSocket updates.
- WorkManager remains a **15-minute REST background check**. Background
  real-time updates are not promised.
- Alpaca credentials can be configured at runtime in the optional Keys dialog.
  They are stored with Android Keystore-backed AES-GCM encryption and are
  never placed in source, BuildConfig, the APK, logs, or Git.

## Tickers — only these eight

AAPL Apple, MSFT Microsoft, NVDA NVIDIA, AMZN Amazon, META Meta Platforms,
GOOGL Alphabet, TSLA Tesla, SPY S&P 500 ETF. No other tickers, no crypto,
no search.

## Signal rule (exact)

Support = previous completed trading day's Low.
Resistance = previous completed trading day's High.
Today's changing high/low are never used as yesterday's levels.

- Current **Yahoo consolidated regular-session price** > Resistance = **CALL** (▲, green)
- Current **Yahoo consolidated regular-session price** < Support = **PUT** (▼, red)
- Otherwise = **WAIT** (●, yellow)

If the Yahoo signal price or the previous-day support/resistance levels are
unavailable or stale, the app shows:

```text
WAIT — SIGNAL DATA UNAVAILABLE
```

IEX streaming prices are display-only. Extended-hours prices never enter the
signal calculation. The signal uses a Yahoo timestamp within 20 minutes during
the regular session; outside the regular session, the last regular close is
accepted for up to four days and is labelled as delayed.

## Data sources and labels

### 1. Alpaca Basic free — primary streaming display

- Feed: `wss://stream.data.alpaca.markets/v2/iex` for pre-market, regular and
  after-hours.
- Overnight feed: `wss://stream.data.alpaca.markets/v1beta1/overnight`.
- The free plan provides **real-time IEX trades/quotes**, not full-market SIP.
- The free plan normally allows one data stream connection and 30 symbols. The
  app uses eight symbols and switches one connection between the IEX and
  overnight feeds at session boundaries.
- Free overnight data is **indicative quotes and 15-minute delayed trades**.
  The UI labels it `INDICATIVE` or `DELAYED` with a 15-minute note, never plain `LIVE`.
- Free Alpaca REST data is normally **15 minutes delayed**. If the WebSocket is
  disconnected, manual refresh uses available REST fallbacks and labels them
  delayed; it does not pretend to be real-time.

### 2. Yahoo Finance — consolidated signal and extended-hours fallback

- Yahoo chart API provides the consolidated regular-session signal price and
  previous-day daily levels.
- Pre-market and after-hours bars are read from the Yahoo chart response with
  `includePrePost=true`.
- Yahoo is labelled `YAHOO • DELAYED` / `YAHOO • PRE-MARKET` /
  `YAHOO • AFTER-HOURS`.
- Yahoo is an unofficial, free, personal-use source with no SLA. It may be
  rate-limited or blocked.

### 3. Stooq — regular-session display/history fallback

- Stooq CSV is used only for regular-session display and previous-day levels
  when Yahoo is unavailable.
- Stooq is labelled `STOOQ • DELAYED`.
- Stooq does not provide pre-market, after-hours or overnight prices.
- Stooq may return bot-verification pages or HTTP errors from some networks.

### Labels you will see

| Label | Meaning |
|---|---|
| `ALPACA IEX` | Real-time IEX WebSocket display price |
| `IEX ONLY • NOT CONSOLIDATED` | Mandatory qualifier on every IEX price |
| `ALPACA OVERNIGHT` | Free Alpaca overnight feed |
| `INDICATIVE` | Overnight quote midpoint, not a trade |
| `DELAYED` | Free Alpaca REST or overnight trade; the note says 15-minute delayed where applicable |
| `YAHOO • DELAYED` | Consolidated Yahoo regular price |
| `STOOQ • DELAYED` | Stooq regular-session fallback |
| `STALE` | Timestamp older than the session threshold |
| `NOT AVAILABLE` | No valid timestamped value; no substitution |
| `NO DATA` | All sources failed; no fabricated replacement |

## Sessions

The app recognises pre-market (04:00–09:30 ET), regular (09:30–16:00 ET),
after-hours (16:00–20:00 ET), overnight (20:00–04:00 ET, Sunday–Thursday
nights) and closed periods. Daylight-saving changes are handled with
`America/New_York`.

Coverage is best-effort because the free providers do not guarantee every
session for every ticker:

- IEX pre-market/after-hours coverage is limited and can be sparse.
- IEX after-hours coverage does not reliably extend to 20:00 ET.
- Free Alpaca overnight is indicative/delayed, not real-time consolidated.
- If no valid value exists, the session line says `NOT AVAILABLE`.
- The app never copies a regular price into an extended session.

## Alpaca keys (optional)

No Alpaca account was created by this project and no credentials are included.
To use IEX streaming later:

1. Create a free Alpaca paper account if eligible.
2. Generate an API key ID and secret in the Alpaca dashboard.
3. Open the app, tap **Keys**, enter them, and save.
4. The keys are encrypted with an Android Keystore AES-GCM key in app-private
   storage. `android:allowBackup="false"` is set.
5. Use **Clear** to delete them.

Without keys, the app displays `ALPACA KEYS NOT CONFIGURED • YAHOO/STOOQ
FALLBACK` and continues with Yahoo/Stooq. There is no paid hosting, no backend
and no subscription in this build.

## Refresh and notifications

- WebSocket updates arrive while the app is open.
- A 30-second REST fallback refreshes missing symbols and daily levels.
- The bottom **Refresh** button performs an immediate refresh.
- Manual and automatic refreshes share one mutex; a second refresh is ignored
  while one is running.
- The bar shows last successful refresh, connection state, errors and warnings.
- WorkManager performs a 15-minute REST-only background check. It cannot provide
  real-time background updates.
- Notifications are regular-session only and best-effort. They are suppressed
  for stale, mock, unavailable and extended-hours data. Duplicate prevention
  uses one notification ID per ticker and only notifies on a new CALL/PUT
  transition.

## Build and test

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH

./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

The opt-in live Yahoo/Stooq test is skipped by default:

```bash
MAG7_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*LiveProviderIntegrationTest' --no-daemon --console=plain
```

Alpaca streaming is tested with OkHttp `MockWebServer` (authentication,
subscription, all eight symbols, trade/quote parsing, auth failure and
reconnection). No live Alpaca connection was made because no account or keys
were created for this task.

## APK

```text
app/build/outputs/apk/debug/app-debug.apk
```

- Package: `com.mag7pulse.tracker`
- Version: 1.1 (versionCode 2)
- Debug-signed with the standard Android debug key
- APK Signature Scheme v2 verified
- No API keys or secrets embedded

Install on a connected Android device with:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or copy the APK to the phone and allow installation from the file manager.
No physical Android device was attached to the build environment, so
installation on hardware was **not** tested. The APK was inspected with
`aapt` and `apksigner`.

## Limitations of the $0 configuration

- IEX-only data is not full-market consolidated data.
- Free Alpaca REST is delayed; only the IEX WebSocket is real-time.
- Free Alpaca overnight data is indicative/15-minute delayed.
- Yahoo and Stooq are unofficial/delayed and may be unavailable.
- Extended-hours coverage is best-effort; `NOT AVAILABLE` is a valid result.
- Background real-time streaming and guaranteed timely alerts are not
  possible with this free configuration.
- This is a personal, non-commercial build. Provider terms may require a
  commercial/display licence if the APK is distributed to other people.

See `TEST_RESULTS.md` and `BUILD_REPORT.md` for verification evidence.
