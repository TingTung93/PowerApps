# Medical Supply Java — Next Improvements Implementation Plan

**Date:** 2026-08-11
**Target:** `apps/medical-supply-java`
**Starting point:** `0.4.0-beta.2` plus the current uncommitted GUDID provenance, stacked-UDI,
and operator-history fixes
**Objective:** Reduce operator intervention, improve inventory safety and traceability, and make the
OneDrive/Power Automate/Dataverse workflow observable and supportable.

## Product principles

1. The immutable event files remain the audit authority. CSV, reports, and Dataverse are projections.
2. The operator identity shown to users is the registered human name plus immutable Windows account.
   Device identity is diagnostic data, not operator identity.
3. Scanner beeps are input acknowledgments; only an accepted application result proves a transaction.
4. High-confidence work should flow automatically. Ambiguous, conflicting, or unsafe work should stop
   with a specific explanation and recovery action.
5. Every phase must be independently buildable, testable, qualifiable, and releasable.

## Resolved product decisions

- **Automatic GUDID registration requires only a valid GTIN match.** Missing name, manufacturer, or
  category does not block registration; it creates a catalog-quality follow-up item.
- **Serial numbers are stock/event details, not inventory-row identity.** The current-state grain is
  one row per GTIN + lot + expiry combination. Serial values remain searchable in history.
- **Lot hierarchy is required.** Product → lot → expiry is the primary inventory hierarchy.
- **Storage-location hierarchy and transfer workflows are deferred.** No placeholder location model
  should be introduced now.
- **No user privilege or second-person approval gating is planned at this time.** Windows identity is
  for attribution, not authorization.
- **The Java app has no Dataverse permission or connection.** It stores the active-inventory CSV in
  the approved Teams-synchronized folder and performs no Dataverse API calls. A separately authorized
  Power Automate flow, created and owned outside this application, may consume that file.
- **There is no service account.** Flow ownership, connection authorization, support, and continuity
  are external administrative responsibilities. The Java app must work normally when no flow exists.
- **Current-state exports are split by lifecycle.** `active-inventory.csv` and
  `inactive-inventory.csv` each contain at most one row per GTIN + lot + expiry. Dataverse consumes
  the active ledger; the inactive ledger supports reconciliation and historical operations.
- **Active inventory contains active lots only.** Inactive inventory contains expired, wasted,
  destroyed, recalled, quarantined, archived, and otherwise closed lots with an explicit disposition
  and reason where applicable.
- **History retention defaults to two years and is shared configuration.** Use
  `historyRetentionDays=730` by default. Changes are retained according to that shared setting on all
  workstations; changing it creates an audited shared-configuration revision.
- **The readily accessible History ledger is bounded to 50 entries per lot.** Use
  `historyEntriesPerLot=50` as the shared default and enforced maximum. When a 51st retained change
  is added, the oldest current entry moves into an immutable retained history segment; it is not
  discarded before its retention date.
- **Expected catalog maximum is approximately 200 products.** Scale testing should emphasize lots
  and event history rather than unrealistic catalog counts.

## History storage decision

Do not attach an ever-growing mutable history array to each CSV ledger row. That design would make
every action rewrite a shared lot row, increase OneDrive conflict risk, enlarge every Power Automate
run, and weaken append-only recovery.

Use four layers instead:

1. **Immutable action events** remain the fine-grained audit source while they are in the live event
   set.
2. **Active and inactive lot ledgers** are bounded, replaceable current-state projections with one
   row per GTIN + lot + expiry and no inline action history.
3. **The History ledger** exposes up to the newest 50 retained changes per lot for routine lookup.
   Each row is an action entry keyed by immutable event ID and includes lot key, action, quantity
   change/resulting balance, disposition, event time, registered human name, and Windows account.
4. **Validated checkpoints and closed-period history bundles** hold older in-retention history,
   reduce live replay, and control filesystem entry counts. A bundle is immutable,
   checksum-protected, contains the original events plus an
   index by lot/account/date, and can be expanded for audit. Events are bundled only after every
   workstation/pending-write and retention precondition is satisfied. Original loose files move to
   a recoverable archive area; they are not silently discarded.

This controls operational file count without sacrificing two-year per-action fidelity or introducing
a shared mutable inventory-ledger row. At retention expiry, removal occurs only through a validated
maintenance operation that records the applied policy, cutoff, counts, and bundle hashes.

## Baseline consolidation — ship current fixes first

Before beginning the roadmap, commit and release the current fixes:

- Preserve `GUDID` provenance from Batch Scanner and Product Registration saves.
- Display the selected definition source before registration.
- Constrain stored sources to `MANUAL` or `GUDID`.
- Detect and pair stacked UDI in Receive and Batch Scanner.
- Display registered human name plus Windows account in inventory history; omit workstation identity
  from user-facing history and the Dataverse inventory projection.
- Add regression tests for allowed provenance and operator-history responses.

Acceptance: full `build.ps1` passes; a GUDID-populated batch item appears as GUDID in Reports &
Planning; a stacked UDI produces one inventory line; history shows `Name (DOMAIN\account)` and no
machine name.

## Phase 1 — automatic registration and scanner intelligence

### 1. Automatic GUDID batch registration

When an unknown GTIN has a successful, sufficiently complete GUDID match, register it automatically
and continue posting the batch. Interrupt the operator only for missing, ambiguous, or conflicting
data.

Implementation:

- Add a server operation that previews and registers an unknown product from a specific GUDID result
  in one validated operation; do not trust a client-supplied `source=GUDID` assertion alone.
- Define the minimum automatic field as a valid GTIN match. Missing descriptive fields create a
  catalog-quality follow-up flag but do not interrupt batch receipt.
- Return explicit outcomes: `AUTO_REGISTERED`, `ALREADY_REGISTERED`, `NEEDS_REVIEW`,
  `LOOKUP_UNAVAILABLE`, and `CONFLICT`.
- Batch summary reports posted lines, automatically registered products, manual reviews, and errors.
- Add a setting allowing sites to disable automatic registration while retaining GUDID suggestions.

Tests:

- Successful match registers once and posts all matching queued items.
- Duplicate triggers and repeated GTINs remain idempotent.
- Lookup outage never creates a misleading GUDID record.
- Existing conflicting catalog identity is never overwritten silently.

### 2. Server-side stacked UDI assembler

Move definitive pairing from React into Java so browser Receive, Batch Scanner, classic UI, and future
imports share one implementation.

Support:

- GS1 scanner prefixes `]d2` and `]C1`.
- Parenthesized and raw application identifiers.
- Primary GTIN followed by lot, expiry, manufacture date, serial, or combinations. Lot and expiry
  define the inventory row; serial remains stock/event detail.
- Variable-length lot and serial values with FNC1/group separators.
- Production-data-first scan order.
- Multiple repeated pairs released from scanner memory.
- Explicit primary-only completion.
- Timeout/cancel behavior that never joins symbols from different physical items.

Add `UdiAssemblySession` with unit tests built from real de-identified scanner samples. The UI should
show the two original symbols, parsed fields, and combined interpretation before an ambiguous post.

### 3. Batch review workspace

Replace raw-barcode-only review with parsed columns:

| Product | GTIN | Lot | Expiry | Serial | Quantity | Definition | Status |
|---|---|---|---|---|---:|---|---|

Add filters for Ready, Auto-registered, Needs review, and Error. Allow correction of pairing,
quantity, or product definition without losing queue position. Provide “Post all ready lines”; unsafe
lines remain unposted.

## Phase 2 — durable identity and catalog provenance

### 4. Immutable operator snapshot on every event

Extend each new operational event with:

- `actorWindowsAccount`
- `actorDisplayName`
- `actorRegistrationRecordId`

Keep the Windows account as the durable identity. History displays the event-time name and account,
so a later display-name correction does not rewrite history. Backward replay resolves older events
through the onboarding ledger and labels the result as resolved rather than captured.

### 5. Rich product-definition provenance

Replace the single source label with:

- Source type: GUDID, Manual, Imported, or GUDID with operator edits.
- Lookup timestamp and GUDID identifier/version where available.
- Original suggested values.
- Final accepted values.
- Fields changed by the operator.
- Approving Windows account and event ID.

Catalog updates remain append-only. Reports & Planning should show a provenance timeline and offer a
“Refresh from GUDID” comparison, never an automatic overwrite.

### 6. Catalog-quality queue

Add a management queue for products with missing manufacturer/category, placeholder names, stale
GUDID verification, duplicate GTIN aliases, or conflicting descriptions. Provide bulk category
assignment and supervised resolution while preserving every previous definition.

## Phase 3 — lot hierarchy and disposition controls

### 7. First-class lot hierarchy

Make Product → Lot → Expiry the consistent hierarchy across Inventory, Count, Issue, Reports,
Dataverse, and history. A lot row aggregates quantity across item/serial details while retaining
serial-level events for lookup. Storage locations and transfers remain explicitly deferred.

### 8. Explicit inventory disposition

Replace the coarse active/archive presentation with:

- Available
- Quarantined
- Recalled
- Expired
- Damaged
- Pending review
- Issued/consumed
- Archived

Only Available stock is issuable. Dashboard and Dataverse must separate physically present stock from
available-to-issue stock. Every disposition change requires a reason and Windows identity.

### 9. Recall and quarantine workflow

Add GTIN/lot searches that can place affected inventory into quarantine, produce
a printable action list, record review completion, and prevent release. Do not claim automatic FDA
recall integration until a validated data source and organizational procedure are approved.

### 10. FEFO picking assistance

When an operator searches or scans a product, recommend the earliest-expiring eligible lot while
still requiring physical-label confirmation. Explain why another lot is blocked or deprioritized.
Never silently substitute a scanned lot.

## Phase 4 — transaction quality and correction

### 11. Audited correction workflow

Provide explicit correction actions for wrong product, lot, expiry, quantity, source
attribution, and duplicate receipt. Corrections emit reversal/superseding events that reference the
original event ID. No UI or API may rewrite an event file.

### 12. Transaction receipts and undo window

After a successful receive, issue, transfer, or adjustment, show a durable receipt containing product,
lot, expiry, quantity, resulting balance, operator, and event ID. Offer “Correct this transaction” for
a short UI window; it starts the audited correction workflow rather than deleting the event.

### 13. Session reconciliation

Track an operator’s current-session totals and exceptions. End Shift should show receipts, issues,
adjustments, unresolved batch lines, pending writes, audit errors, and Dataverse status. It should
produce an optional signed reconciliation report without blocking emergency shutdown.

### 14. Clear warnings for sensitive actions

Require explicit review/confirmation and a reason for large adjustments, recalled-item disposition,
catalog identity conflicts, and correction of old events. Record the Windows identity. Do not add
roles, privilege gates, or second-person approval at this time.

## Phase 5 — integration-file publication and optional downstream visibility

### 15. Split active and inactive lot ledgers

Replace `exports/current-inventory.csv` with:

- `exports/active-inventory.csv` — one row per active GTIN + lot + expiry; this is the only regular
  Power Automate source intended for downstream Dataverse updates.
- `exports/inactive-inventory.csv` — one row per inactive GTIN + lot + expiry for reconciliation,
  restore workflows, and controlled historical review.
- `exports/history-ledger.csv` — up to the newest 50 retained changes per lot for routine lookup.
  Older entries still within the configured retention period remain in immutable history segments
  and are available through on-demand history/audit export.

Both files use the same schema and stable lot key. A row moves between files when its lifecycle state
changes. Include projection checksum, complete/incomplete flag, row count, and maximum source-event
time in a small companion manifest. The external flow design should deactivate a Dataverse row only
from a complete projection; this behavior is documented guidance, not code or authority held by the
Java app.

Only `active-inventory.csv` is intended as the regular Power Automate/Dataverse source. The inactive
and History ledgers remain Java/Teams files unless an authorized external owner later chooses to
consume them.

### 16. Optional downstream acknowledgment channel

If the authorized flow owner can safely write to the Teams folder, allow Power Automate to write a
small optional acknowledgment artifact containing projection checksum, processed UTC, flow run ID,
row counts, stale skips, and error summary. The app may display:

- Export generated locally.
- Observed in OneDrive.
- Processed successfully by Dataverse.
- Delayed or failed.

The acknowledgment is operational evidence, not proof of inventory accuracy. Its absence is
`Not configured` or `Status unavailable`, not an application error. The Java app never authenticates
to Dataverse and never requires this file to receive, issue, count, report, or publish CSVs.

### 17. Projection generation and downstream guidance

- Include a deterministic projection checksum and maximum source-event time.
- Document stable alternate-key upserts and rejection of older per-row timestamps for the external
  flow owner; do not implement these as Java-to-Dataverse calls.
- Document scheduled reconciliation of active lot-row count, active quantity, and newest activity
  time as an external flow responsibility.
- The Java app reports only file publication health unless an optional acknowledgment is present.
- Define a single designated publisher if field experience shows OneDrive conflict copies from
  multiple active workstations.

### 18. Integration administration screen

Show export files, last local publication, row counts, checksums, and a safe “Republish current
projection” action. Show downstream status only when an optional acknowledgment exists, clearly
labeled as externally reported. Keep technical identifiers behind an expandable support section.

## Phase 6 — usability, accessibility, and support

### 19. Browser-level workflow automation

Add Playwright or an equivalent browser harness for onboarding, GUDID auto-registration, stacked UDI,
batch review, receive, issue, count, operator attribution, global search, help, and error recovery.
Use a temporary shared root and deterministic fake GUDID service.

### 20. Accessibility qualification

- Keyboard-only operation for every workflow and dialog.
- Visible focus and restored scanner focus after dialogs.
- Screen-reader status announcements without duplicate speech.
- Non-color indicators for expiry, disposition, and transaction results.
- 200% zoom and Windows scaling at 100%, 125%, and 150%.
- Minimum touch targets for tablet use.

### 21. Contextual error recovery

Every error should answer: what happened, whether anything was saved, what inventory changed, and the
next safe action. Add stable support codes and a copyable redacted diagnostic bundle. Avoid exposing
raw patient, recipient, or sensitive inventory details.

### 22. Training and demonstration mode

Provide a visibly marked demo environment backed by disposable local data. Walkthrough tasks can use
sample products without creating production events. Never allow a demo session to point at the
approved production root.

### 23. Task-focused compact mode

Add an optional compact daily-work layout that emphasizes Receive, Issue, Count, and Find without
introducing roles or privilege gating. Management and support remain available through navigation.
Windows identity continues to provide attribution only.

## Phase 7 — reliability, deployment, and lifecycle

### 24. Backup and restore verification

Add a read-only backup health check that confirms event, configuration, onboarding, and projection
coverage. Provide a restore-validation command that replays a copy and compares event count,
projection checksum, and catalog count before production use.

### 25. OneDrive health awareness

Detect unavailable roots, placeholder-only files, conflict copies, long-unsynced local pending files,
and suspicious clock differences. Describe locally observed state accurately; do not claim cloud sync
completion without acknowledgment.

### 26. Controlled application updates

Show current version/channel, publish date, and support status. Add signed-package verification and a
read-only update notification. Do not self-update the running JAR until rollback, signature validation,
and site change-control requirements are defined.

### 27. Performance and scale gates

Add qualification gates for 200 catalog products, 10,000 active/inactive lot rows, 100,000 live loose
events, and 1,000,000 events across closed-period bundles. Measure replay, search, batch parsing, CSV
publication, bundling, archive lookup, memory, and UI rendering. Checkpoints are rebuildable,
checksum-validated caches and can never conceal an incomplete source set.

### 28. Event checkpointing and closed-period bundles

Create deterministic checkpoints of catalog, active/inactive lot balances, and the ordered event
boundary. Bundle eligible older events by closed month or quarter with a manifest containing event
count, first/last time, event IDs, content hashes, bundle hash, and indexes by lot and Windows account.
Startup validates the latest checkpoint and replays only later loose events; audit/history can load a
bundle on demand. A failed validation falls back to full replay and raises a visible warning.

The History ledger retains the newest 50 entries per lot. On the 51st entry, the oldest current entry
moves into the appropriate immutable history segment. Segments remain queryable until their events
fall outside the shared `historyRetentionDays` cutoff.

### 29. Retention and archival policy tooling

Provide reports showing live-event count, bundled-event count, oldest loose event, bundle validation,
retention cutoff, per-lot History counts, and storage growth. Shared configuration defaults to 730
retention days and a maximum of 50 current History entries per lot. A retention change is audited and
applies consistently across workstations. Never discard in-retention action history merely to improve
startup speed.

## Recommended release sequence

| Release | Scope | Exit condition |
|---|---|---|
| `0.4.0-beta.3` | Baseline consolidation | Current fixes committed; real scanner and two-account qualification pass. |
| `0.5.0-beta.1` | Phase 1 | Automatic registration, server UDI assembly, batch review, browser tests. |
| `0.5.0-beta.2` | Phase 2 | Immutable operator snapshots and rich catalog provenance. |
| `0.6.0-beta.1` | Phase 3 | Lot hierarchy, dispositions, quarantine, and FEFO. |
| `0.6.0-beta.2` | Phase 4 | Corrections, receipts, session close, and explicit warnings. |
| `0.7.0-beta.1` | Phase 5 | Split ledgers, publication health, and optional downstream acknowledgment. |
| `0.7.0-rc1` | Phases 6–7 essentials | Browser/a11y qualification, backup verification, performance gates. |

## Cross-phase definition of done

For every release:

- Java 8 compilation and every framework-free Java test pass.
- Frontend production build and browser workflow suite pass.
- `git diff --check` passes and unrelated workspace files remain untouched.
- New event and projection fields are backward compatible with older records.
- User-facing identity is human name plus Windows account; device names remain diagnostic only.
- No ambiguous scan or incomplete audit trail can silently change available inventory.
- Documentation, quick reference, release notes, and qualification evidence match actual behavior.
- Workstation and deployment ZIP checksums are generated and verified before publication.

## Remaining decisions before affected phases

1. Exact Teams/SharePoint document-library path used for the exported files.
2. Who is authorized to create, own, monitor, and transfer ownership of the external Power Automate
   flow; this is an organizational dependency, not a Java-app requirement.
3. Dataverse active-row deactivation behavior and whether inactive rows also need a separate
   Dataverse table or remain file-only.
4. Whether the external flow owner can write an optional acknowledgment to the Teams folder.
5. Closed-period definition and who confirms that pending writes are drained before bundling.
6. Whether serial history must be searchable only in the Java app or also exported on demand.
7. Expected maximum lots per product and transactions per day for qualification data sizing.
