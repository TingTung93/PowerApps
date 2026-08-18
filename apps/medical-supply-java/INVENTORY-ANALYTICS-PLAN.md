# Local inventory database and analytics export plan

## Objective

Keep Medical Supply responsive as event history grows, while providing stable tables for Power BI,
Power Automate, Microsoft Lists, dataflows, and Dataverse. Shared immutable events remain the audit and
synchronization source. A workstation-local SQLite database is a disposable indexed projection.

## Architecture

1. Continue writing one immutable JSON file per shared inventory event.
2. Import each event ID once into
   `%LOCALAPPDATA%/MedicalSupply/database/users/<windows-account-key>/medical-supply.db` on a single
   background writer. The account key is a one-way hash of the authenticated Windows account.
3. Store normalized events, products, lots, and projection metadata with versioned migrations.
4. Use SQLite for indexed history and analytical queries after parity qualification; retain automatic
   rebuild from shared events if the database is missing, corrupt, or behind.
5. Atomically replace each tool-neutral CSV only after a complete projection is available. Consumers
   treat the set as consistent only after verifying the manifest generation and checksums.

The SQLite file, its WAL, and its lock files must never be placed beside the application or in OneDrive,
Teams, a network share, or the configured shared root. Launching the app directly from a synchronized
folder does not change the database location.

## Export contract

- `dim-products.csv`: one row per GTIN and stable product key.
- `dim-lots.csv`: one row per lot/expiration combination and stable inventory key.
- `fact-inventory-activity.csv`: one row per quantity-changing event, with activity classification,
  signed quantity change, resulting lot balance, and operator identity.
- `snapshot-current-inventory.csv`: one row per active usable lot.
- `fact-reorder-recommendations.csv`: one row per active product with demand rates, days of supply,
  depletion date, reorder point/date, suggested quantity, receipt interval, and confidence.

Existing `active-inventory.csv`, `inactive-inventory.csv`, and `history-ledger.csv` remain compatible.

## Demand classification

- `CONSUMPTION`: stock picked for use; contributes to demand forecasts.
- `RECEIPT`: stock received; contributes to receipt interval and typical receipt quantity.
- `LOSS`: wasted, destroyed, expired, recalled, or otherwise made unavailable; reduces usable stock but
  does not inflate demand.
- `CORRECTION`: absolute counts and audited corrections; changes balance but not demand.
- `OTHER`: non-quantity events.

## Forecast rules

- Calculate 7-, 30-, and 90-day consumption rates from `CONSUMPTION` only.
- Use a weighted daily rate: 60% recent 30-day rate, 30% from the earlier configured planning window,
  and a 10% whole-window stabilizer.
- Exclude unavailable, expired, recalled, quarantined, destroyed, and archived lots from usable stock.
- Compute days of supply and depletion date only when weighted demand is positive.
- Reorder point equals lead-time demand plus configured safety-days demand.
- Suggested quantity covers the configured coverage interval, rounded up, less usable on-hand.
- Publish average and median days between receipts and average received quantity.
- Mark confidence `LOW`, `MEDIUM`, or `HIGH` from observed consumption days.

## Delivery and verification

1. Introduce dependency pinning and portable packaging for Xerial SQLite JDBC.
2. Add schema migration and idempotent-import tests.
3. Add forecast classification and deterministic clock tests.
4. Add exact CSV header, stable-key, escaping, and atomic-publication tests.
5. Run the existing full Java suite and browser build.
6. Qualify SQLite/event parity before changing UI reads from the in-memory projection.

## Recovery and compatibility

SQLite import failures must not block shared event replay or inventory writes. The app reports the cache as
degraded, continues using the current in-memory projection, and schedules a rebuild. Export schema changes
are additive within schema version 2; breaking changes require a new version and parallel transition files.
