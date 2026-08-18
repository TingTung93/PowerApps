package org.medsupply;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Publishes analytics tables without coupling the domain model to a Microsoft connector. */
public final class AnalyticsExportWriter {
    public static final String PRODUCTS = "exports/dim-products.csv";
    public static final String LOTS = "exports/dim-lots.csv";
    public static final String ACTIVITY = "exports/fact-inventory-activity.csv";
    public static final String SNAPSHOT = "exports/snapshot-current-inventory.csv";
    public static final String REORDER = "exports/fact-reorder-recommendations.csv";
    public static final String FORECAST = "exports/fact-demand-forecast.csv";
    public static final String BACKTEST = "exports/fact-forecast-backtest.csv";
    public static final String MANIFEST = "exports/analytics-manifest.json";
    private static final String PRODUCT_HEADER = "product_key,gtin,product_name,manufacturer,"
            + "category,source,unit_price,par_level,active,definition_event_id,"
            + "approved_windows_account\r\n";
    private static final String LOT_HEADER = "inventory_key,product_key,source_item_key,gtin,lot,"
            + "expiration_date,quantity,active,disposition,last_activity_utc\r\n";
    private static final String ACTIVITY_HEADER = "event_id,transaction_id,inventory_key,"
            + "product_key,gtin,lot,expiration_date,event_type,activity_class,quantity_change,"
            + "resulting_balance,event_utc,operator_name,windows_account,reason,disposition\r\n";
    private static final String SNAPSHOT_HEADER = "snapshot_utc,inventory_key,product_key,gtin,lot,"
            + "expiration_date,quantity,disposition,last_activity_utc,operator_name,"
            + "windows_account\r\n";
    private static final String REORDER_HEADER = "product_key,gtin,product_name,usable_on_hand,"
            + "consumed_7_days,consumed_30_days,consumed_90_days,daily_use_7,daily_use_30,"
            + "daily_use_90,weighted_daily_use,days_of_supply,estimated_depletion_date,"
            + "reorder_point,suggested_reorder_date,suggested_order_quantity,"
            + "average_days_between_receipts,median_days_between_receipts,"
            + "average_receipt_quantity,confidence\r\n";
    private static final String FORECAST_HEADER = "product_key,gtin,forecast_model,model_version,"
            + "policy_version,history_days,nonzero_demand_days,forecast_horizon_days,expected_demand,"
            + "lower_demand_estimate,upper_demand_estimate,backtest_error,forecast_bias,confidence,"
            + "fallback_used,fallback_reason\r\n";

    public static final class Result {
        public int products;
        public int lots;
        public int activities;
        public int snapshotRows;
        public int recommendations;
        public int forecasts;
        public int backtests;
        public final Map<String, String> checksums = new LinkedHashMap<String, String>();
    }

    public Result write(Path sharedRoot, Projection projection, List<SupplyEvent> input,
            Instant now, ReorderAdvisor.Params params, int retentionDays,
            int entriesPerLot) throws IOException {
        Path exports = sharedRoot.resolve("exports");
        Files.createDirectories(exports);
        List<SupplyEvent> events = sorted(input);
        Result result = new Result();

        byte[] products = products(projection.catalog(), result);
        byte[] lots = lots(projection.stock(), result);
        List<SupplyEvent> retainedActivity = retained(events, now, retentionDays, entriesPerLot);
        byte[] activity = activity(events, retainedActivity, result);
        byte[] snapshot = snapshot(projection.stock(), now, result);
        List<DemandForecast> forecasts = DemandForecastService.compute(
                projection.catalog(), projection.stock(), events, now, params);
        byte[] reorder = reorder(forecasts, result);
        byte[] forecast = forecast(forecasts, params.coverageDays, result);
        byte[] backtest = backtest(forecasts, result);

        String generation = UUID.randomUUID().toString();
        publishManifest(sharedRoot, now, events.size(), result, generation, false);
        publish(sharedRoot.resolve(PRODUCTS), products);
        publish(sharedRoot.resolve(LOTS), lots);
        publish(sharedRoot.resolve(ACTIVITY), activity);
        publish(sharedRoot.resolve(SNAPSHOT), snapshot);
        publish(sharedRoot.resolve(REORDER), reorder);
        publish(sharedRoot.resolve(FORECAST), forecast);
        publish(sharedRoot.resolve(BACKTEST), backtest);
        result.checksums.put(PRODUCTS, InventoryLedgerWriter.sha256(products));
        result.checksums.put(LOTS, InventoryLedgerWriter.sha256(lots));
        result.checksums.put(ACTIVITY, InventoryLedgerWriter.sha256(activity));
        result.checksums.put(SNAPSHOT, InventoryLedgerWriter.sha256(snapshot));
        result.checksums.put(REORDER, InventoryLedgerWriter.sha256(reorder));
        result.checksums.put(FORECAST, InventoryLedgerWriter.sha256(forecast));
        result.checksums.put(BACKTEST, InventoryLedgerWriter.sha256(backtest));
        publishManifest(sharedRoot, now, events.size(), result, generation, true);
        return result;
    }

    private static void publishManifest(Path sharedRoot, Instant now, int eventCount,
            Result result, String generation, boolean complete) throws IOException {
        Map<String, Object> manifest = new LinkedHashMap<String, Object>();
        manifest.put("schemaVersion", Integer.valueOf(1));
        manifest.put("generationId", generation);
        manifest.put("complete", Boolean.valueOf(complete));
        manifest.put("publishedUtc", now.toString());
        manifest.put("sourceEventCount", Integer.valueOf(eventCount));
        manifest.put("productRows", Integer.valueOf(result.products));
        manifest.put("lotRows", Integer.valueOf(result.lots));
        manifest.put("activityRows", Integer.valueOf(result.activities));
        manifest.put("snapshotRows", Integer.valueOf(result.snapshotRows));
        manifest.put("reorderRows", Integer.valueOf(result.recommendations));
        manifest.put("forecastRows", Integer.valueOf(result.forecasts));
        manifest.put("backtestRows", Integer.valueOf(result.backtests));
        manifest.put("modelPackageVersion", AdaptiveForecastEngine.PACKAGE_VERSION);
        manifest.put("forecastPolicyVersion", AdaptiveForecastEngine.POLICY_VERSION);
        manifest.put("checksumsSha256", result.checksums);
        publish(sharedRoot.resolve(MANIFEST),
                (Json.write(manifest) + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] products(Map<String, CatalogProduct> catalog, Result result) {
        StringBuilder csv = new StringBuilder(PRODUCT_HEADER);
        List<CatalogProduct> rows = new ArrayList<CatalogProduct>(catalog.values());
        Collections.sort(rows, Comparator.comparing(product -> product.gtin));
        for (CatalogProduct row : rows) {
            csv.append(field(key(row.gtin))).append(',').append(field(row.gtin)).append(',')
                    .append(field(row.name)).append(',').append(field(row.manufacturer)).append(',')
                    .append(field(row.category)).append(',').append(field(row.source)).append(',')
                    .append(row.unitPrice).append(',').append(row.par).append(',')
                    .append(row.active).append(',').append(field(row.definitionEventId)).append(',')
                    .append(field(row.approvedByWindowsAccount)).append("\r\n");
            result.products++;
        }
        return bytes(csv);
    }

    private static byte[] lots(List<StockLine> input, Result result) {
        StringBuilder csv = new StringBuilder(LOT_HEADER);
        List<StockLine> rows = new ArrayList<StockLine>(input);
        Collections.sort(rows, Comparator.comparing(line -> line.itemKey));
        for (StockLine row : rows) {
            csv.append(field(key(row.itemKey))).append(',').append(field(key(row.gtin))).append(',')
                    .append(field(row.itemKey)).append(',').append(field(row.gtin)).append(',')
                    .append(field(row.lot)).append(',').append(field(row.expirationIso)).append(',')
                    .append(row.quantity).append(',').append(row.active).append(',')
                    .append(field(row.disposition)).append(',').append(field(row.lastEventUtc))
                    .append("\r\n");
            result.lots++;
        }
        return bytes(csv);
    }

    private static byte[] activity(List<SupplyEvent> events, List<SupplyEvent> retained,
            Result result) {
        StringBuilder csv = new StringBuilder(ACTIVITY_HEADER);
        Map<String, Integer> balances = new LinkedHashMap<String, Integer>();
        Set<String> retainedIds = new HashSet<String>();
        for (SupplyEvent event : retained) retainedIds.add(event.eventId);
        for (SupplyEvent event : events) {
            String item = event.payload(SupplyEvents.K_ITEM_KEY);
            String gtin = event.payload(SupplyEvents.K_GTIN);
            if (item.length() == 0 || gtin.length() == 0) continue;
            int before = balances.containsKey(item) ? balances.get(item).intValue() : 0;
            ActivityClassifier.Kind kind = ActivityClassifier.classify(event);
            int after = InventoryBalanceReducer.after(event, before);
            balances.put(item, Integer.valueOf(after));
            if (kind == ActivityClassifier.Kind.OTHER || !retainedIds.contains(event.eventId)) continue;
            int change = after - before;
            String account = event.actorWindowsAccount.length() == 0
                    ? event.actor : event.actorWindowsAccount;
            csv.append(field(event.eventId)).append(',').append(field(event.sessionId)).append(',')
                    .append(field(key(item))).append(',').append(field(key(gtin))).append(',')
                    .append(field(gtin)).append(',').append(field(event.payload(SupplyEvents.K_LOT)))
                    .append(',').append(field(event.payload(SupplyEvents.K_EXPIRATION))).append(',')
                    .append(field(event.eventType)).append(',').append(field(kind.name())).append(',')
                    .append(change).append(',').append(after).append(',').append(field(event.occurredUtc))
                    .append(',').append(field(event.actorDisplayName)).append(',').append(field(account))
                    .append(',').append(field(event.payload(SupplyEvents.K_REASON))).append(',')
                    .append(field(event.payload(SupplyEvents.K_DISPOSITION))).append("\r\n");
            result.activities++;
        }
        return bytes(csv);
    }

    private static byte[] snapshot(List<StockLine> rows, Instant now, Result result) {
        StringBuilder csv = new StringBuilder(SNAPSHOT_HEADER);
        for (StockLine row : rows) {
            if (!StockAvailability.usable(row, now)) continue;
            csv.append(field(now.toString())).append(',').append(field(key(row.itemKey))).append(',')
                    .append(field(key(row.gtin))).append(',').append(field(row.gtin)).append(',')
                    .append(field(row.lot)).append(',').append(field(row.expirationIso)).append(',')
                    .append(row.quantity).append(',').append(field(row.disposition)).append(',')
                    .append(field(row.lastEventUtc)).append(',').append(field(row.lastActorDisplayName))
                    .append(',').append(field(row.lastActorWindowsAccount)).append("\r\n");
            result.snapshotRows++;
        }
        return bytes(csv);
    }

    private static byte[] reorder(List<DemandForecast> rows, Result result) {
        StringBuilder csv = new StringBuilder(REORDER_HEADER);
        for (DemandForecast row : rows) {
            csv.append(field(key(row.gtin))).append(',').append(field(row.gtin)).append(',')
                    .append(field(row.name)).append(',').append(row.usableOnHand).append(',')
                    .append(row.consumed7).append(',').append(row.consumed30).append(',')
                    .append(row.consumed90).append(',').append(number(row.daily7)).append(',')
                    .append(number(row.daily30)).append(',').append(number(row.daily90)).append(',')
                    .append(number(row.weightedDailyUse)).append(',').append(number(row.daysOfSupply))
                    .append(',').append(field(row.estimatedDepletionDate)).append(',')
                    .append(row.reorderPoint).append(',').append(field(row.suggestedReorderDate))
                    .append(',').append(row.suggestedOrderQuantity).append(',')
                    .append(number(row.averageDaysBetweenReceipts)).append(',')
                    .append(number(row.medianDaysBetweenReceipts)).append(',')
                    .append(number(row.averageReceiptQuantity)).append(',')
                    .append(field(row.confidence)).append("\r\n");
            result.recommendations++;
        }
        return bytes(csv);
    }

    private static byte[] forecast(List<DemandForecast> rows, int horizon, Result result) {
        StringBuilder csv = new StringBuilder(FORECAST_HEADER);
        for (DemandForecast row : rows) {
            csv.append(field(key(row.gtin))).append(',').append(field(row.gtin)).append(',')
                    .append(field(row.forecastModel)).append(',').append(field(row.modelVersion)).append(',')
                    .append(field(row.policyVersion)).append(',').append(row.historyDays).append(',')
                    .append(row.nonZeroDemandDays).append(',').append(horizon).append(',')
                    .append(number(row.expectedDemand)).append(',')
                    .append(number(row.lowerDemandEstimate)).append(',')
                    .append(number(row.upperDemandEstimate)).append(',')
                    .append(number(row.backtestError)).append(',').append(number(row.forecastBias)).append(',')
                    .append(field(row.confidence)).append(',').append(row.fallbackUsed).append(',')
                    .append(field(row.fallbackReason)).append("\r\n");
            result.forecasts++;
        }
        return bytes(csv);
    }

    private static byte[] backtest(List<DemandForecast> rows, Result result) {
        StringBuilder csv = new StringBuilder(
                "product_key,gtin,candidate_model,model_version,training_cutoff,training_days,"
                + "forecast_horizon_days,predicted_demand,actual_demand,absolute_error,forecast_bias\r\n");
        for (DemandForecast row : rows) {
            for (AdaptiveForecastEngine.BacktestResult fold : row.backtests) {
                csv.append(field(key(row.gtin))).append(',').append(field(row.gtin)).append(',')
                        .append(field(fold.model)).append(',').append(field(row.modelVersion)).append(',')
                        .append(field(fold.trainingCutoff)).append(',').append(fold.trainingDays).append(',')
                        .append(fold.horizonDays).append(',').append(number(fold.predictedDemand)).append(',')
                        .append(number(fold.actualDemand)).append(',').append(number(fold.absoluteError))
                        .append(',').append(number(fold.bias)).append("\r\n");
                result.backtests++;
            }
        }
        return bytes(csv);
    }

    private static List<SupplyEvent> sorted(List<SupplyEvent> input) {
        List<SupplyEvent> events = new ArrayList<SupplyEvent>(input);
        Collections.sort(events, Comparator.comparing((SupplyEvent event) -> event.occurredUtc)
                .thenComparing(event -> event.recordedUtc).thenComparing(event -> event.eventId));
        return events;
    }

    private static List<SupplyEvent> retained(List<SupplyEvent> events, Instant now,
            int retentionDays, int entriesPerLot) {
        Instant cutoff = now.minusSeconds(Math.max(1, retentionDays) * 86400L);
        int limit = Math.max(1, Math.min(50, entriesPerLot));
        Map<String, List<SupplyEvent>> byItem = new LinkedHashMap<String, List<SupplyEvent>>();
        for (SupplyEvent event : events) {
            try {
                if (Instant.parse(event.occurredUtc).isBefore(cutoff)) continue;
            } catch (RuntimeException ex) {
                continue;
            }
            String item = event.payload(SupplyEvents.K_ITEM_KEY);
            if (item.length() == 0) continue;
            List<SupplyEvent> rows = byItem.get(item);
            if (rows == null) {
                rows = new ArrayList<SupplyEvent>();
                byItem.put(item, rows);
            }
            rows.add(event);
        }
        List<SupplyEvent> output = new ArrayList<SupplyEvent>();
        for (List<SupplyEvent> rows : byItem.values()) {
            int first = Math.max(0, rows.size() - limit);
            output.addAll(rows.subList(first, rows.size()));
        }
        return sorted(output);
    }

    private static void publish(Path target, byte[] content) throws IOException {
        Path temporary = target.resolveSibling(target.getFileName() + "." + UUID.randomUUID() + ".tmp");
        Files.write(temporary, content);
        try {
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally { Files.deleteIfExists(temporary); }
    }

    private static String key(String value) {
        return InventoryLedgerWriter.externalKey(value == null ? "" : value);
    }

    private static String number(double value) {
        if (Double.isInfinite(value) || Double.isNaN(value)) return "";
        return Double.toString(value);
    }

    private static String field(String value) {
        String safe = value == null ? "" : value;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    private static byte[] bytes(StringBuilder value) {
        return value.toString().getBytes(StandardCharsets.UTF_8);
    }
}
