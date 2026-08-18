package org.medsupply;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class DemandForecastService {
    private DemandForecastService() {}

    public static List<DemandForecast> compute(Map<String, CatalogProduct> catalog,
            List<StockLine> stock, List<SupplyEvent> events, Instant now,
            ReorderAdvisor.Params params) {
        Map<String, List<SupplyEvent>> byProduct = group(events);
        List<DemandForecast> output = new ArrayList<DemandForecast>();
        for (CatalogProduct product : catalog.values()) {
            if (!product.active) continue;
            DemandForecast forecast = forecast(product, stock,
                    byProduct.get(product.gtin), now, params);
            output.add(forecast);
        }
        Collections.sort(output, (left, right) -> left.gtin.compareTo(right.gtin));
        return output;
    }

    private static DemandForecast forecast(CatalogProduct product, List<StockLine> stock,
            List<SupplyEvent> input, Instant now, ReorderAdvisor.Params params) {
        List<SupplyEvent> events = input == null
                ? Collections.<SupplyEvent>emptyList() : input;
        DemandForecast result = new DemandForecast();
        result.gtin = product.gtin;
        result.name = product.name;
        for (StockLine line : stock) {
            if (product.gtin.equals(line.gtin) && StockAvailability.usable(line, now)) {
                result.usableOnHand += Math.max(0, line.quantity);
            }
        }

        List<Instant> receipts = new ArrayList<Instant>();
        int receiptQuantity = 0;
        int consumptionDays = 0;
        int consumedWindow = 0;
        Map<LocalDate, Integer> daily = new HashMap<LocalDate, Integer>();
        for (SupplyEvent event : events) {
            Instant occurred = instant(event.occurredUtc);
            if (occurred == null || occurred.isAfter(now)) continue;
            ActivityClassifier.Kind kind = ActivityClassifier.classify(event);
            int quantity = integer(event.payload(SupplyEvents.K_QUANTITY));
            long age = Duration.between(occurred, now).toDays();
            if (kind == ActivityClassifier.Kind.CONSUMPTION) {
                if (age < 7) result.consumed7 += quantity;
                if (age < 30) result.consumed30 += quantity;
                if (age < 90) result.consumed90 += quantity;
                if (age < params.windowDays) consumedWindow += quantity;
                if (age < params.windowDays) {
                    LocalDate day = occurred.atZone(ZoneOffset.UTC).toLocalDate();
                    daily.put(day, Integer.valueOf(daily.containsKey(day)
                            ? daily.get(day).intValue() + quantity : quantity));
                }
            } else if (kind == ActivityClassifier.Kind.RECEIPT) {
                receipts.add(occurred);
                receiptQuantity += quantity;
            }
        }
        for (Integer amount : daily.values()) if (amount.intValue() > 0) consumptionDays++;
        result.daily7 = result.consumed7 / 7.0;
        result.daily30 = result.consumed30 / 30.0;
        result.daily90 = result.consumed90 / 90.0;
        int olderDays = Math.max(1, params.windowDays - 30);
        double prior = Math.max(0, consumedWindow - result.consumed30)
                / (double) olderDays;
        double windowRate = consumedWindow / (double) Math.max(1, params.windowDays);
        result.weightedDailyUse = result.daily30 * 0.6 + prior * 0.3
                + windowRate * 0.1;
        AdaptiveForecastEngine.Result adaptive = AdaptiveForecastEngine.select(events, now,
                params.windowDays, params.coverageDays, result.weightedDailyUse);
        result.forecastModel = adaptive.model;
        result.modelVersion = adaptive.modelVersion;
        result.policyVersion = adaptive.policyVersion;
        result.historyDays = adaptive.historyDays;
        result.nonZeroDemandDays = adaptive.nonZeroDemandDays;
        result.expectedDemand = adaptive.expectedDemand;
        result.lowerDemandEstimate = adaptive.lowerDemand;
        result.upperDemandEstimate = adaptive.upperDemand;
        result.backtestError = adaptive.backtestError;
        result.forecastBias = adaptive.forecastBias;
        result.fallbackUsed = adaptive.fallbackUsed;
        result.fallbackReason = adaptive.fallbackReason;
        result.backtests.addAll(adaptive.backtests);
        double selectedDailyUse = adaptive.expectedDemand / Math.max(1, params.coverageDays);
        result.weightedDailyUse = selectedDailyUse;
        if (result.weightedDailyUse > 0) {
            result.daysOfSupply = result.usableOnHand / result.weightedDailyUse;
            result.estimatedDepletionDate = date(now, result.daysOfSupply);
            result.reorderPoint = (int) Math.ceil(result.weightedDailyUse
                    * (params.leadDays + params.safetyDays));
            double untilReorder = Math.max(0, result.daysOfSupply
                    - params.leadDays - params.safetyDays);
            result.suggestedReorderDate = date(now, untilReorder);
            int target = (int) Math.ceil(result.upperDemandEstimate);
            result.suggestedOrderQuantity = Math.max(0, target - result.usableOnHand);
        }
        receiptStats(result, receipts, receiptQuantity);
        result.confidence = consumptionDays >= 20 && result.consumed90 > 0 ? "HIGH"
                : consumptionDays >= 5 && result.consumed30 > 0 ? "MEDIUM" : "LOW";
        return result;
    }

    private static void receiptStats(DemandForecast result, List<Instant> receipts, int quantity) {
        if (receipts.isEmpty()) return;
        result.averageReceiptQuantity = quantity / (double) receipts.size();
        if (receipts.size() < 2) return;
        Collections.sort(receipts);
        List<Long> intervals = new ArrayList<Long>();
        long total = 0;
        for (int index = 1; index < receipts.size(); index++) {
            long days = Duration.between(receipts.get(index - 1), receipts.get(index)).toDays();
            intervals.add(Long.valueOf(days)); total += days;
        }
        Collections.sort(intervals);
        result.averageDaysBetweenReceipts = total / (double) intervals.size();
        int middle = intervals.size() / 2;
        result.medianDaysBetweenReceipts = intervals.size() % 2 == 1
                ? intervals.get(middle).doubleValue()
                : (intervals.get(middle - 1).doubleValue()
                        + intervals.get(middle).doubleValue()) / 2.0;
    }

    private static Map<String, List<SupplyEvent>> group(List<SupplyEvent> events) {
        Map<String, List<SupplyEvent>> grouped = new LinkedHashMap<String, List<SupplyEvent>>();
        for (SupplyEvent event : events) {
            String gtin = event.payload(SupplyEvents.K_GTIN);
            if (gtin.length() == 0) continue;
            List<SupplyEvent> product = grouped.get(gtin);
            if (product == null) {
                product = new ArrayList<SupplyEvent>();
                grouped.put(gtin, product);
            }
            product.add(event);
        }
        return grouped;
    }

    private static String date(Instant now, double days) {
        long rounded = Math.max(0, (long) Math.floor(days));
        return now.atZone(ZoneOffset.UTC).toLocalDate().plusDays(rounded).toString();
    }

    private static Instant instant(String value) {
        try { return Instant.parse(value); } catch (RuntimeException ex) { return null; }
    }

    private static int integer(String value) {
        try { return Math.max(0, Integer.parseInt(value)); }
        catch (RuntimeException ex) { return 0; }
    }
}
