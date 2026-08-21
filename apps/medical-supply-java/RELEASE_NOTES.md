# Release Notes

## 0.9.0-beta.2

- Adds a credential-free, bidirectional Power Apps interoperability layer through the synchronized folder.
- Accepts GUID-keyed product registration, receiving, issuing, and count-adjustment commands from Power Automate.
- Converts accepted requests into normal immutable inventory events with submitting-user attribution and idempotent IDs.
- Rejects malformed commands, inactive products, unknown lots, and issues above the latest visible balance.
- Publishes processed/rejected command archives and machine-readable receipts for Dataverse status reconciliation.
- Documents the Dataverse command table and serialized Power Automate inbox/receipt flow contract.

## 0.9.0-beta.1

- Adds a fast, asynchronous SQLite projection database in each user's local application-data folder, keeping the
  database away from OneDrive while retaining the shared inventory ledger as the source of record.
- Publishes Power BI- and Power Automate-friendly inventory, activity, demand, forecast, and forecast-validation
  exports with generation manifests and checksums.
- Adds adaptive demand forecasting that compares weighted averages, exponential smoothing, Croston, and TSB using
  rolling historical tests before selecting a model for each product.
- Improves reorder suggestions with lead time, review periods, safety stock, uncertainty ranges, and plain-language
  explanations while keeping recommendations advisory.
- Separates true consumption from waste, damage, destruction, expiry, and corrections so projections reflect actual
  demand and inventory reports preserve the reason for every change.
- Adds database migrations, fingerprint reconciliation, bounded history, corruption recovery, graceful shutdown,
  and detailed forecast-test records for support and audit review.

## 0.8.0-beta.2

- Simplifies daily navigation and consolidates receiving, removing, and count correction into the scanner-led
  inventory workflow, with persistent plain-language confirmation showing the before and after totals.
- Adds interactive, ledger-isolated practice for receiving new lots, changing existing lots, two-part UDI labels,
  inventory counts, batch scanning, and inventory search.
- Provides scannable synthetic training barcodes `MSDEMO100001` and `LOTTRAIN123`; practice runs entirely in the
  browser and cannot call inventory, catalog, batch-posting, or ledger APIs.
- Improves embedded help, the end-user guide, and the full first-run walkthrough with task-focused language for
  nurses, laboratory staff, and other routine inventory users.
- Ignores foreign application event files during Medical Supply replay and hardens shared-folder selection against
  PowerShell progress output, avoiding false reporting failures and invalid-path errors.

## 0.8.0-beta.1

- Automatically registers exact server-verified GUDID matches in Batch Scanner and preserves rich
  provenance, operator edits, verification time, approving Windows account, and quality follow-up.
- Uses a shared Java UDI assembler for stacked symbols, reverse scan order, serial detail, scanner
  prefixes, timeout/cancel, and explicit primary-only completion.
- Adds parsed batch review and filters, Product → Lot → Expiry inventory presentation, dispositions,
  quarantine/recall blocking, FEFO guidance, immutable corrections, transaction IDs, and end-shift reconciliation.
- Captures event-time operator name, Windows account, and onboarding record ID on every new event.
- Publishes separate active, inactive, and bounded-history ledgers plus a checksum manifest and optional
  external-flow acknowledgment status. No Dataverse authentication is performed by this application.
- Adds audited shared retention settings (730 days and 50 entries per lot by default), checkpoint
  metadata, backup/OneDrive health, integration administration, compact-mode preference, and isolated demo mode.

## 0.4.0-beta.2

- Adds a task-oriented home screen, grouped navigation, and global inventory search with direct
  inventory and exact-lot issue actions.
- Adds contextual help to every workflow, a replayable progress-based walkthrough, a printable
  operator quick reference, and offline-packaged user documentation.
- Improves first-time setup with explicit Windows-account confirmation, shared-folder review, and a
  final operator summary; records completed versus skipped walkthrough status independently.
- Makes receive and issue results persistent and explicit about product, lot, expiry, quantity, and
  remaining stock, and adds actionable audit/synchronization warnings to Home and Diagnostics.
- Publishes the atomic, read-only `exports/current-inventory.csv` projection for Power Automate and
  Dataverse, with stable alternate keys, stale-update timestamps, inactive rows, and documented flow
  and table contracts.

Beta qualification focus: validate onboarding for two distinct Windows accounts; responsive
navigation and search at 125–200% zoom; receive/issue result persistence; Help and printable guide
links; OneDrive delivery of `current-inventory.csv`; and idempotent Dataverse updates from duplicate
file-modified triggers.

## 0.4.0-beta.1

- Adds required first-time operator registration bound to the authenticated Windows process token.
- Stores readable names and walkthrough completion in a shared, immutable, per-account ledger under
  `configuration/onboarding-users` in the synchronized root.
- Allows multiple Windows users and workstations to onboard independently without replacing another
  user’s name or walkthrough status.
- Adds a skippable walkthrough for receiving, issuing, counting, inventory management, and audit
  diagnostics after the required name association.
- Blocks operational APIs until the current account is registered while allowing initial shared-folder
  selection, and exposes the known-user ledger in application state.
- Adds browser gate coverage and multi-user ledger persistence tests.

## 0.3.0-beta.1

- Reworks receiving around a single scanner-safe capture field that accepts Enter, CR/LF, and Tab
  suffixes and automatically restores scanner focus after each transaction.
- Adds explicit Rapid and Review receive modes plus a two-stage capture mode for labels whose GTIN
  and production data are printed as separate barcodes.
- Adds persistent, high-visibility receive status, distinct success/failure tones, and an eight-item
  session receipt history for workstation verification.
- Keeps unknown-product registration inline during both individual and batch receiving so operators
  do not lose their queue position.
- Adds a scanner-first Pick / Issue workspace that resolves exact stock lots from stored barcodes or
  paper-ledger QR codes before confirming quantity.
- Makes navigation responsive on narrower or zoomed workstation displays.
- Clarifies batch posting with both unit and line totals, and requires confirmation before clearing
  the complete batch queue.

Beta qualification focus: validate the scanner suffix configured at each workstation, both combined
and split GS1 labels, rapid-mode receipt feedback, exact-lot issue scans, browser zoom at 125–200%,
and recovery of unresolved batch registrations before wider deployment.

## 0.2.0-rc1

- Enforces OS-derived, non-editable Windows attribution and records user/device on events.
- Detects incomplete audit replay, visibly warns operators, and blocks incomplete reports.
- Automatically retries buffered writes and recovers valid orphan `.partial` event files.
- Reloads before removals, rejects locally unsafe picks, atomically archives lots depleted to zero,
  and marks any cross-workstation negative replay as an incomplete trail requiring audit review.
- Adds archive browse/restore, bulk expired-lot archive, catalog edit/retire, and inventory filters.
- Replaces prompt-based inventory actions with accessible dialogs and adds exact-lot history.
- Adds scanner workflow settings, optional two-scan production-data capture, and GUDID failure details.
- Adds append-only expiry distribution-list management; notification sending remains deferred.
- Hardens JSON nesting, GUDID URL construction, configuration saves, HTML escaping, CSV exports,
  and locale-independent report numbers.

Known limitations: absolute adjustments and catalog replacements are last-writer-wins; remote events
appear on the 15-second refresh rather than by push; notification sending and a multi-writer
cryptographic hash chain are deferred. OS attribution requires distinct Windows logins—shared Windows
accounts do not provide individual operator attribution. OneDrive is not a distributed locking
service: two genuinely simultaneous offline removals can conflict; replay detects a resulting negative
balance, blocks further writes and reports, and requires an audited correction.

## 0.1.0
- Event-sourced medical-supply tracker on a OneDrive-synchronized folder (Java 8, no Maven/Gradle).
- GS1 barcode decoding (AI 01/17/10/21/30) with FNC1 handling.
- Catalog + inventory projections; expiry color coding; PAR + consumption reorder advisor.
- FDA GUDID-backed registration (offline-first, best-effort, cached in the shared catalog).
- Management dashboard and exportable HTML/CSV/PDF report.
- React/MUI browser UI with QR label printing; Swing `--classic-ui` fallback.
