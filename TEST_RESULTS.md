# Mag 7 Pulse 1.4 — Test Results

Date: 2026-12-10 (America/New_York build host)
Project: `/workspace/project/Mag7`
Branch: `v1.4-intraday`

## Normal unit test run

Command:

```bash
./gradlew :app:testDebugUnitTest --no-daemon --console=plain
```

Result:

```text
BUILD SUCCESSFUL
139 tests completed
0 failures
0 errors
5 skipped (opt-in integration tests)
21 test result XML files
```

The skipped tests are opt-in network/backtest/audit tests:

- `LiveProviderIntegrationTest.liveFetchCoversAllElevenTickersWithAnalysis`
- `BacktestIntegrationTest.realDataBacktestAcrossAllElevenTickers`
- `EngineAuditIntegrationTest.multiTimeframeRejectionAudit`
- `EngineAuditIntegrationTest.dailyOnlyRejectionAudit`
- `PolicyValidationIntegrationTest.chronologicalPolicyComparison`

## Live Yahoo / Stooq run

Command:

```bash
MAG7_LIVE_TEST=1 ./gradlew :app:testDebugUnitTest \
  --tests '*LiveProviderIntegrationTest' --no-daemon --console=plain
```

Result: **BUILD SUCCESSFUL**. The live test fetched all eleven symbols from
Yahoo and verified that every displayed extended-hours snapshot had a real
timestamp and price. The repository reported one warning: `[Stooq unavailable]`.

Stooq's keyless quote endpoint now returns HTTP 404, and its historical endpoint
returns a JavaScript browser-verification page. A direct probe on 2026-12-10
confirmed this external change. Stooq CSV parsing, previous-day selection and
Yahoo-plus-Stooq merge logic remain covered by unit tests, but live Stooq data
was not available. This is an external provider blocker, not a build failure,
and no mock price was substituted.

Sample live output (2026-12-10):

```text
AAPL  regular=348.60  signal=WAIT  support=348.14  resistance=353.85  pre=348.06
MSFT  regular=455.055 signal=WAIT  support=453.55  resistance=470.88  pre=452.42
NVDA  regular=128.435 signal=WAIT  support=128.76  resistance=134.39  pre=130.83
AMZN  regular=253.80  signal=WAIT  support=254.09  resistance=260.80  pre=254.61
META  regular=660.39  signal=WAIT  support=639.75  resistance=662.75  pre=656.93
GOOGL regular=276.91  signal=WAIT  support=278.36  resistance=285.12  pre=279.49
TSLA  regular=355.55  signal=WAIT  support=348.17  resistance=361.20  pre=349.30
SPY   regular=716.11  signal=WAIT  support=714.55  resistance=727.64  pre=717.33
VEEV  regular=272.08  signal=WAIT  support=271.78  resistance=280.39  pre=273.84
GLD   and SLV were also returned; see the XML report for the full rows.
```

All eleven symbols returned real Yahoo provider data. WAIT is a valid result
when the policy gates are not met; it is not a test failure. The Stooq warning
is reported above rather than hidden.

## New and updated tests

- `AlpacaClientTest` — parser, IEX/SIP separation, 15-minute SIP clamp, independent
  per-symbol verification, 401 handling, credentials in headers only.
- `CredentialManagerTest` — secret redaction, session-only default, persistent
  vault semantics, blank input rejection.
- `IntradayEngineTest` — upward/downward momentum, reversal, weakening,
  volatility expansion, unusual volume, insufficient data, session close,
  timeframe conflict reporting, notification dedupe.
- `HistoricalResearchTest` — 14/30 session windows, SIP-only bars, pre/post
  exclusion, no gap filling, insufficient sample, reversal statistics.
- `ExchangeCalendarTest` — weekends, holidays, normal and early closes.
- Existing `RepositoryTest`, `DiagnosticsTest`, `UiFormatTest`, `AnalysisEngineTest`,
  `BacktestTest`, `DecisionDiagnosticsTest` updated for the eleven-instrument
  watchlist and LIVE/DELAYED/MOCK DATA labels.

## Not tested

- No physical Android device or emulator was attached (`adb devices` returned an
  empty list). Installation, runtime rendering, notification delivery and
  WorkManager execution on hardware were **not** tested.
- No live Alpaca request was made because no Alpaca credentials were supplied to
  this environment. Alpaca request construction, feed separation, SIP delay and
  error handling are covered with an in-process fake transport.
- No end-to-end 14D/30D SIP request was made without credentials.
