package org.medsupply;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ReorderAdvisor {
    private ReorderAdvisor() {}

    public static final class Params {
        public final int windowDays;
        public final int leadDays;
        public final int safetyDays;
        public final int coverageDays;

        public Params(int windowDays, int leadDays, int safetyDays, int coverageDays) {
            this.windowDays = windowDays;
            this.leadDays = leadDays;
            this.safetyDays = safetyDays;
            this.coverageDays = coverageDays;
        }
    }

    public static List<ReorderSuggestion> advise(Map<String, CatalogProduct> catalog, List<StockLine> stock,
            List<SupplyEvent> events, Instant now, Params params) {
        List<DemandForecast> forecasts = DemandForecastService.compute(
                catalog, stock, events, now, params);
        Map<String, DemandForecast> forecastByGtin = new HashMap<String, DemandForecast>();
        for (DemandForecast forecast : forecasts) forecastByGtin.put(forecast.gtin, forecast);

        List<ReorderSuggestion> out = new ArrayList<ReorderSuggestion>();
        for (CatalogProduct product : catalog.values()) {
            if (!product.active) continue;
            ReorderSuggestion s = new ReorderSuggestion();
            s.gtin = product.gtin;
            s.name = product.name;
            s.par = product.par;

            DemandForecast forecast = forecastByGtin.get(product.gtin);
            s.onHand = forecast == null ? 0 : forecast.usableOnHand;
            s.avgDailyUsage = forecast == null ? 0.0 : forecast.weightedDailyUse;
            copyForecast(s, forecast);

            if (product.hasPar()) {
                s.parProvided = true;
                s.needsReorder = s.onHand < product.par;
                s.suggestedOrderQty = Math.max(0, product.par - s.onHand);
            } else if (forecast == null || forecast.weightedDailyUse <= 0) {
                s.insufficientHistory = true;
            } else {
                s.reorderPoint = forecast.reorderPoint;
                s.suggestedPar = s.reorderPoint;
                s.needsReorder = s.onHand <= s.reorderPoint;
                s.suggestedOrderQty = forecast.suggestedOrderQuantity;
            }
            s.explanation = explanation(forecast, s);
            s.estimatedCost = s.suggestedOrderQty * product.unitPrice;
            out.add(s);
        }

        Collections.sort(out, new Comparator<ReorderSuggestion>() {
            public int compare(ReorderSuggestion a, ReorderSuggestion b) {
                if (a.needsReorder != b.needsReorder) return a.needsReorder ? -1 : 1;
                return a.gtin.compareTo(b.gtin);
            }
        });
        return out;
    }

    private static void copyForecast(ReorderSuggestion target, DemandForecast source) {
        if (source == null) return;
        target.daysOfSupply = source.daysOfSupply;
        target.estimatedDepletionDate = source.estimatedDepletionDate;
        target.suggestedReorderDate = source.suggestedReorderDate;
        target.averageDaysBetweenReceipts = source.averageDaysBetweenReceipts;
        target.medianDaysBetweenReceipts = source.medianDaysBetweenReceipts;
        target.averageReceiptQuantity = source.averageReceiptQuantity;
        target.confidence = source.confidence;
        target.forecastModel = source.forecastModel;
        target.expectedDemand = source.expectedDemand;
        target.lowerDemandEstimate = source.lowerDemandEstimate;
        target.upperDemandEstimate = source.upperDemandEstimate;
        target.backtestError = source.backtestError;
        target.fallbackUsed = source.fallbackUsed;
        target.fallbackReason = source.fallbackReason;
    }

    private static String explanation(DemandForecast forecast, ReorderSuggestion suggestion) {
        if (forecast == null || forecast.weightedDailyUse <= 0) {
            return suggestion.onHand + " currently usable; more use history is needed.";
        }
        return "About " + Math.round(forecast.expectedDemand) + " expected during the planning period"
                + " (likely " + Math.round(forecast.lowerDemandEstimate) + "–"
                + Math.round(forecast.upperDemandEstimate) + "); " + forecast.usableOnHand
                + " currently usable; order " + suggestion.suggestedOrderQty
                + (forecast.suggestedReorderDate.length() == 0 ? " when needed."
                        : " by " + forecast.suggestedReorderDate + ".");
    }
}
