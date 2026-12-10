# Mag 7 Pulse 1.4 — Build Report

Date: 2026-12-10
Repository: `ramachandra1214-cloud/Mag7`
Branch: `v1.4-intraday`
Package: `com.mag7pulse.tracker`
Version: `1.4` (versionCode `5`)
Build type: debug

## Result

```text
./gradlew :app:testDebugUnitTest --no-daemon --console=plain
BUILD SUCCESSFUL — 139 tests, 0 failures, 0 errors, 5 opt-in tests skipped

./gradlew :app:assembleDebug --no-daemon --console=plain
BUILD SUCCESSFUL
```

APK:

```text
app/build/outputs/apk/debug/app-debug.apk
8,855,024 bytes
SHA-256 34d8518c98e2bd487d05b8fc0d5e0a18d80caa72cf78819e769ba5093709fc88
```

`aapt dump badging`:

```text
package: name='com.mag7pulse.tracker' versionCode='5' versionName='1.4'
compileSdkVersion='34'
sdkVersion:'26'
targetSdkVersion:'34'
launchable-activity: com.mag7pulse.tracker.MainActivity
```

`apksigner verify --verbose`:

```text
Verifies
Verified using v2 scheme (APK Signature Scheme v2): true
Number of signers: 1
```

The APK contains no `PKTEST`, private-key or example credential material. A
search of the unpacked APK for common key patterns returned no matches.

## What was fixed or completed

### Build and compatibility

- Added `Timeframe.M1` with a one-minute freshness limit for intraday bars.
- Added a testable Alpaca HTTP transport abstraction so request construction,
  feed selection and error handling can be tested without Android or a network.
- Kept the app fully buildable without Alpaca credentials.
- Preserved the v1.3 daily signal path and the Yahoo-primary/Stooq-fallback data
  rules.

### Intraday layer

- Added intraday models, engine and UI.
- Added completed-bar-only metrics for 5m/10m/15m/30m change, EMA9/20, RSI14,
  MACD histogram, session VWAP, relative volume, ATR, range expansion, swing
  levels, breakouts, failed breakouts and prior-day level rejection.
- Added descriptive classifications for upward/downward momentum, developing
  reversal, weakening momentum, volatility expansion, unusual volume, no clear
  direction and insufficient data.
- Added explicit 1m/5m/15m direction reporting. Disagreement is labelled
  `TIMEFRAME CONFLICT`; the primary timeframe is named, not silently selected.
- The daily CALL/PUT/WAIT signal is unchanged by intraday results.

### Alpaca integration

- Added a read-only client for `GET /v2/stocks/bars`.
- No trading, order, position or account endpoint exists.
- Added independent IEX and SIP calls. IEX is labelled partial-market real-time;
  SIP is labelled consolidated and 15-minute delayed.
- SIP end times are clamped to `now - 15 minutes`.
- Added per-symbol verification so one successful symbol does not mark the rest
  as verified.
- Added credential redaction and sanitized error handling.
- Added tests for feed separation, SIP clamp, independent symbols, 401 handling
  and headers-only credentials.

### Credentials and settings

- Added a settings screen with masked fields and `FLAG_SECURE`.
- Added tapjacking protection (`filterTouchesWhenObscured`).
- Session-only credentials are the default.
- Optional persistence uses an Android Keystore AES-256-GCM key.
- Persistent credential storage is excluded from backup and device transfer.
- Added a settings status card and explicit “live features awaiting
  configuration” states.

### Historical research

- Added 14D and 30D tabs only.
- Uses completed SIP 5m/15m regular-session bars, excludes pre/post-market bars,
  respects weekends, holidays and early closes, and never fills missing sessions.
- Reports actual session counts and `INSUFFICIENT SAMPLE` when appropriate.
- Reports realized volatility, average daily range, 30-minute moves, average
  absolute moves and 15-minute EMA9/EMA20 reversal frequency.
- Research source is labelled SIP and is never mixed with IEX.

### Updates and notifications

- Foreground 30-second refresh now starts in `onStart` and stops in `onStop`.
- WorkManager remains a 15-minute periodic safety net. Android does not
  guarantee exact intervals and WorkManager is not a 30-second background feed.
- Alpaca background work runs only when credentials were explicitly remembered.
- Added intraday notification deduplication and kept daily signal deduplication.
- Notification permission is declared and requested on Android 13+.

### Labels and data honesty

- `DataQuality.REALTIME` now displays `LIVE`.
- `DELAYED`, `PARTIAL`, `STALE`, `UNAVAILABLE`, `CLOSED` and `MOCK DATA` labels
  remain distinct.
- No production code assigns `MOCK`; there is no mock or estimated price path.
  Missing data is unavailable and cannot produce a live intraday classification.

## Published prerelease

- Release page: https://github.com/ramachandra1214-cloud/Mag7/releases/tag/mag7-pulse-v1.4-debug
- APK asset: https://github.com/ramachandra1214-cloud/Mag7/releases/download/mag7-pulse-v1.4-debug/app-debug.apk
- Project ZIP asset: https://github.com/ramachandra1214-cloud/Mag7/releases/download/mag7-pulse-v1.4-debug/Mag7Pulse-Android-v1.4-Project.zip
- APK SHA-256: `34d8518c98e2bd487d05b8fc0d5e0a18d80caa72cf78819e769ba5093709fc88`
- Project ZIP SHA-256: `85ea8ee9f2d39b9d7daa54af9a0253e3c985bd483d6e0bb994f57302b0a8038e`

Both assets were downloaded back from the release and their SHA-256 values
matched the local files.

## Evidence boundaries

- No physical Android device or emulator was attached. `adb devices` returned an
  empty list, so hardware installation, runtime UI rendering, notification
  delivery and WorkManager execution on a phone were **not** tested.
- No Alpaca credentials were supplied, so no live Alpaca request was made.
  Alpaca behavior is verified with deterministic tests of the real request and
  parsing code using a fake transport.
- Yahoo was tested live with `MAG7_LIVE_TEST=1`; all eleven symbols returned
  real Yahoo provider data or an explicit no-data result.
- Stooq's keyless CSV endpoint returned HTTP 404 and its historical endpoint
  returned a JavaScript browser-verification page on 2026-12-10. The live test
  reported `[Stooq unavailable]`. Stooq parser and fallback logic are covered by
  unit tests, but live Stooq fallback is an external blocker without an API key.
  No mock price is substituted.
- The APK is debug-signed. It is not a Play Store production build.
- This is informational software, not financial advice.
