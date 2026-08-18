# Adaptive Demand Forecasting Implementation Plan

## Objective and safety boundary

Add explainable, adaptive demand forecasting per GTIN while keeping the immutable inventory event ledger
authoritative. Forecasts are planning advice only: they never create events or change quantities, lots,
catalog definitions, or dispositions. Model failure falls back to the existing deterministic forecast and
never blocks inventory work or reporting.

## Training data

Build a complete daily series, including zero-use days, from retained `CONSUMPTION` events. Exclude waste,
damage, destruction, expiry, recall, corrections, administrative changes, invalid dates, future events, and
periods with an incomplete ledger. Track history length, non-zero demand days, demand size, and intervals.

## Candidate models

All models implement a common dependency-free Java interface:

1. Weighted recent-demand baseline, always available.
2. Simple exponential smoothing for steady demand.
3. Croston forecasting for intermittent demand.
4. TSB forecasting for changing demand probability and obsolescence.

Neural networks are intentionally excluded for the expected catalog size and sparse history.

## Back-testing and selection

Use rolling-origin evaluation without future-data leakage. Compare horizon demand with actual demand using
weighted absolute error and forecast bias, applying a configurable additional penalty to underforecasting.
Use an adaptive model only when sufficient history and observations exist and it materially improves on the
baseline. Otherwise use the baseline and record the fallback reason.

## Recommendation rules

The selected model estimates demand. Deterministic policy still calculates reorder point, date, and quantity
from lead days, safety days, coverage days, usable inventory, and expiry. Publish expected, lower, and upper
demand estimates; earliest, expected, and latest depletion dates; model version; training cutoff; history;
back-test error and bias; confidence; fallback state; and a plain-language explanation.

## Storage and execution

Store disposable model runs, back-tests, and recommendations only in the Windows-user-scoped SQLite database.
Key runs by source fingerprint, policy version, model version, cutoff, and GTIN. Perform work asynchronously,
coalesce refresh requests, and retrain only when the authoritative fingerprint changes.

## Reporting

Publish `fact-demand-forecast.csv` and `fact-forecast-backtest.csv`, and extend reorder recommendations without
removing existing columns. Include model package version, policy version, cutoff, row counts, source fingerprint,
and checksums in the generation manifest. Power BI and Power Automate must use the existing manifest generation
and checksum validation protocol.

## User experience

Primary wording shows the action: order quantity/date, expected use, likely range, and confidence. A disclosure
explains recent usage, usable stock, lead and safety allowance, historical accuracy, and fallback use. Algorithm
names remain in support details.

## Testing and acceptance

Test daily-series construction, zero days, all model calculations, back-test isolation, selection, fallback,
intervals, expiry adjustments, rounding, sparse and changing demand, obsolete products, outliers, invalid dates,
model failure, shutdown, CSV contracts, checksums, and backward compatibility. A 200-product refresh must remain
responsive in the background and every result must be reproducible from its source fingerprint and policy version.
