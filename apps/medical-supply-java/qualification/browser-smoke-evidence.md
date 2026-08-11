# Browser Smoke Evidence

| Step | Expected | Result | Notes |
|------|----------|--------|-------|
| Launch JAR | Prints `Medical Supply UI: http://127.0.0.1:<port>`, browser opens | | |
| Set folder | Dashboard renders, no errors | | |
| OS identity | Settings shows signed-in Windows user and it cannot be edited | | |
| Scan known GTIN | Metadata review appears; cursor advances to quantity; item is received | | |
| Scan unknown GTIN | Inline registration details appear (GUDID prefill when online) | | |
| Two-scan receive | Primary GTIN plus production-data scan resolves lot/expiration | | |
| Negative guard | Picking more than on-hand is rejected and quantity is unchanged | | |
| Zero auto-archive | Picking the final unit archives the lot | | |
| Archive/restore | Archived lot is searchable and restore creates a history entry | | |
| Automatic GUDID | Unknown exact GTIN is server-verified, registered once, and batch posting continues | | |
| Stacked UDI | Primary/production and production/primary scans resolve to one lot; cancel and timeout do not cross-pair | | |
| Disposition/FEFO | Non-Available lot cannot issue; earlier eligible lot is recommended without substitution | | |
| Correction | Superseding event links to original; original event file remains unchanged | | |
| Integration | Active/inactive/history files and complete manifest agree; optional acknowledgment is clearly external | | |
| Identity snapshot | History retains event-time human name and Windows account after later onboarding-name change | | |
| Accessibility | Keyboard-only dialogs, visible focus, status announcements, 200% zoom, and 100/125/150% scaling | | |
| Catalog controls | Edit and retire actions work without browser prompts | | |
| Filters | Manufacturer and category filters narrow Inventory | | |
| Distro management | Valid addresses save and replay on another refresh | | |
| Incomplete trail | Corrupt test event shows persistent warning and blocks report | | |
| Pending recovery | Buffered event retries and pending count returns to zero | | |
| Expiry coloring | ≤7d red, ≤30d amber | | |
| Export report | HTML/CSV/PDF written under `reports/` | | |
| Print labels | QR labels render and print | | |
| `--classic-ui` | Swing window works offline | | |

Java version: ______  Date: ______  Tester: ______

Facility / workstation: ____________________  RC artifact SHA-256: ______________________________

Tester signature: __________________________________  Date: __________
# Medical Supply 0.3.0-beta.1 browser qualification

Record workstation model, scanner model/configuration, browser/version, display scaling, operator,
date, and pass/fail evidence for each item below before promoting this beta.

- Rapid Receive posts a registered combined GS1 label once and returns focus to the scan field.
- Review Receive holds a registered label for confirmation and posts the entered quantity once.
- Split-label mode captures the primary barcode first, then lot/expiration, without either scan
  entering the quantity field.
- Unknown-product registration completes inline and the resulting receipt is posted once.
- Success and failure messages remain visible; their sounds are distinguishable when sound is on.
- Recent Receipts displays the correct product, lot, quantity, and order for the current session.
- Pick / Issue resolves a stored product barcode and an `MSITEM:` paper-ledger QR to the exact lot,
  rejects quantities above on-hand, and restores focus after a successful issue.
- Batch release combines duplicate scans, displays unit and line totals, preserves the queue through
  inline registration, and requires confirmation before Clear All.
- Navigation remains usable at 125%, 150%, and 200% browser zoom on the deployment workstation.
- Inventory, batch, management, archive, and count tables remain reachable without hidden actions.
- Existing report export, audit-trail blocking, archive/restore, settings, and diagnostics smoke tests pass.
