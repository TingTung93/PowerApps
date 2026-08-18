package org.medsupply;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class InventoryLedgerWriterTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("inventory-ledger-");
        List<StockLine> rows = new ArrayList<StockLine>();
        StockLine active = row("00380740000010|LOT-1|20270131", 12, true);
        active.name = "Safety, Syringe"; active.unitPrice = 2.5; active.par = 20;
        StockLine archived = row("00380740000010|LOT-OLD|20250131", 0, false);
        StockLine expired = row("00380740000010|LOT-EXPIRED|20250131", 4, true);
        expired.expirationIso = "2025-01-31";
        rows.add(archived); rows.add(expired); rows.add(active);

        Path output = new InventoryLedgerWriter().write(root, rows);
        check(output.equals(root.resolve(InventoryLedgerWriter.RELATIVE_PATH)), "stable path");
        String csv = new String(Files.readAllBytes(output), StandardCharsets.UTF_8);
        check(csv.startsWith("inventory_key,source_item_key,gtin,lot,expiration_date"), "stable schema");
        check(csv.contains("\"Safety, Syringe\",\"Maker\",\"Supplies\",12,\"AVAILABLE\""), "active row");
        check(!csv.contains("\"LOT-OLD\""), "inactive row excluded from active ledger");
        check(!csv.contains("\"LOT-EXPIRED\""), "expired row excluded from active ledger");
        String inactive = new String(Files.readAllBytes(root.resolve(InventoryLedgerWriter.INACTIVE_RELATIVE_PATH)), StandardCharsets.UTF_8);
        check(inactive.contains("\"LOT-OLD\""), "inactive row retained separately");
        check(inactive.contains("\"LOT-EXPIRED\""), "expired row retained in inactive ledger");
        check(Files.isRegularFile(root.resolve(InventoryLedgerWriter.HISTORY_RELATIVE_PATH)), "history published");
        check(Files.isRegularFile(root.resolve(InventoryLedgerWriter.MANIFEST_RELATIVE_PATH)), "manifest published");
        check(InventoryLedgerWriter.externalKey(active.itemKey).matches("[0-9a-f]{64}"), "alternate key safe");
        long modified = Files.getLastModifiedTime(output).toMillis();
        Thread.sleep(20L);
        new InventoryLedgerWriter().write(root, rows);
        check(modified == Files.getLastModifiedTime(output).toMillis(), "unchanged ledger not rewritten");
        try (java.util.stream.Stream<Path> files = Files.list(root.resolve("exports"))) {
            check(files.noneMatch(path -> path.getFileName().toString().endsWith(".tmp")),
                    "all exports published without temporary files");
        }
        check(Files.isRegularFile(root.resolve(AnalyticsExportWriter.ACTIVITY)), "activity fact published");
        check(Files.isRegularFile(root.resolve(AnalyticsExportWriter.REORDER)), "forecast fact published");
        check(Files.isRegularFile(root.resolve(AnalyticsExportWriter.MANIFEST)), "analytics manifest published");
        check(Files.isRegularFile(root.resolve(AnalyticsExportWriter.FORECAST)), "forecast fact published");
        check(Files.isRegularFile(root.resolve(AnalyticsExportWriter.BACKTEST)), "backtest fact published");
        String manifest = new String(Files.readAllBytes(
                root.resolve(AnalyticsExportWriter.MANIFEST)), StandardCharsets.UTF_8);
        check(manifest.contains("\"complete\":true"), "analytics publication completed");
        check(manifest.contains("\"generationId\""), "analytics generation identified");
        String inventoryManifest = new String(Files.readAllBytes(
                root.resolve(InventoryLedgerWriter.MANIFEST_RELATIVE_PATH)), StandardCharsets.UTF_8);
        check(inventoryManifest.contains("inactiveChecksumSha256"), "inactive file can be verified");
        check(inventoryManifest.contains("historyChecksumSha256"), "history file can be verified");
        System.out.println("InventoryLedgerWriterTest: PASS");
    }

    private static StockLine row(String key, int quantity, boolean active) {
        String[] parts = key.split("\\|", -1);
        StockLine row = new StockLine();
        row.itemKey = key; row.gtin = parts[0]; row.lot = parts[1]; row.expirationIso = "2027-01-31";
        row.quantity = quantity; row.active = active; row.manufacturer = "Maker"; row.category = "Supplies";
        row.lastEventUtc = "2026-08-10T20:00:00Z";
        return row;
    }

    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
