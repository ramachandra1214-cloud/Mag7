# Mag Pulse 1.6 — Build Report

Status: **debug APK built and inspected locally**. No physical-device install was
performed because no Android device was attached.

## Baseline and branch

- Repository: `ramachandra1214-cloud/Mag7`
- Baseline branch: `v1.5-consolidated`
- Baseline commit: `fa6c65c9c984f2f4ebc2dde916296c087d727f8c`
- Implementation branch: `v1.6-yahoo-intraday-branding`
- Implementation commit: `1aacda4` (`Release Mag Pulse 1.6 with Yahoo intraday and signal history`)
- Version: `1.6`, versionCode `7`
- Package: `com.mag7pulse.tracker`
- User-facing name: **Mag Pulse**
- Protected refs left untouched: `mag7-pulse`, `mag7-pulse-v1.3-debug`,
  `mag7-pulse-v1.5-debug`

## Build commands

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools:/opt/android-sdk/cmake/3.22.1/bin:$PATH

./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

Results:

- `:app:testDebugUnitTest`: **BUILD SUCCESSFUL**
- `:app:assembleDebug`: **BUILD SUCCESSFUL**

## APK evidence

Path: `app/build/outputs/apk/debug/app-debug.apk`

- Size: **8,813,728 bytes** (8.41 MiB)
- SHA-256: `3b3dd02a61df381acfcfa148a814f8a7abd44d0d04eb6412dedf6ec83c1e529d`
- Package: `com.mag7pulse.tracker`
- versionCode: `7`
- versionName: `1.6`
- minSdk: `26`
- targetSdk: `34`
- compileSdk: `34`
- Launcher activity: `com.mag7pulse.tracker.MainActivity`
- Application label: `Mag Pulse`
- Launcher icon: adaptive `res/mipmap-anydpi-v26/ic_launcher.xml`
- Signer: `CN=Android Debug, O=Android, C=US`
- Signer SHA-256:
  `384d475b4f0642bec460da2026aca263c5b68692c8679a6c930dcb1cd43ea3fa`
- Signature verified with `apksigner verify --print-certs`.
- Package/version/launcher/icon inspected with `aapt dump badging`.
- APK contains the new adaptive icon, monochrome icon, splash background and
  `logo_mag_pulse_wordmark.png`.

## What was implemented and fixed

### Data and analysis

- Yahoo chart remains the primary daily/regular/extended source. Its request now
  uses `interval=1m&range=1d&includePrePost=true`.
- Added `YahooIntradaySource` and `IntradayCoordinator`:
  - Yahoo 1m from the existing chart response.
  - Yahoo 5m/15m from `YahooHistoryClient` when 1m is insufficient.
  - Alpaca IEX is used only when every requested IEX bar validates.
  - Per-ticker fallback to Yahoo; IEX and SIP are never mixed.
  - Explicit reasons when both providers are unavailable.
- Added `SessionBounds`/`MarketSession` and `FreshnessPolicy`:
  - Regular session 09:30–16:00 ET, pre/after/overnight windows.
  - Provider timestamp, age, threshold and reason are carried on each quote.
  - Missing timestamp is `UNAVAILABLE`.
  - Stale/unavailable quotes cannot produce CALL/PUT.
- Stooq live requests are not made. Parser compatibility remains.
- No mock price is used in production. Mock fixtures are test-only.
- Added explicit provider labels:
  - `Yahoo — delayed`
  - `Alpaca IEX — partial-market real-time`
  - `SIP consolidated — delayed at least 15 minutes`
  - `Yahoo fallback — Alpaca unavailable`

### Freshness measurement and adjustment

The first live run exposed VEEV at **65.7 seconds** provider age while the rest
of the watchlist was 0.1–7.1 seconds. A 60-second regular-session threshold would
have incorrectly marked that healthy quote `STALE`. The regular threshold is
therefore **120 seconds**; extended-hours remains **300 seconds**. This is a
conservative, measured choice, not a claim that Yahoo is statistically reliable.

### Wait explanations

- `WaitExplanation` shows:
  - stale/unavailable reasons first;
  - the candidate and basis;
  - actual failed check labels and details;
  - actual values/thresholds from decision diagnostics;
  - a concise row-level WAIT reason.
- All six CALL/PUT/WAIT transitions have a deterministic explanation.

### Signal changes and notifications

- Added `SignalChangeEvent`, `SignalChangeTracker`,
  `SignalChangeMonitor` and local `SharedPreferences` history.
- First observation sets the baseline; duplicates are suppressed.
- Stale quotes and failed/partial refreshes do not create events.
- History is newest first and capped at 200 events.
- Added settings toggle, history count and history viewer.
- Android 13+ notification permission is requested; the app checks the
  permission before posting.
- Notification IDs are per symbol, so repeated events do not replace an
  unrelated ticker's notification.
- Options-position architecture is separate (`OptionsContractReference`,
  `OptionsPositionMonitor`); there is no brokerage, account or order path.

### UI and branding

- Added 1m/5m/15m provider and freshness display to diagnostics.
- Added freshness line and WAIT explanation to the detail screen.
- Added signal-change history navigation and notification toggle.
- Added Pulse-M adaptive icon, monochrome icon, splash background, brand colors
  and full wordmark asset.
- Launcher and in-app name are **Mag Pulse**.

## Test evidence

Offline suite: **204 tests, 0 failures, 0 errors, 6 skipped** (the skipped tests
are opt-in live/audit tests). See `TEST_RESULTS.md` for the test list.

Opt-in live checks were also run:

- `MAG7_LIVE_TEST=1` live provider test: **2 tests passed**.
- All 11 tickers returned Yahoo regular quotes and Yahoo intraday analysis.
- Live 1m completed bar counts were 274–278 per ticker.
- Live 5m counts were 57; live 15m counts were 124.
- `MAG7_AUDIT=1` signal audit: **2 tests passed**; no engine threshold changes.

## Fixes applied during v1.6

- Corrected the intraday fallback so a no-candle Yahoo response is labelled
  `UNAVAILABLE`, not falsely “Yahoo available”.
- Corrected Yahoo’s missing-timestamp fallback to use the last regular bar
  rather than the first bar of the day.
- Added cancellation propagation around the optional Alpaca enrichment path so
  the refresh timeout is not swallowed.
- Updated Alpaca IEX label to include “Alpaca”.
- Corrected version/user-agent strings to 1.6.
- Added missing timestamp/staleness tests and adjusted the regular threshold
  after live evidence.
- Fixed test fixtures to avoid floating-point equality assertions.

## Honest limitations

- **No physical-device installation was tested.** `adb` had no attached device.
- **Alpaca IEX/SIP live access was not tested** because no credentials exist in
  this environment. Parsing, feed separation, 15-minute SIP bound and error
  handling are covered by offline tests.
- **Notifications and WorkManager scheduling were not observed on a device.**
- **Yahoo is an external service** with no SLA and can rate-limit or change
  response shape.
- **Stooq live access remains blocked** by browser verification and is not used.
- No new v1.6 GitHub release or download link is claimed until assets are
  actually uploaded.

## Installation

1. Install `app-debug.apk` with `adb install -r app-debug.apk` or a file manager.
2. Allow notifications on Android 13+.
3. No brokerage account is required. Alpaca credentials are optional and stored
   in Android Keystore.
4. The package name is unchanged, so installing over v1.5 preserves app data.

This app is informational only. It is not financial advice and does not execute
trades or options instructions.
