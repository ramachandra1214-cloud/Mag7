# Mag Pulse 1.6 — Yahoo intraday, honest freshness, signal-change history

Mag Pulse is an informational Android market monitor for the Magnificent 7 plus
four liquid instruments. **It is not financial advice. It does not place trades,
connect to a brokerage account, give options instructions or guarantee that any
price level will hold.**

- Official display name: **Mag Pulse**
- Package name: `com.mag7pulse.tracker` (unchanged for in-place upgrade)
- Version: **1.6** (versionCode **7**)
- Repository: `ramachandra1214-cloud/Mag7`
- Kotlin, Jetpack Compose + Material 3, MVVM, StateFlow, Coroutines, WorkManager
- minSdk 26, targetSdk 34, compileSdk 34
- Watchlist (11): AAPL, MSFT, NVDA, AMZN, META, GOOGL, TSLA, SPY, VEEV, GLD, SLV

The repository is still named `Mag7` for compatibility. Historical documents may
use “Mag 7 Pulse”; the current user-facing name is **Mag Pulse**.

## v1.6 scope

v1.6 is a quality and truthfulness release built on the v1.5 daily engine.

- **Yahoo is the only production daily and intraday source.** The Yahoo chart
  request is `interval=1m&range=1d&includePrePost=true`. The app reads the same
  response's 1m candles, and separately fetches 5m and 15m Yahoo candles. Yahoo
  intraday is a fallback when Alpaca IEX is not configured, not the other way
  around.
- **Alpaca IEX remains optional.** If credentials are stored and all requested
  IEX bars validate, IEX is used for that ticker. A missing or failed IEX ticker
  falls back to Yahoo only for that ticker. IEX and SIP are never merged.
- **Stooq is not called.** CSV parsers and parser tests remain for
  compatibility, but the keyless endpoint is blocked by browser verification.
  The production path does not claim Stooq data.
- **No mock or estimated price is used in production.** The mock path exists only
  in test fixtures. A quote with no real provider timestamp is `UNAVAILABLE`,
  not a made-up price.
- **Freshness, session bounds and staleness are visible.** A quote carries the
  provider timestamp, age, threshold, session and a human-readable reason. A
  stale or unavailable quote cannot produce a fresh CALL/PUT; the app shows
  WAIT and explains why.
- **Signal-change notifications and local history.** CALL/PUT/WAIT transitions
  from fresh, valid data are recorded locally (newest first, capped at 200) and
  can notify once. Duplicate transitions are suppressed. Failed or partial
  refreshes do not create events.
- **Wait explanations.** A WAIT displays the actual failed check values and
  thresholds when available, not a generic “conditions not met”.
- **Branding.** New Pulse-M adaptive launcher icon, monochrome icon, splash
  background, brand colors and full MAG PULSE wordmark asset. The launcher name
  is **Mag Pulse**.

## Data sources and labels

| Source | Used for | Label / quality |
| --- | --- | --- |
| Yahoo Finance chart | Daily candles, regular quote, pre/post/overnight, 1m candles | `Yahoo — delayed`, `DELAYED` |
| Yahoo Finance history | 5m and 15m candles, previous completed session levels | `Yahoo 5m — delayed`, `Yahoo 15m — delayed` |
| Alpaca IEX | Optional per-ticker intraday analysis | `Alpaca IEX — partial-market real-time`, `REALTIME` only when validated |
| Alpaca SIP | 14D/30D historical research only | `SIP consolidated — delayed at least 15 minutes`; never called “real-time” |
| Stooq | Parser compatibility and tests only | Not requested in production |
| No data | Placeholder | `UNAVAILABLE` with a reason; never called fresh |

The app deliberately does not label Yahoo or SIP as `LIVE`. Only validated IEX
data can be labelled `REALTIME`, and the label always says “partial-market”.

## Freshness policy

The policy is intentionally conservative and visible. It is not a claim that
Yahoo is always right.

- Regular session: `DELAYED` at 0–120 seconds, `STALE` after 120 seconds.
- Pre-market, after-hours and overnight: `DELAYED` at 0–300 seconds, `STALE`
  after 300 seconds.
- Missing provider timestamp: `UNAVAILABLE`.
- `STALE` and `UNAVAILABLE` cannot generate CALL/PUT or a signal-change event.
- The threshold was chosen after measuring live Yahoo timestamps. In the v1.6
  live run, most provider ages were 0.1–7.1 seconds, but VEEV reached 65.7
  seconds. The original 60-second proposal would have incorrectly marked that
  healthy quote as stale, so the regular threshold is 120 seconds. The policy
  is conservative, not statistically validated.

## Sessions and intraday

US equity session windows are evaluated in `America/New_York`:

- Pre-market 04:00–09:30
- Regular 09:30–16:00
- After-hours 16:00–20:00
- Overnight 20:00–04:00 (weeknight handling in `SessionClock`)

Intraday analysis excludes incomplete candles. It reports the completed bar
count, last completed bar time, used timeframe, provider timestamp, retrieval
time and freshness. 1m is preferred; 5m and 15m are used only when the shorter
series is insufficient. Session bounds prevent pre/post bars from leaking into
the regular-session calculation.

## Main screen

- All 11 tickers, including unavailable placeholders.
- Regular-session price and provider/quality/timestamp status.
- Daily CALL/PUT/WAIT signal.
- Independent intraday status and compact event label.
- Explicit WAIT explanation from actual decision diagnostics.
- Previous-day support and resistance.
- Visible manual refresh icon and last-successful-update footer.
- Intraday alert banner when a significant condition is present.
- Hold-and-drag reordering and **RESET ORDER**.

## Ticker detail screen

- Daily CALL/PUT/WAIT badge, confidence, distance and data quality.
- Full daily analysis, decision diagnostics, applied thresholds and factor
  scores.
- Previous completed-session support/resistance and daily chart.
- Freshness line with provider timestamp and age.
- WAIT explanation using actual failed checks.
- Intraday intelligence: 1m/5m/15m, EMA9/EMA20, RSI14, MACD histogram, VWAP,
  relative volume, ATR, breakout/rejection states, timeframe conflict,
  completed-candle status and support monitor.
- Yahoo intraday provider/quality label or explicit fallback reason.
- Valid, timestamped pre-market, after-hours and overnight prices only.
- 14D/30D Alpaca SIP research when credentials are configured.

## Signal changes and notifications

`SignalChangeMonitor` records a change only when:

1. the refresh is complete (no ticker failure), and
2. the quote has a usable provider timestamp, and
3. the new signal differs from the previous persisted signal.

The first observation establishes the baseline and does not notify. A duplicate
signal does not notify. History is local only, newest first, capped at 200
events. The settings screen exposes the notification toggle, history count and
history viewer. On Android 13+ the app requests `POST_NOTIFICATIONS`; if the
permission is denied, the event is still recorded locally but no notification
is posted.

The future options-position architecture is deliberately separate:
`OptionsContractReference` and `OptionsPositionMonitor` contain no brokerage,
account or order path. A daily signal change is never treated as a sell or
execution instruction.

## Build and test

The VM toolchain is JDK 21, Android SDK platform 37.0, build-tools 37.0.0,
NDK 27.2.12479018 and CMake 3.22.1.

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:/opt/android-sdk/cmake/3.22.1/bin:$PATH

./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

Opt-in live checks (real network; not part of the offline suite):

```bash
MAG7_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest --tests '*LiveProviderIntegrationTest' --no-daemon --console=plain
MAG7_AUDIT=1 ./gradlew :app:testDebugUnitTest --tests '*EngineAuditIntegrationTest' --no-daemon --console=plain
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`.

## Install

1. Copy `app-debug.apk` to the phone (or use `adb install -r app-debug.apk`).
2. Allow installation from the file manager or USB installer if prompted.
3. Open **Mag Pulse** and allow notifications on Android 13+.
4. No brokerage account, login or API key is required. Alpaca credentials are
   optional and are stored only in Android Keystore.

The package name is unchanged, so installing over v1.5 keeps app data. Do not
uninstall first if you want to keep saved order, credentials and signal history.

## Release status

This build is a local debug build. No new v1.6 GitHub release or download link is
claimed until the APK and project ZIP are actually uploaded. The protected
`mag7-pulse` branch and the v1.3/v1.5 release tags are not modified.

## Limitations and honest status

- **No physical-device installation was performed in this environment.** No
  Android device was attached. APK structure, signature, package and resources
  were inspected with Android build tools.
- **Alpaca was not live-tested** because no Alpaca credentials are available.
  IEX/SIP parsing and separation are covered by offline tests; the optional
  network path remains unverified.
- **Yahoo is an external service without an SLA.** It can rate-limit, change
  response shape or return delayed/partial data. The app reports those states
  rather than inventing prices.
- **Stooq live access remains blocked** by browser verification; it is not part
  of the production path.
- **Physical device notifications and WorkManager scheduling were not tested**
  without a device. The code requests the notification permission, creates the
  channel, suppresses duplicates and uses WorkManager's 15-minute minimum.
- The daily signal is a deterministic heuristic, not a prediction. The v1.6
  audit did not change the engine thresholds.
