# Dataverse current-inventory synchronization

## Purpose and authority

`exports/active-inventory.csv` is the single regular integration file watched by Power Automate. It is a
replaceable current-state projection. The immutable JSON records under `events/` remain the audit and
rebuild authority; Dataverse is a downstream operational view.

Do not let people, Excel, Power Automate, or Dataverse write back to the CSV. Corrections start in the
Medical Supply application and flow outward through a new audited event.

The Java application has no Dataverse permissions, credentials, connector, or service account. Its
integration responsibility ends when it atomically publishes CSV files into the approved
Teams-synchronized folder. The Dataverse table and Power Automate flow must be created, authorized,
owned, and monitored separately by someone with the required Microsoft 365 permissions. The medical
supply application continues to operate when that downstream integration is absent or unavailable.

## Dataverse table

Create a `Medical Supply Inventory` table with these columns. Publisher prefixes are omitted.

| CSV column | Dataverse type | Required | Notes |
|---|---|---:|---|
| `inventory_key` | Text (64) | Yes | Define as the alternate key; lowercase SHA-256 hex. |
| `source_item_key` | Text (500) | Yes | Human-diagnostic GTIN/lot/expiry key; not the alternate key. |
| `gtin` | Text (32) | Yes | Keep as text to preserve leading zeroes. |
| `lot` | Text (200) | No | Manufacturer lot/batch. |
| `expiration_date` | Date only | No | ISO `yyyy-MM-dd`. |
| `product_name` | Text (300) | No | Current catalog name. |
| `manufacturer` | Text (300) | No | Current catalog manufacturer. |
| `category` | Text (200) | No | Current catalog category. |
| `quantity` | Whole number | Yes | Current on-hand projection. |
| `disposition` | Text (40) | Yes | Active export rows are `AVAILABLE`. |
| `disposition_reason` | Multiline text | No | Reason for the latest lifecycle change. |
| `unit_price` | Currency or decimal | No | Confirm local currency policy before using Currency. |
| `par_level` | Whole number | No | `-1` means no PAR is configured; map it to null if preferred. |
| `last_activity_utc` | Date and time, time-zone independent | Yes | Used to reject stale updates. |
| `last_operator_name` | Text (120) | No | Event-time registered human name. |
| `last_windows_account` | Text (200) | Yes | Durable Windows-account attribution. |

## Flow outline

1. Trigger on modification of `exports/active-inventory.csv` in the OneDrive for Business account
   that owns the synchronized folder. Configure trigger concurrency to `1`.
2. Read `exports/inventory-manifest.json` and continue only when `complete=true`. Retain its active
   checksum and row count for reconciliation. Get the CSV content, parse RFC 4180 CSV (quoted commas
   and escaped quotes must be supported), and validate the exact header before processing rows.
3. For each row, locate/upsert `Medical Supply Inventory` by the `inventory_key` alternate key.
4. Before updating an existing row, compare `last_activity_utc`. Skip the incoming row if it is older
   than the Dataverse value. This prevents a workstation with a partially synchronized event set from
   rolling inventory backward.
5. Deactivate a prior Dataverse row that is absent only after a complete projection has been read and
   its row count/checksum accepted. Never infer deletion from an incomplete observation.
6. Record a synchronization-run row containing trigger file identity, start/end UTC, processed,
   inserted, updated, skipped-stale, failed counts, and the error summary.
7. If authorized, write `exports/power-automate-acknowledgment.json` with `projectionChecksum`,
   `processedUtc`, `flowRunId`, row counts, stale skips, and error summary. This artifact is optional,
   externally owned operational evidence; its absence is not an application error.
8. On any row failure, terminate the run as failed and notify the designated support owner. Repeated
   trigger delivery must be safe; the stable key and timestamp comparison make processing idempotent.

## Operational cautions

- The OneDrive modified-file trigger can run more than once for one logical change. Never make the
  flow depend on exactly-once delivery.
- The flow connection must use the business account that owns the watched folder; shortcuts and
  cross-drive items are not supported reliably by the OneDrive for Business connector.
- Do not parse this CSV using a simple `split(',')`; product fields may contain commas or quotes.
- Keep the file below the connector limit and monitor row count/runtime. For very large inventories,
  replace this batch-file integration with a queue or API-based integration.
- Reconcile Dataverse row count, total active quantity, and newest `last_activity_utc` against the app
  on a scheduled basis. A successful flow run proves Dataverse processing, not clinical accuracy.
