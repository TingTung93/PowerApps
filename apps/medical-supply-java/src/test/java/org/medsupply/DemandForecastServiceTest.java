package org.medsupply;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class DemandForecastServiceTest {
    private static final Instant NOW = Instant.parse("2026-08-12T00:00:00Z");
    private static final SupplyEvents.Identity ID =
            new SupplyEvents.Identity("device", "domain\\user", "transaction");

    public static void main(String[] args) {
        consumptionDrivesForecastButLossDoesNot();
        otherRemovalDoesNotBecomeDemand();
        invalidAndExpiredStockIsNotUsable();
        safetyStockMovesReorderDateEarlier();
        receiptIntervalsArePublished();
        System.out.println("DemandForecastServiceTest: PASS");
    }

    private static void otherRemovalDoesNotBecomeDemand() {
        List<SupplyEvent> events = new ArrayList<SupplyEvent>();
        events.add(SupplyEvents.stockPicked(ID, "2026-08-03T00:00:00Z", "g1", "L", "", 4,
                false, "OTHER"));
        check(compute(events).consumed30 == 0, "other removal is not demand");
    }

    private static void invalidAndExpiredStockIsNotUsable() {
        List<StockLine> stock = new ArrayList<StockLine>();
        stock.add(line("2026-08-11", 10));
        stock.add(line("not-a-date", 10));
        stock.add(line("2026-08-12", 5));
        check(compute(new ArrayList<SupplyEvent>(), stock).usableOnHand == 5,
                "only valid unexpired stock is usable");
    }

    private static void safetyStockMovesReorderDateEarlier() {
        List<SupplyEvent> events = new ArrayList<SupplyEvent>();
        events.add(SupplyEvents.stockPicked(ID, "2026-08-02T00:00:00Z", "g1", "L", "", 90));
        DemandForecast result = compute(events);
        check("2026-08-12".equals(result.suggestedReorderDate),
                "stock below lead plus safety threshold reorders now");
    }

    private static void consumptionDrivesForecastButLossDoesNot() {
        List<SupplyEvent> events = new ArrayList<SupplyEvent>();
        events.add(SupplyEvents.stockPicked(ID, "2026-08-02T00:00:00Z", "g1", "L", "", 30));
        events.add(SupplyEvents.stockPicked(ID, "2026-08-03T00:00:00Z", "g1", "L", "", 4,
                false, "WASTED"));
        DemandForecast result = compute(events);
        check(result.consumed30 == 30, "only picks count as demand");
        check(result.weightedDailyUse > 0, "weighted demand calculated");
        check(result.usableOnHand == 20, "usable stock included");
        check(result.estimatedDepletionDate.length() == 10, "depletion date projected");
    }

    private static void receiptIntervalsArePublished() {
        List<SupplyEvent> events = new ArrayList<SupplyEvent>();
        events.add(SupplyEvents.stockReceived(ID, "2026-07-01T00:00:00Z", "g1", "L", "", "", 10));
        events.add(SupplyEvents.stockReceived(ID, "2026-07-11T00:00:00Z", "g1", "L", "", "", 20));
        events.add(SupplyEvents.stockReceived(ID, "2026-07-31T00:00:00Z", "g1", "L", "", "", 30));
        DemandForecast result = compute(events);
        check(result.averageDaysBetweenReceipts == 15.0, "average interval");
        check(result.medianDaysBetweenReceipts == 15.0, "median interval");
        check(result.averageReceiptQuantity == 20.0, "average receipt quantity");
    }

    private static DemandForecast compute(List<SupplyEvent> events) {
        List<StockLine> stock = new ArrayList<StockLine>();
        stock.add(line("", 20));
        return compute(events, stock);
    }

    private static DemandForecast compute(List<SupplyEvent> events, List<StockLine> stock) {
        CatalogProduct product = new CatalogProduct(); product.gtin = "g1"; product.name = "Gauze";
        Map<String, CatalogProduct> catalog = new LinkedHashMap<String, CatalogProduct>();
        catalog.put(product.gtin, product);
        return DemandForecastService.compute(catalog, stock, events, NOW,
                new ReorderAdvisor.Params(90, 7, 7, 28)).get(0);
    }

    private static StockLine line(String expiration, int quantity) {
        StockLine line = new StockLine(); line.gtin = "g1"; line.itemKey = "g1|L|" + expiration;
        line.quantity = quantity; line.active = true; line.disposition = "AVAILABLE";
        line.expirationIso = expiration;
        return line;
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
