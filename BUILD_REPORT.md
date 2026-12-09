# Mag 7 Pulse — Build Report

Date: 2026-12-09  
Project: Mag 7 Pulse  
Repository: https://github.com/ramachandra1214-cloud/Mag7  
Branch: `mag7-pulse`  
Package: `com.mag7pulse.tracker`

## Result

**The Android debug APK builds successfully.**

```text
app/build/outputs/apk/debug/app-debug.apk
```

| Property | Value |
|---|---|
| Package name | `com.mag7pulse.tracker` |
| Version | 1.0 (versionCode 1) |
| minSdk | 26 |
| targetSdk | 34 |
| compileSdk | 34 |
| APK size | 8,433,224 bytes (8.0 MiB) |
| SHA-256 | `d66bfe103d648a473b1469855fe466b404a2cf20f1d87200bf45dc3c93182707` |
| MD5 | `30901e4e36e39d9bc7e57488694e21ed` |
| Signature | APK Signature Scheme v2, Android Debug key |
| Launch activity | `com.mag7pulse.tracker.MainActivity` |
| App label | Mag 7 Pulse |

`aapt dump badging` confirms:

```text
package: name='com.mag7pulse.tracker' versionCode='1' versionName='1.0'
sdkVersion:'26'
targetSdkVersion:'34'
application-label:'Mag 7 Pulse'
launchable-activity: name='com.mag7pulse.tracker.MainActivity'
```

`apksigner verify` confirms a valid v2 signature with the standard Android
Debug certificate (`CN=Android Debug`).

## Build environment

- OS: Debian GNU/Linux 13 (trixie)
- JDK: OpenJDK 21.0.13.1
- Gradle: 8.7 (wrapper)
- Android Gradle Plugin: 8.5.2
- Kotlin: 1.9.24
- Compose compiler: 1.5.14
- Android SDK platform: 34
- Android build-tools: 34.0.0
- Android platform-tools: installed
- No NDK/native code is used by this project.

The VM did not have a JDK or Android SDK preinstalled. JDK 21, Android
command-line tools, platform 34, build-tools 34.0.0 and platform-tools were
installed before building. `local.properties` points at `/opt/android-sdk`
and is intentionally excluded from git.

## Build commands

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export ANDROID_HOME=/opt/android-sdk
export ANDROID_SDK_ROOT=/opt/android-sdk
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH

./gradlew testDebugUnitTest --no-daemon --console=plain
./gradlew assembleDebug --no-daemon --console=plain
```

Final combined run:

```text
BUILD SUCCESSFUL in 12s
41 actionable tasks: 5 executed, 36 up-to-date
```

## Test result

- 43 tests reported, 42 offline tests passed, 0 failures, 0 errors.
- 1 opt-in network test was skipped in the normal run.
- The opt-in live test was run separately with `MAG7_LIVE_TEST=1` and passed,
  returning real Yahoo Finance data for all eight tickers.

Full details are in `TEST_RESULTS.md`.

## What was fixed

The supplied project compiled as-is, so there were no original Kotlin
compilation errors. The work focused on correctness, robustness and test
coverage.

1. **Previous-day level selection (Yahoo).** The old code compared the last
   bar's day with `regularMarketTime`. After the close or on a weekend, both
   could be the same day, causing the app to skip back an extra day. The
   parser now converts each bar timestamp to the exchange timezone and picks
   the last bar strictly before today. AAPL was cross-checked against Yahoo
   daily bars: 2026-12-08 High/Low was used, 2026-12-09 was excluded.
2. **Previous-day level selection (Stooq).** The daily parser now filters to
   dates before today, sorts by date and rejects today-only or invalid data
   instead of accidentally using an incomplete current-day bar.
3. **Non-finite values.** `Quote.isValid`, `dayChangePct` and live-quote
   validation now reject NaN and infinity. Invalid prices always show WAIT.
4. **Malformed provider responses.** Yahoo JSON parsing is wrapped so an
   HTML block page, an error payload or invalid JSON returns `null` and
   falls through to the next provider instead of throwing.
5. **Zero previous close.** A zero `chartPreviousClose` is treated as
   missing and replaced with the live open, preventing invalid support and
   resistance values.
6. **Thread safety.** The levels cache and mock-price map now use
   `ConcurrentHashMap`; `SignalNotifier.check` is synchronized so the
   foreground loop and WorkManager cannot race on duplicate-prevention state.
7. **Source labels.** Source strings are constants. The footer groups
   tickers by source (`DELAYED • Yahoo: AAPL, ...`) and each detail screen
   shows its own source. `(est. levels)` marks estimated levels.
8. **30-second updates.** The foreground loop is cancellation-safe, updates a
   visible "last updated" timestamp, and keeps the last good quotes if a
   refresh fails.
9. **Notifications.** The permission is requested only when not already
   granted. Notifications now open the app when tapped, and duplicate
   prevention remains keyed to the previous signal in SharedPreferences.
10. **WorkManager.** Background work has a network-connected constraint and
    propagates coroutine cancellation instead of retrying a cancelled worker.
11. **Tests.** The suite grew from 16 tests to 42 offline tests plus one
    opt-in live network test. Added Stooq daily parsing, Yahoo live/daily
    parsing, source selection, mock fallback, estimated-level labels,
    non-finite price handling, boundary signals and formatting tests.
12. **Test dependency.** Added `org.json:json:20240303` to the unit-test
    classpath because the Android `android.jar` used by local unit tests
    contains only stubs for `org.json`.

## Data provider verification

- **Yahoo Finance:** live request succeeded for all eight tickers on
  2026-12-09. Prices, support, resistance, previous close, 1-hour change and
  signals were captured in `TEST_RESULTS.md`.
- **Stooq:** live CSV requests from the build network returned HTTP 404
  (live endpoint) and a JavaScript bot-verification page (daily endpoint).
  The app treats both as failures and falls back to Yahoo. Stooq parsing is
  verified with fixtures.
- **Mock fallback:** verified by unit tests that force both real providers to
  fail. The result is valid and labelled `MOCK DATA`.

## APK verification

- APK exists and is non-empty: 8,433,224 bytes.
- Package name is exactly `com.mag7pulse.tracker`.
- Version 1.0 (versionCode 1).
- `aapt dump badging` succeeds.
- `apksigner verify` succeeds; v2 debug signature is valid.
- `zipalign -c -v 4` succeeds (`Verification succesful`).

Project ZIP:

| Property | Value |
|---|---|
| File | `Mag7Pulse-Android-Project.zip` |
| Size | 75,701 bytes |
| SHA-256 | `4c6d1cc653fbb3cc2eda0fb5872c4817621b93c5e4cb8c257e450510de782197` |
| Contents | Complete Android Studio project, Gradle wrapper, tests and docs |
| Excludes | `.git`, `.gradle`, `build/`, `local.properties`, original ZIP/PDF |

## Device testing

No Android phone or emulator was attached to the build environment.
Physical installation was **not** tested. The APK was inspected with the
Android build tools and is ready for sideloading.

## GitHub

- Repository: https://github.com/ramachandra1214-cloud/Mag7
- Branch: `mag7-pulse`
- Release tag: `mag7-pulse-v1.0-debug`
- Release page:
  https://github.com/ramachandra1214-cloud/Mag7/releases/tag/mag7-pulse-v1.0-debug
- Direct APK asset:
  https://github.com/ramachandra1214-cloud/Mag7/releases/download/mag7-pulse-v1.0-debug/app-debug.apk
- Project ZIP asset:
  https://github.com/ramachandra1214-cloud/Mag7/releases/download/mag7-pulse-v1.0-debug/Mag7Pulse-Android-Project.zip

The original `Mag7Pulse-Android-Complete.zip` and `BUILD_REPORT.pdf` remain
in the repository and were not overwritten or deleted.
