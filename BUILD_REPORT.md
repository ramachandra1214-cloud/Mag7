# Mag Pulse 1.5 — Build Report

Date: 2026-12-10
Repository: `ramachandra1214-cloud/Mag7`
Branch: `v1.5-consolidated`
Starting branch: `v1.4-intraday`
Starting commit: `ab3a2aa` (`Remove self-referential ZIP hash from build report`)
Implementation commit: `3c59231` (`Release Mag Pulse 1.5 consolidated market intelligence`)
Package: `com.mag7pulse.tracker`
Version: `1.5` (versionCode `6`)
Build type: debug
Official display name: **Mag Pulse**

## Feature comparison: v1.3 vs v1.4 vs v1.5

| Area | v1.3 | v1.4 | v1.5 |
|---|---|---|---|
| Watchlist | 8 symbols | 11 symbols, but reduced main-screen experience | All 11 always represented, including unavailable placeholders |
| Daily signal | Full analysis/detail | Retained, but crowded by new sections | Retained and restored with explicit daily metrics, provider, quality and timestamps |
| Detail chart | Daily chart | Retained | Retained with daily open/high/low/prev close and reference levels |
| Extended hours | Valid timestamped values | Retained in one line | Dedicated section with price, change, timestamp, source and quality |
| Intraday | None | Alpaca IEX layer, limited support-event visibility | Full layer plus explicit approaching/breakdown/retest/false-breakdown banner |
| Historical research | None | 14D/30D SIP statistics | Retained, with actual sample/dates, max-move timestamps and reasons |
| Ticker order | Fixed | Fixed/provider order | Long-press drag/drop, persistent, reset |
| Manual refresh | Footer icon | Footer icon only | Header icon plus footer, spinner and timestamp |
| App name | Mag 7 Pulse | Mag 7 Pulse | Mag Pulse |

The useful v1.3 detail information was not removed to shorten the screen. The
v1.5 detail screen keeps the older daily analysis and decision diagnostics and
adds the v1.4 intraday/research material.

## Result

```text
./gradlew :app:testDebugUnitTest --no-daemon --console=plain
BUILD SUCCESSFUL — 161 tests, 0 failures, 0 errors, 5 opt-in tests skipped

./gradlew :app:assembleDebug --no-daemon --console=plain
BUILD SUCCESSFUL
```

APK:

```text
app/build/outputs/apk/debug/app-debug.apk
8,709,810 bytes
SHA-256 f8d9997dab6470966dc3b90284ba14388480413271384b10afa02514f0b52b25
```

`aapt dump badging`:

```text
package: name='com.mag7pulse.tracker' versionCode='6' versionName='1.5'
compileSdkVersion='34'
sdkVersion:'26'
targetSdkVersion:'34'
application-label:'Mag Pulse'
launchable-activity: com.mag7pulse.tracker.MainActivity
```

`apksigner verify --print-certs`:

```text
Signer #1 certificate DN: C=US, O=Android, CN=Android Debug
Signer #1 certificate SHA-256 digest:
384d475b4f0642bec460da2026aca263c5b68692c8679a6c930dcb1cd43ea3fa
```

The v1.4 release APK was downloaded and inspected. It has the same package,
same certificate SHA-256 digest and versionCode 5. v1.5 has versionCode 6, so an
in-place upgrade is compatible. No uninstall is required to keep app data.

## What was fixed or completed

### Watchlist and ordering

- All 11 symbols are initialized as explicit unavailable placeholders, so a
  provider failure cannot make a ticker disappear.
- Added `TickerOrderRepository` and `SharedPreferencesTickerOrderStorage`.
- Long-press drag/drop uses stable symbol keys and `animateItemPlacement`.
- A completed drag suppresses the row click, preventing accidental detail opens.
- Order survives refreshes because both partial and complete quote publication
  pass through the saved order.
- Added a visible `RESET ORDER` action.

### Manual refresh

- Added a visible header refresh icon in addition to the existing footer control.
- Both show a spinner while refreshing.
- Manual and automatic refreshes share the existing `RefreshController` mutex;
  overlapping requests are ignored.
- The last successful update timestamp remains in the footer.
- Manual refresh does not stop or disable the 30-second foreground loop.
- WorkManager remains a 15-minute background safety net, with its limitations
  stated in the UI and documentation.

### Intraday support events

- Added `SUPPORT_APPROACHING`, `SUPPORT_BREAKDOWN`, `SUPPORT_RETEST` and
  `POSSIBLE_FALSE_BREAKDOWN` to the existing classification set.
- A breakdown requires two consecutive completed valid closes below applicable
  support minus a 0.05% buffer. The previous completed-session low is the primary
  support; a recent completed swing low is the fallback.
- Retest requires an active breakdown and a completed bar trading back to support
  while closing below it.
- A completed close above support clears the active breakdown and reports a
  possible false breakdown with recovery timestamp and price.
- Incomplete, stale, missing and insufficient bars cannot confirm a breakdown.
- Volume confirmation compares move volume with the prior 20-bar baseline
  (>= 1.20× = confirmed; otherwise insufficient).
- Added a main-screen alert banner and the same banner at the top of the detail
  screen. The banner states that the daily signal is unchanged.

### Restored detail information

- Daily open, day high, day low and previous close.
- Daily signal confidence, distance, provider, quality and timestamp.
- Dedicated valid/timestamped extended-hours section.
- Historical reference levels with method, period, source, timestamp and
  current/broken/retested/stale status.
- Full intraday metrics, direction map, high/low, support/resistance references,
  breakout/failed-breakout/reversal state, completed-bar confirmation, provider,
  retrieval time and freshness.
- Research sample size, actual dates, maximum-move timestamps, reasons and
  insufficient-sample warning.

### Name and compatibility

- Manifest label now uses `@string/app_name` = **Mag Pulse**.
- Header, settings, diagnostics, notifications and documentation use **Mag Pulse**.
- Package remains `com.mag7pulse.tracker`.
- Repository remains `ramachandra1214-cloud/Mag7`.
- v1.3/v1.4 tags and releases were not moved or overwritten.

## Evidence boundaries

- No physical Android device or emulator was attached. `adb devices` returned an
  empty list. Hardware installation, runtime UI rendering, drag gestures,
  notification delivery and WorkManager execution were **not** tested.
- No Alpaca credentials were supplied, so no live authenticated Alpaca request
  was made. Alpaca behavior is covered by deterministic request/parsing tests
  with a fake transport.
- Yahoo was tested live with `MAG7_LIVE_TEST=1`; all eleven symbols returned real
  Yahoo data or an explicit no-data result.
- Stooq remains an external blocker: keyless CSV access returned HTTP 404 and
  the historical endpoint returned a JavaScript browser-verification page.
- The APK is debug-signed, not a Play Store production build.
- This is informational software, not financial advice.

## Release assets

- Release tag: `mag7-pulse-v1.5-debug`
- APK asset: `app-debug.apk`
- Project ZIP: `MagPulse-Android-v1.5-Project.zip`

See the published release for final asset hashes and direct links.
