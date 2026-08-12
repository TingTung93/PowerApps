# Commercial Tracking 0.3.0-beta.2

Build date: 2026-08-12
Runtime: Java 8 or newer
Deployment: Portable folder; no installer or elevation

## 0.3.0-beta.2 changes

- Reorganizes navigation around daily tasks and moves settings and troubleshooting out of the routine workflow.
- Adds an isolated Practice Workflows center for receiving, releasing, finding packages, reviewing daily work,
  assigning recipients, preparing manifests, creating reports, and handling warnings.
- Provides the scannable synthetic barcode `CTDEMO100001`; practice choices and scans are checked entirely in
  the browser and never write package events, manifests, reports, or shared-folder data.
- Replaces technical labels and scan instructions with plain-language guidance and emphasizes the human operator
  instead of the workstation in routine activity views.
- Updates the embedded end-user guide to match the simplified navigation and practice workflow.

## 0.3.0-beta.1 changes

- Adds required first-time operator registration bound to the authenticated Windows process token.
- Stores readable names and walkthrough completion in a shared, immutable, per-account ledger under
  `configuration/onboarding-users` in the synchronized root.
- Allows multiple Windows users and workstations to onboard without overwriting or invalidating one
  another, and exposes the known-user ledger in application state.
- Adds a skippable three-step walkthrough covering receiving, releasing, exception handling,
  manifests, reports, and diagnostics.
- Blocks operational APIs until the current Windows account has a readable registered name while
  still allowing initial shared-folder setup.
- Adds automated multi-user ledger and identity-binding coverage.

## Purpose

Beta candidate for qualification of the
OneDrive/Teams synchronized immutable-event architecture and scanner workflow.

## Included

- Shared address book with reusable recipient and department autocomplete.
- Optional internal contact information and notes on address book entries.
- Automatic address book updates during single and bulk recipient assignment.
- Address book creation and editing from the recipient reconciliation workspace.
- Modern React/Material UI task workspaces compiled into the JAR.
- Offline Roboto fonts and SVG Material icons.
- Loopback-only Java HTTP service with an ephemeral port.
- Random per-launch API token and request-origin enforcement.
- System-browser launch with Swing `--classic-ui` fallback.
- First-run shared-root validation, harmless write probe, device identity, and
  initial cache rebuild.
- Inbound receiving and verified, explicitly confirmed outbound release.
- Scanner automatic/terminator/manual completion, suffixless burst capture,
  paste capture, edit cancellation, and calibration.
- UPS, USPS, FedEx, DHL, Amazon, application-reference, ANSI MH10 `31Z`, and bounded GS1 parsing.
- Parser confidence, provenance, and confirmation for ambiguous identifiers.
- Immutable JSON event files partitioned by UTC year/month.
- Local pending file followed by `.partial` and finalized event commit.
- WatchService notification plus 15-second reconciliation and safe pending retry.
- Current-session ledger and derived package history.
- Duplicate receive and competing release conflict reporting.
- Recipient assignment and audited package voiding.
- Audited inbound and custody manifest PDF/HTML output, checksums, register,
  exact membership, and reprint.
- Day/week/month/custom receiving and custody report PDF/HTML/CSV output.
- Shared operational settings validation, immutable audit, last-valid fallback,
  and rollback.
- Rebuildable checksummed local event index and redacted diagnostics export.
- Malformed-event diagnostics.
- Packaged `--self-test`.
- Packaged-browser receive, recipient-assignment, and verified-release smoke
  workflow.
- Automated 100,000-event projection performance smoke gate.

## Important limitations

- This RC does not update the production SharePoint `Tracking` list.
- Test workstations need Java 8 and a supported existing Edge/Chrome browser; they do not need Node, npm, React, MUI, or internet access.
- Use only an empty non-production synchronized test folder.
- OneDrive upload completion cannot be proven by ordinary filesystem access; the UI reports locally observed state.
- Cross-workstation updates are eventually consistent.
- Windows username is audit context, not verified Microsoft identity.
- `PKGID-<tracking>` and `PKG|...|<tracking>` application references are supported.
- Carrier APIs and secrets are not included.
- Carrier-specific 2D metadata needs validation against approved redacted scanner captures.
- PDF files are generated locally; HTML remains an accessible print fallback.
- No automated retention or archive maintenance is included.

## Stop-test conditions

Stop testing and retain the affected files if:

- A finalized event disappears or changes content.
- Two clients with the same shared event set derive different package status.
- A scan reports success without creating a finalized JSON event.
- OneDrive creates conflict copies for uniquely named event files.
- The application exposes raw sensitive label data unexpectedly.

## Verification

From the extracted release folder:

```text
java -jar CommercialTracking-RC.jar --self-test
```

Expected result:

```text
CommercialTracking RC self-test: PASS
```
