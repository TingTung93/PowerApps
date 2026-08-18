package org.medsupply;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class AdaptiveForecastEngineTest {
    private static final SupplyEvents.Identity ID = new SupplyEvents.Identity("d", "a", "s");
    private static final Instant NOW = Instant.parse("2026-08-13T00:00:00Z");

    public static void main(String[] args) {
        sparseHistoryFallsBack();
        wasteIsExcludedFromTraining();
        sufficientHistoryProducesFiniteInterval();
        historyStartsAtFirstTrustworthyEvent();
        baselineBacktestsUseOnlyTrainingPrefix();
        System.out.println("AdaptiveForecastEngineTest: PASS");
    }

    private static void historyStartsAtFirstTrustworthyEvent() {
        List<SupplyEvent> events = new ArrayList<SupplyEvent>();
        events.add(SupplyEvents.stockPicked(ID, NOW.minusSeconds(4L * 86400L).toString(),
                "g", "L", "", 1));
        AdaptiveForecastEngine.Result result = AdaptiveForecastEngine.select(events, NOW, 90, 28, 0.2);
        check(result.historyDays == 5, "unknown pre-ledger days are not invented as zero demand");
        check(result.fallbackUsed, "short trustworthy history falls back");
    }

    private static void baselineBacktestsUseOnlyTrainingPrefix() {
        List<SupplyEvent> events = new ArrayList<SupplyEvent>();
        Instant start = NOW.minusSeconds(89L * 86400L);
        for (int day = 0; day < 90; day++) {
            int quantity = day < 45 ? 1 : 5;
            events.add(SupplyEvents.stockPicked(ID, start.plusSeconds(day * 86400L).toString(),
                    "g", "L", "", quantity));
        }
        AdaptiveForecastEngine.Result result = AdaptiveForecastEngine.select(events, NOW, 90, 14, 3);
        Double first = null;
        Double last = null;
        for (AdaptiveForecastEngine.BacktestResult fold : result.backtests) {
            if (!"WEIGHTED_BASELINE".equals(fold.model)) continue;
            if (first == null) first = Double.valueOf(fold.predictedDemand);
            last = Double.valueOf(fold.predictedDemand);
        }
        check(first != null && last != null && last.doubleValue() > first.doubleValue(),
                "baseline is recomputed from each training prefix");
    }

    private static void sparseHistoryFallsBack() {
        AdaptiveForecastEngine.Result result = AdaptiveForecastEngine.select(
                new ArrayList<SupplyEvent>(), NOW, 90, 28, 0.5);
        check(result.fallbackUsed, "sparse history uses baseline");
        check("WEIGHTED_BASELINE".equals(result.model), "baseline identified");
    }

    private static void wasteIsExcludedFromTraining() {
        List<SupplyEvent> events = new ArrayList<SupplyEvent>();
        for (int day = 1; day <= 10; day++) events.add(SupplyEvents.stockPicked(ID,
                String.format("2026-08-%02dT00:00:00Z", day), "g", "L", "", 20, false, "WASTED"));
        AdaptiveForecastEngine.Result result = AdaptiveForecastEngine.select(events, NOW, 90, 28, 0);
        check(result.nonZeroDemandDays == 0, "waste excluded from demand series");
    }

    private static void sufficientHistoryProducesFiniteInterval() {
        List<SupplyEvent> events = new ArrayList<SupplyEvent>();
        Instant start = NOW.minusSeconds(89L * 86400L);
        for (int day = 0; day < 90; day += 3) events.add(SupplyEvents.stockPicked(ID,
                start.plusSeconds(day * 86400L).toString(), "g", "L", "", 3));
        AdaptiveForecastEngine.Result result = AdaptiveForecastEngine.select(events, NOW, 90, 28, 1);
        check(Double.isFinite(result.expectedDemand), "expected demand finite");
        check(result.lowerDemand >= 0 && result.upperDemand >= result.expectedDemand,
                "forecast interval ordered");
        check(result.nonZeroDemandDays >= 3, "demand observations counted");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
