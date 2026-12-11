# Mag Pulse 1.6.3 — dynamic watchlist

Mag Pulse is an informational Android market monitor for the Magnificent 7,
the S&P 500 ETF and three additional default instruments. **It is not
financial advice. It does not place trades, connect to a brokerage account,
give options instructions or guarantee that any price level will hold.**

- Display name: **Mag Pulse**
- Package: `com.mag7pulse.tracker`
- Version: **1.6.3** (versionCode **10**)
- Branch: `v1.6.3-dynamic-watchlist`
- Repository: `ramachandra1214-cloud/Mag7`
- Kotlin, Jetpack Compose + Material 3, MVVM, StateFlow, Coroutines, WorkManager
- minSdk 26, targetSdk 34, compileSdk 34

## Watchlist

The default watchlist contains eleven instruments:

`AAPL, MSFT, NVDA, AMZN, META, GOOGL, TSLA, SPY, VEEV, GLD, SLV`

The first eight are the Magnificent 7 plus SPY. VEEV, GLD and SLV are restored
defaults. The **+** button opens **Add Ticker** so the user can add another
US-listed symbol. Added symbols are stored locally, appear in the home list,
and have their own detail screen, signal history and diagnostics.

Default symbols keep the labelled mock fallback. User-added symbols do not
invent a price: if neither provider returns a valid quote, the row stays
`NO DATA` / `UNAVAILABLE` with the provider error. The default eleven are
preserved when the user adds a symbol, and **Reset Order** restores the
default order without deleting added symbols.

## Download

- Debug APK: https://github.com/ramachandra1214-cloud/Mag7/releases/download/v1.6.3-debug/MagPulse-Android-v1.6.3-debug.apk
- Complete project ZIP: https://github.com/ramachandra1214-cloud/Mag7/releases/download/v1.6.3-debug/MagPulse-Android-v1.6.3-Project.zip
- Release page: https://github.com/ramachandra1214-cloud/Mag7/releases/tag/v1.6.3-debug
- APK SHA-256: `75eed5c9966ab8e365c6bec064a91e4dff48d27991425a32269bb4923152ef59`

## v1.6.3 changes

- Expanded the default watchlist from eight to eleven symbols: AAPL, MSFT,
  NVDA, AMZN, META, GOOGL, TSLA, SPY, VEEV, GLD and SLV.
- Added a dynamic watchlist. The **+** header action opens an Add Ticker screen
  with symbol validation, duplicate detection and an explicit cancel path.
- Added symbols are persisted in SharedPreferences and are included in the
  home list, detail screen, per-symbol signal history and diagnostics.
- User-added symbols never receive a synthetic mock price. A failed lookup is
  shown as `NO DATA` with the provider reason.
- Kept the **+** action pinned to the top-right so it stays visible while the
  refresh indicator is active.
- Moved the exchange-timezone initialization off the main startup path to
  avoid a cold-start stall on slow/software-rendered devices.
- Updated version metadata to `1.6.3` / versionCode `10`.

## Previous releases

- v1.6.2 — stability and UI rework.
- v1.6.1 — clean home page, stock detail screen and Last 5 signal history.
- v1.6 — Yahoo intraday, signal history and branding.
- v1.5 and earlier — preserved in the repository history and releases.

## Home screen

Each row shows the ticker, latest displayed price, CALL/PUT/WAIT signal,
provider/source, data quality and freshness. The home screen deliberately does
not show WAIT explanations, failed conditions, thresholds, intraday analysis,
support/resistance or historical records. Those remain on the detail screen.

The **+** action is always available at the top right. The header shows the
current watchlist count.

## Detail screen

Tapping a row opens:

- Current ticker, price, signal, provider, timestamp and freshness.
- The signal explanation, including failed conditions and thresholds for WAIT.
- Daily and intraday analysis, reference levels, chart and optional research.
- **Last 5 Signal Changes** for the selected ticker only.

History is per ticker and is recorded only when a validated signal changes.
Unchanged signals, routine refreshes, price-only movement and incomplete or
stale data do not create records. The five-row view is a display limit; older
records remain stored.

## Data sources and labels

| Source | Use | Label |
| --- | --- | --- |
| Yahoo Finance chart | Daily and regular quote, intraday candles | `Yahoo — delayed`, `DELAYED` |
| Yahoo Finance history | 5m/15m candles and completed daily levels | `Yahoo 5m/15m — delayed` |
| Alpaca IEX | Optional validated intraday analysis | `Alpaca IEX — partial-market real-time` |
| Alpaca SIP | 14D/30D research only | `SIP consolidated — delayed at least 15 minutes` |
| Stooq | Batch regular-session quote attempt | `Stooq — delayed`, `DELAYED` |
| MOCK DATA | Labelled fallback for default symbols when no provider returns a quote | `MOCK DATA`, `MOCK DATA FALLBACK` |
| No data | Placeholder before the first result or a failed user-added symbol | `UNAVAILABLE` with a reason |

Yahoo, Stooq and SIP are never labelled `LIVE`. Only validated IEX data can be
labelled `REALTIME`, and the label always says “partial-market”.

### Mock fallback

When Stooq and Yahoo both fail for a default symbol, the app shows a
deterministic mock quote and labels it `MOCK DATA` / `MOCK DATA FALLBACK`. It
does not produce a CALL or PUT from mock data; the signal is WAIT. If a previous
valid quote exists, that quote is retained with a stale/failed-refresh label
instead of being replaced by mock data. Mock and real data are never mixed in
one row. User-added symbols never use mock data.

## Automatic updates and notifications

- Foreground: a single refresh gate runs every 30 seconds while the app is in
  the foreground. Manual refreshes share the same gate.
- Background: WorkManager schedules a unique 15-minute periodic check with a
  network constraint.
- Android 13+: `POST_NOTIFICATIONS` is requested at runtime.
- Signal-change notifications are optional and are suppressed when the same
  transition has already been notified.

## Build and test

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:/opt/android-sdk/cmake/3.22.1/bin:$PATH

./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

Opt-in live/audit tests:

```bash
MAG7_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest --tests '*LiveProviderIntegrationTest' --no-daemon --console=plain
MAG7_AUDIT=1 ./gradlew :app:testDebugUnitTest --tests '*EngineAuditIntegrationTest' --no-daemon --console=plain
```

## Install

1. Install `dist/MagPulse-Android-v1.6.3-debug.apk` with
   `adb install -r MagPulse-Android-v1.6.3-debug.apk` or a file manager.
2. Allow notifications on Android 13+ if signal-change notifications are
   wanted.
3. No brokerage account or API key is required. Alpaca credentials are optional
   and stored only in Android Keystore when requested.
4. The package name is unchanged, so installing over v1.5/v1.6 preserves app
   data, including local signal history and saved order.

## Verification status

- Unit tests: **236 total, 0 failures, 0 errors, 6 skipped** (opt-in
  live/audit tests).
- Debug APK: built, `aapt`-inspected and `apksigner`-verified.
- Emulator: APK installed and launched; the home screen rendered eleven
  tickers and the mock-fallback banner. Interactive Add Ticker verification was
  limited by the software-rendered emulator's slow Compose layout and disabled
  touch input; the storage/validation logic is covered by unit tests.
- **No physical Android phone was attached.** Physical installation and
  notification delivery were not tested.
- Yahoo and Stooq live endpoints were attempted from the build host. Yahoo
  returned HTTP 429 and Stooq returned HTTP 404 during verification, so the
  app correctly exercised the mock fallback. Their parsers and fallback paths
  are unit-tested; a successful live response could not be verified at this
  time.
- Alpaca IEX/SIP live access was not tested because no credentials are
  available. Offline feed separation and SIP delay tests pass.

## Disclaimer

The signal is a deterministic heuristic, not a prediction. History records and
notifications are informational only and are not trading instructions.
