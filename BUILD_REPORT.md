# Mag 7 Pulse 1.3 — Build Report

Date: 2026-12-10
Repository: https://github.com/ramachandra1214-cloud/Mag7
Branch: `mag7-pulse`
Package: `com.mag7pulse.tracker`

## Result

**The v1.3 debug APK builds successfully and the default unit test suite
passes.**

```text
app/build/outputs/apk/debug/app-debug.apk
```

| Property | Value |
|---|---|
| Package name | `com.mag7pulse.tracker` |
| Version | **1.3** (versionCode **4**) |
| minSdk | 26 |
| targetSdk | 34 |
| compileSdk | 34 |
| APK size | 8,530,351 bytes |
| SHA-256 | `9c877771e866fbf8c1bf18b4e2878c20cda137a17afc78a703b6415e710fe5ac` |
| Signature | APK Signature Scheme v2, Android Debug key |
| Project ZIP | `Mag7Pulse-Android-v1.3-Project.zip` (390 KB) |
| Launch activity | `com.mag7pulse.tracker.MainActivity` |
| App label | Mag 7 Pulse |

`aapt dump badging` confirmed:

```text
package: name='com.mag7pulse.tracker' versionCode='4' versionName='1.3'
sdkVersion:'26'
targetSdkVersion:'34'
```

`apksigner verify` confirmed:

```text
Verified using v2 scheme (APK Signature Scheme v2): true
Number of signers: 1
```

No API key, token or credential is embedded. Yahoo and Stooq only.

## Build environment

- Debian GNU/Linux 13
- OpenJDK 21.0.13.1
- Gradle 8.7 wrapper
- Android Gradle Plugin 8.5.2
- Kotlin 1.9.24
- Compose compiler 1.5.14
- Android SDK platform 34
- Android build-tools 34.0.0
- No NDK/native code in this project

## Commands

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH

./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

Final result:

```text
BUILD SUCCESSFUL
```

## Test result

Default offline suite:

```text
105 tests, 0 failures, 0 errors, 5 skipped
```

The five skipped tests are opt-in network/data tests:
`LiveProviderIntegrationTest`, `BacktestIntegrationTest`,
`EngineAuditIntegrationTest` (2 tests) and
`PolicyValidationIntegrationTest`.

Additional runs:

- `MAG7_LIVE_TEST=1`: **passed** with real Yahoo data for all eight tickers.
- `MAG7_BACKTEST=1`: **passed**; daily-only results are in `BACKTEST.md`.
- `MAG7_AUDIT=1`: **passed**; actual rejection counts are in `SIGNAL_AUDIT.md`.
- `MAG7_POLICY=1`: **passed**; chronological train/validation/test results are
  in `BACKTEST.md` and `SIGNAL_AUDIT.md`.
- No physical Android device or emulator was attached.

Full evidence: `TEST_RESULTS.md`.

## What changed in 1.3

### Signal diagnostics

- `DecisionDiagnostics` records candidate direction, basis, every policy check,
  all rejection reasons and applied thresholds.
- Every WAIT now exposes all failed checks, not just the first one.
- Detail screen shows the full decision diagnostics.
- Diagnostics screen shows the latest candidate and failed checks for all eight
  tickers, plus the current thresholds.
- Main screen remains the clean Muse layout.

### Root-cause audit

- Candidate frequency was not the bottleneck: 1,127/2,000 daily-only bars and
  270/472 full four-timeframe decision points had a price outside the previous
  day's range.
- The daily-only v1.2 test made volume look dominant (924 failures), but with
  the real 15-minute input volume failed only 19 times.
- The full-engine blockers were distance to opposing level (238 failures),
  confidence (132), daily trend conflict (88) and regime (57).
- The confidence formula double-counts the score difference; this is documented
  but not changed without out-of-sample support.
- The failed-breakout lookback was reduced from three daily bars to one. This is
  a logic correction, not a threshold reduction.

### Backtesting

- Added `BacktestEngine.runMultiTimeframe(...)` with daily + 1h + 15m + 5m real
  history, aligned timestamps, no future bars and historical intraday clocks.
- Added `BacktestDiagnostics` with candidate counts and per-check failures.
- Added chronological train/validation/test comparison and per-ticker results.
- Added the `allowNonBreakoutDirectional` experiment. It is disabled by default
  because the out-of-sample result did not support it.
- No thresholds were lowered to manufacture signals.

### Preserved from 1.2

- Muse-style main screen.
- Yahoo and Stooq only.
- Eight tickers only.
- Extended-hours prices isolated from the signal.
- 30-second foreground refresh, WorkManager background check and notifications.
- Diagnostics and structured logging.
- Detail screen and price chart.
- No paid services or credentials.

## Root-cause summary

The low v1.2 signal frequency was the product of a long AND chain, not a lack of
breakout candidates. The daily-only test misidentified volume because it lacked
the 15-minute volume series. The corrected four-timeframe test shows distance,
confidence, daily-trend conflict and regime as the largest blockers. The
out-of-sample sample is too small and too weak to justify loosening thresholds.
See `SIGNAL_AUDIT.md`.

## Release

- Tag: `mag7-pulse-v1.3-debug`
- Release: https://github.com/ramachandra1214-cloud/Mag7/releases/tag/mag7-pulse-v1.3-debug
- APK: https://github.com/ramachandra1214-cloud/Mag7/releases/download/mag7-pulse-v1.3-debug/app-debug.apk
- Project ZIP: https://github.com/ramachandra1214-cloud/Mag7/releases/download/mag7-pulse-v1.3-debug/Mag7Pulse-Android-v1.3-Project.zip

v1.0, v1.1 and v1.2 releases are preserved. The original
`Mag7Pulse-Android-Complete.zip` and `BUILD_REPORT.pdf` remain in the repository.

## Physical device

No device or emulator was attached. `adb devices` showed no device. Physical
installation was **not** tested. The APK was inspected with `aapt`, `apksigner`
and `unzip`.
