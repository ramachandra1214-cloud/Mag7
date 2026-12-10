# Mag Pulse 1.5 — Test Results

Date: 2026-12-10 (America/New_York build host)
Project: `/workspace/project/Mag7`
Branch: `v1.5-consolidated`
Package: `com.mag7pulse.tracker`

## Normal unit test run

Command:

```bash
./gradlew :app:testDebugUnitTest --no-daemon --console=plain
```

Result:

```text
BUILD SUCCESSFUL
161 tests completed
0 failures
0 errors
5 skipped (opt-in integration tests)
24 test result XML files
```

The skipped tests remain opt-in network/backtest/audit tests:

- `LiveProviderIntegrationTest.liveFetchCoversAllElevenTickersWithAnalysis`
- `BacktestIntegrationTest.realDataBacktestAcrossAllElevenTickers`
- `EngineAuditIntegrationTest.multiTimeframeRejectionAudit`
- `EngineAuditIntegrationTest.dailyOnlyRejectionAudit`
- `PolicyValidationIntegrationTest.chronologicalPolicyComparison`

## New and updated tests for v1.5

### Watchlist and custom order

`TickerOrderTest` covers:

- all 11 symbols in the default order;
- duplicate and unknown symbols removed, missing symbols appended;
- moving SPY to the first position;
- order surviving repository re-creation (app restart model);
- reset restoring and persisting the default order;
- repeated reads/reconciliation, representing automatic refreshes, not changing
  the user order;
- moving to the same position remaining stable.

`UiFormatTest` also verifies that every watchlist symbol has its own unavailable
placeholder with `WAIT`, no live signal, `NO DATA` source and no invented
intraday result. It verifies 22 independent research keys (11 symbols × 14D/30D).

### Refresh

`RefreshControllerTest` now covers:

- manual refresh while the 30-second automatic loop is active;
- automatic refresh continuing after a manual refresh;
- no overlapping request while one is running;
- spinner/refresh-state transitions;
- last successful timestamp preservation on partial failure and failure;
- diagnostics per-symbol success/failure.

### Intraday support events

`IntradaySupportBreakdownTest` uses a deterministic synthetic SPY fixture:

- start near $724, support near $713;
- 30-minute completed-candle decline below $713;
- daily engine result remains `WAIT`;
- intraday classification is `SUPPORT_BREAKDOWN`;
- the quote model exposes both `WAIT` and the intraday alert;
- support level, actual price, percentage distance, confirmation timestamp,
  timeframe, feed and volume state are present;
- elevated volume is `CONFIRMED`; normal volume is `INSUFFICIENT`;
- `SUPPORT_APPROACHING` is detected without claiming a breakdown;
- `SUPPORT_RETEST` is detected while the breakdown remains active;
- `POSSIBLE_FALSE_BREAKDOWN` clears the active breakdown after recovery;
- an incomplete candle below support is rejected;
- stale bars and insufficient bars produce `INSUFFICIENT_DATA` and no confirmed
  breakdown.

The fixture is synthetic. It is not a statement about a current market price.

### Reference levels and notifications

`ReferenceLevelTest` verifies method, period, source, timestamp and status for
previous-session and swing levels, VWAP, stale levels, unavailable prices and the
absence of “safe to” / “will bounce” language.

`NotifierTest` verifies that support approaching, breakdown, retest and false
breakdown classifications are significant, while repeated identical states are
suppressed.

## Live Yahoo / Stooq run

Command:

```bash
MAG7_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*LiveProviderIntegrationTest' --no-daemon --console=plain
```

Result: **BUILD SUCCESSFUL**. The live test fetched all eleven symbols from
Yahoo and returned real provider data or an explicit no-data result. The live
SPY observation at test time was regular `711.225` with previous-session support
`714.55` and resistance `727.64`; the daily signal was `WAIT`. That is exactly
the kind of case the intraday layer is designed to report separately.

The repository warning was `[Stooq unavailable]`. Stooq's keyless quote endpoint
returned HTTP 404 and its historical endpoint returned a JavaScript
browser-verification page during validation. Stooq CSV parsing, previous-day
selection and Yahoo-plus-Stooq merge logic remain covered by unit tests, but
live Stooq data was not available. This is an external provider blocker, not a
build failure, and no mock price was substituted.

## Not tested

- No physical Android device or emulator was attached (`adb devices` returned an
  empty list). Installation, runtime rendering, drag gestures, notification
  delivery and WorkManager execution on hardware were **not** tested.
- No Alpaca credentials were supplied, so no live authenticated Alpaca request
  was made. Alpaca request construction, feed separation, SIP delay and error
  handling are covered with the existing in-process fake transport tests.
- No end-to-end 14D/30D SIP request was made without credentials.
- The Compose UI was compiled and its state models were unit-tested. Pixel-level
  UI tests and physical-device accessibility tests were not run.
