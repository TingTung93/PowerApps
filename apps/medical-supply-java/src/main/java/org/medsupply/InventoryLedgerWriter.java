package org.medsupply;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Atomically publishes bounded, read-only lot and history projections. */
public final class InventoryLedgerWriter {
    public static final String RELATIVE_PATH = "exports/active-inventory.csv";
    public static final String INACTIVE_RELATIVE_PATH = "exports/inactive-inventory.csv";
    public static final String HISTORY_RELATIVE_PATH = "exports/history-ledger.csv";
    public static final String MANIFEST_RELATIVE_PATH = "exports/inventory-manifest.json";

    public static final class Publication {
        public Path active;
        public Path inactive;
        public Path history;
        public Path manifest;
        public int activeRows;
        public int inactiveRows;
        public int historyRows;
        public String checksum = "";
        public String maximumEventUtc = "";
        public AnalyticsExportWriter.Result analytics;
    }

    /** Backward-compatible test/helper entry point. */
    public Path write(Path sharedRoot, List<StockLine> stock) throws IOException {
        return write(sharedRoot, stock, Collections.<SupplyEvent>emptyList(), 730, 50, true).active;
    }

    public Publication write(Path sharedRoot, List<StockLine> stock, List<SupplyEvent> events,
            int retentionDays, int entriesPerLot, boolean complete) throws IOException {
        return write(sharedRoot, stock, events, retentionDays, entriesPerLot, complete,
                new ReorderAdvisor.Params(90, 7, 7, 28));
    }

    public Publication write(Path sharedRoot, List<StockLine> stock, List<SupplyEvent> events,
            int retentionDays, int entriesPerLot, boolean complete,
            ReorderAdvisor.Params forecastParams) throws IOException {
        Path directory = sharedRoot.resolve("exports");
        Files.createDirectories(directory);
        Publication result = new Publication();
        result.active = directory.resolve("active-inventory.csv");
        result.inactive = directory.resolve("inactive-inventory.csv");
        result.history = directory.resolve("history-ledger.csv");
        result.manifest = directory.resolve("inventory-manifest.json");

        List<StockLine> rows = new ArrayList<StockLine>(stock);
        Collections.sort(rows, Comparator.comparing((StockLine row) -> externalKey(row.itemKey)));
        String header = "inventory_key,source_item_key,gtin,lot,expiration_date,product_name,manufacturer,category,quantity,disposition,disposition_reason,unit_price,par_level,last_activity_utc,last_operator_name,last_windows_account\r\n";
        StringBuilder active = new StringBuilder(header);
        StringBuilder inactive = new StringBuilder(header);
        for (StockLine row : rows) {
            String csv = stockRow(row);
            if (StockAvailability.usable(row, Instant.now())) {
                active.append(csv); result.activeRows++;
            } else { inactive.append(csv); result.inactiveRows++; }
        }

        StringBuilder history = new StringBuilder("event_id,inventory_key,source_item_key,event_type,quantity_change,resulting_balance,disposition,reason,event_utc,operator_name,windows_account,serial,supersedes_event_id\r\n");
        Map<String, List<HistoryRow>> byLot = history(events, retentionDays);
        for (List<HistoryRow> lotRows : byLot.values()) {
            int from = Math.max(0, lotRows.size() - Math.max(1, Math.min(50, entriesPerLot)));
            for (int index = from; index < lotRows.size(); index++) {
                history.append(lotRows.get(index).csv()); result.historyRows++;
            }
        }

        byte[] activeBytes = active.toString().getBytes(StandardCharsets.UTF_8);
        byte[] inactiveBytes = inactive.toString().getBytes(StandardCharsets.UTF_8);
        byte[] historyBytes = history.toString().getBytes(StandardCharsets.UTF_8);
        result.checksum = sha256(activeBytes);
        for (SupplyEvent event : events)
            if (event.occurredUtc.compareTo(result.maximumEventUtc) > 0) result.maximumEventUtc = event.occurredUtc;
        String generation = UUID.randomUUID().toString();
        Map<String, Object> incomplete = new LinkedHashMap<String, Object>();
        incomplete.put("schemaVersion", Integer.valueOf(2));
        incomplete.put("generationId", generation);
        incomplete.put("complete", Boolean.FALSE);
        incomplete.put("publishedUtc", Instant.now().toString());
        publish(result.manifest,
                (Json.write(incomplete) + "\n").getBytes(StandardCharsets.UTF_8));
        publish(result.active, activeBytes);
        publish(result.inactive, inactiveBytes);
        publish(result.history, historyBytes);

        Projection projection = Projection.replay(events);
        result.analytics = new AnalyticsExportWriter().write(
                sharedRoot, projection, events, Instant.now(), forecastParams,
                retentionDays, entriesPerLot);

        Map<String, Object> manifest = new LinkedHashMap<String, Object>();
        manifest.put("schemaVersion", Integer.valueOf(2));
        manifest.put("generationId", generation);
        manifest.put("complete", Boolean.valueOf(complete));
        manifest.put("publishedUtc", Instant.now().toString());
        manifest.put("activeRows", Integer.valueOf(result.activeRows));
        manifest.put("inactiveRows", Integer.valueOf(result.inactiveRows));
        manifest.put("historyRows", Integer.valueOf(result.historyRows));
        manifest.put("activeChecksumSha256", result.checksum);
        manifest.put("inactiveChecksumSha256", sha256(inactiveBytes));
        manifest.put("historyChecksumSha256", sha256(historyBytes));
        manifest.put("maximumSourceEventUtc", result.maximumEventUtc);
        manifest.put("historyRetentionDays", Integer.valueOf(retentionDays));
        manifest.put("historyEntriesPerLot", Integer.valueOf(Math.max(1, Math.min(50, entriesPerLot))));
        manifest.put("analyticsChecksumsSha256", result.analytics.checksums);
        manifest.put("productRows", Integer.valueOf(result.analytics.products));
        manifest.put("lotRows", Integer.valueOf(result.analytics.lots));
        manifest.put("activityRows", Integer.valueOf(result.analytics.activities));
        manifest.put("snapshotRows", Integer.valueOf(result.analytics.snapshotRows));
            manifest.put("reorderRecommendationRows",
                    Integer.valueOf(result.analytics.recommendations));
            manifest.put("forecastRows", Integer.valueOf(result.analytics.forecasts));
            manifest.put("forecastBacktestRows", Integer.valueOf(result.analytics.backtests));
            manifest.put("modelPackageVersion", AdaptiveForecastEngine.PACKAGE_VERSION);
            manifest.put("forecastPolicyVersion", AdaptiveForecastEngine.POLICY_VERSION);
        publish(result.manifest, (Json.write(manifest) + "\n").getBytes(StandardCharsets.UTF_8));
        return result;
    }

    private static String stockRow(StockLine row) {
        return field(externalKey(row.itemKey)) + ',' + field(row.itemKey) + ',' + field(row.gtin) + ','
                + field(row.lot) + ',' + field(row.expirationIso) + ',' + field(row.name) + ','
                + field(row.manufacturer) + ',' + field(row.category) + ',' + row.quantity + ','
                + field(row.disposition) + ',' + field(row.dispositionReason) + ','
                + Double.toString(row.unitPrice) + ',' + row.par + ',' + field(row.lastEventUtc) + ','
                + field(row.lastActorDisplayName) + ',' + field(row.lastActorWindowsAccount) + "\r\n";
    }

    private static Map<String, List<HistoryRow>> history(List<SupplyEvent> input, int retentionDays) {
        List<SupplyEvent> events = new ArrayList<SupplyEvent>(input);
        Collections.sort(events, Comparator.comparing((SupplyEvent e) -> e.occurredUtc)
                .thenComparing(e -> e.eventId));
        Instant cutoff = Instant.now().minus(Math.max(1, retentionDays), ChronoUnit.DAYS);
        Map<String, Integer> balances = new LinkedHashMap<String, Integer>();
        Map<String, List<HistoryRow>> rows = new LinkedHashMap<String, List<HistoryRow>>();
        for (SupplyEvent event : events) {
            String key = event.payload(SupplyEvents.K_ITEM_KEY);
            if (key.length() == 0) continue;
            int before = balances.containsKey(key) ? balances.get(key).intValue() : 0;
            int after = InventoryBalanceReducer.after(event, before);
            String change = "";
            int quantity = InventoryBalanceReducer.quantity(event.payload(SupplyEvents.K_QUANTITY));
            if (SupplyEvents.STOCK_RECEIVED.equals(event.eventType)) change = "+" + quantity;
            else if (SupplyEvents.STOCK_PICKED.equals(event.eventType)) change = "-" + quantity;
            else if (SupplyEvents.STOCK_ADJUSTED.equals(event.eventType)
                    || SupplyEvents.STOCK_CORRECTED.equals(event.eventType)) change = "=" + quantity;
            else if (SupplyEvents.STOCK_VOIDED.equals(event.eventType)) change = "-" + before;
            balances.put(key, Integer.valueOf(after));
            try { if (Instant.parse(event.occurredUtc).isBefore(cutoff)) continue; }
            catch (Exception ignored) { }
            List<HistoryRow> lot = rows.get(key);
            if (lot == null) { lot = new ArrayList<HistoryRow>(); rows.put(key, lot); }
            lot.add(new HistoryRow(event, key, change, after));
        }
        return rows;
    }

    private static final class HistoryRow {
        final SupplyEvent event; final String key; final String change; final int balance;
        HistoryRow(SupplyEvent e, String k, String c, int b) { event = e; key = k; change = c; balance = b; }
        String csv() {
            String account = event.actorWindowsAccount.length() == 0 ? event.actor : event.actorWindowsAccount;
            return field(event.eventId) + ',' + field(externalKey(key)) + ',' + field(key) + ','
                    + field(event.eventType) + ',' + field(change) + ',' + balance + ','
                    + field(event.payload(SupplyEvents.K_DISPOSITION)) + ','
                    + field(event.payload(SupplyEvents.K_REASON)) + ',' + field(event.occurredUtc) + ','
                    + field(event.actorDisplayName) + ',' + field(account) + ','
                    + field(event.payload(SupplyEvents.K_SERIAL)) + ','
                    + field(event.payload(SupplyEvents.K_SUPERSEDES_EVENT_ID)) + "\r\n";
        }
    }

    private static void publish(Path target, byte[] content) throws IOException {
        if (Files.isRegularFile(target) && Arrays.equals(Files.readAllBytes(target), content)) return;
        Path temporary = target.resolveSibling(target.getFileName() + "." + UUID.randomUUID() + ".tmp");
        Files.write(temporary, content);
        try {
            try { Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException ex) { Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temporary); }
    }

    static String externalKey(String itemKey) { return sha256((itemKey == null ? "" : itemKey).getBytes(StandardCharsets.UTF_8)); }

    static String sha256(byte[] value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value);
            StringBuilder output = new StringBuilder();
            for (byte part : digest) output.append(String.format("%02x", part & 0xff));
            return output.toString();
        } catch (Exception ex) { throw new IllegalStateException(ex); }
    }

    private static int parseInt(String value, int fallback) {
        try { return Integer.parseInt(value); } catch (Exception ex) { return fallback; }
    }

    private static String field(String value) {
        String safe = value == null ? "" : value;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }
}
