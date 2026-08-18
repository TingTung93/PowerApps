package org.medsupply;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Small, explainable model selector for steady and intermittent medical-supply demand. */
public final class AdaptiveForecastEngine {
    public static final String PACKAGE_VERSION = "1";
    public static final String POLICY_VERSION = "1";
    private static final int MIN_HISTORY_DAYS = 30;
    private static final int MIN_DEMAND_DAYS = 3;
    private static final double REQUIRED_IMPROVEMENT = 0.05;
    private static final double UNDERFORECAST_PENALTY = 1.25;

    private AdaptiveForecastEngine() {}

    public static Result select(List<SupplyEvent> events, Instant now, int historyDays,
            int horizonDays, double baselineDailyRate) {
        Series series = series(events, now, historyDays);
        Result fallback = result("WEIGHTED_BASELINE", baselineDailyRate, series, horizonDays);
        fallback.fallbackUsed = true;
        if (series.values.length < MIN_HISTORY_DAYS) {
            fallback.fallbackReason = "Less than 30 days of usable history.";
            return fallback;
        }
        if (series.nonZeroDays < MIN_DEMAND_DAYS) {
            fallback.fallbackReason = "Fewer than 3 days of recorded use.";
            return fallback;
        }
        List<Model> models = Arrays.<Model>asList(new BaselineModel(),
                new SesModel(), new CrostonModel(false), new CrostonModel(true));
        Score best = null;
        Score baseline = null;
        for (Model model : models) {
            Score score = backtest(model, series, horizonDays);
            if (score == null) continue;
            fallback.backtests.addAll(score.folds);
            if ("WEIGHTED_BASELINE".equals(model.id())) baseline = score;
            if (best == null || score.error < best.error) best = score;
        }
        if (best == null || baseline == null
                || best.error > baseline.error * (1.0 - REQUIRED_IMPROVEMENT)) {
            fallback.backtestError = baseline == null ? 0 : baseline.error;
            fallback.forecastBias = baseline == null ? 0 : baseline.bias;
            fallback.fallbackReason = "Adaptive models did not improve historical accuracy enough.";
            return fallback;
        }
        Result selected = result(best.model.id(), best.model.daily(series.values), series, horizonDays);
        selected.backtests.addAll(fallback.backtests);
        selected.backtestError = best.error;
        selected.forecastBias = best.bias;
        return selected;
    }

    private static Result result(String model, double daily, Series series, int horizon) {
        Result result = new Result();
        result.model = model;
        result.modelVersion = PACKAGE_VERSION;
        result.policyVersion = POLICY_VERSION;
        result.historyDays = series.values.length;
        result.nonZeroDemandDays = series.nonZeroDays;
        result.expectedDemand = Math.max(0, daily * horizon);
        double uncertainty = Math.max(1.0, Math.sqrt(result.expectedDemand + series.variance * horizon));
        result.lowerDemand = Math.max(0, result.expectedDemand - 1.28 * uncertainty);
        result.upperDemand = result.expectedDemand + 1.28 * uncertainty;
        return result;
    }

    private static Score backtest(Model model, Series series, int horizon) {
        double[] values = series.values;
        int minimum = Math.max(21, horizon);
        if (values.length < minimum + horizon) return null;
        double error = 0;
        double bias = 0;
        int count = 0;
        List<BacktestResult> folds = new ArrayList<BacktestResult>();
        for (int cutoff = minimum; cutoff + horizon <= values.length; cutoff += Math.max(7, horizon / 2)) {
            double predicted = model.daily(Arrays.copyOf(values, cutoff)) * horizon;
            double actual = 0;
            for (int index = cutoff; index < cutoff + horizon; index++) actual += values[index];
            double difference = predicted - actual;
            error += Math.abs(difference) * (difference < 0 ? UNDERFORECAST_PENALTY : 1.0);
            bias += difference;
            folds.add(new BacktestResult(model.id(), series.start.plusDays(cutoff - 1L).toString(),
                    cutoff, horizon, predicted, actual,
                    Math.abs(difference), difference));
            count++;
        }
        return count == 0 ? null : new Score(model, error / count, bias / count, folds);
    }

    private static Series series(List<SupplyEvent> events, Instant now, int historyDays) {
        LocalDate end = now.atZone(ZoneOffset.UTC).toLocalDate();
        LocalDate requestedStart = end.minusDays(Math.max(1, historyDays) - 1L);
        LocalDate firstTrustworthy = null;
        for (SupplyEvent event : events) {
            try {
                LocalDate date = Instant.parse(event.occurredUtc).atZone(ZoneOffset.UTC).toLocalDate();
                if (!date.isAfter(end) && (firstTrustworthy == null || date.isBefore(firstTrustworthy)))
                    firstTrustworthy = date;
            } catch (RuntimeException ignored) { }
        }
        LocalDate start = firstTrustworthy == null || firstTrustworthy.isBefore(requestedStart)
                ? requestedStart : firstTrustworthy;
        int usableDays = (int) Math.max(1, Duration.between(start.atStartOfDay(ZoneOffset.UTC),
                end.atStartOfDay(ZoneOffset.UTC)).toDays() + 1);
        double[] values = new double[usableDays];
        for (SupplyEvent event : events) {
            if (ActivityClassifier.classify(event) != ActivityClassifier.Kind.CONSUMPTION) continue;
            try {
                LocalDate date = Instant.parse(event.occurredUtc).atZone(ZoneOffset.UTC).toLocalDate();
                long offset = Duration.between(start.atStartOfDay(ZoneOffset.UTC),
                        date.atStartOfDay(ZoneOffset.UTC)).toDays();
                if (offset >= 0 && offset < values.length)
                    values[(int) offset] += InventoryBalanceReducer.quantity(
                            event.payload(SupplyEvents.K_QUANTITY));
            } catch (RuntimeException ignored) { }
        }
        return new Series(start, values);
    }

    private interface Model { String id(); double daily(double[] values); }

    private static final class BaselineModel implements Model {
        public String id() { return "WEIGHTED_BASELINE"; }
        public double daily(double[] values) {
            int recentDays = Math.min(30, values.length);
            double recent = average(values, values.length - recentDays, values.length);
            if (values.length <= 30) return recent;
            double earlier = average(values, 0, values.length - 30);
            double whole = average(values, 0, values.length);
            return recent * 0.6 + earlier * 0.3 + whole * 0.1;
        }

        private static double average(double[] values, int start, int end) {
            double total = 0;
            for (int index = start; index < end; index++) total += values[index];
            return total / Math.max(1, end - start);
        }
    }

    private static final class SesModel implements Model {
        public String id() { return "EXPONENTIAL_SMOOTHING"; }
        public double daily(double[] values) {
            double level = values[0];
            for (int index = 1; index < values.length; index++)
                level = 0.25 * values[index] + 0.75 * level;
            return Math.max(0, level);
        }
    }

    private static final class CrostonModel implements Model {
        private final boolean tsb;
        CrostonModel(boolean tsb) { this.tsb = tsb; }
        public String id() { return tsb ? "TSB" : "CROSTON"; }
        public double daily(double[] values) {
            double size = 0;
            double interval = 1;
            double probability = 0;
            int gap = 1;
            boolean initialized = false;
            for (double value : values) {
                boolean demand = value > 0;
                if (!initialized && demand) {
                    size = value; interval = gap; probability = 1.0 / gap; initialized = true;
                } else if (initialized) {
                    if (tsb) probability = 0.15 * (demand ? 1 : 0) + 0.85 * probability;
                    if (demand) {
                        size = 0.15 * value + 0.85 * size;
                        interval = 0.15 * gap + 0.85 * interval;
                    }
                }
                gap = demand ? 1 : gap + 1;
            }
            if (!initialized) return 0;
            return Math.max(0, tsb ? size * probability : size / Math.max(1, interval));
        }
    }

    private static final class Series {
        final double[] values;
        final LocalDate start;
        final int nonZeroDays;
        final double variance;
        Series(LocalDate start, double[] values) {
            this.start = start;
            this.values = values;
            int nonZero = 0;
            double mean = 0;
            for (double value : values) { if (value > 0) nonZero++; mean += value; }
            mean /= values.length;
            double sum = 0;
            for (double value : values) sum += (value - mean) * (value - mean);
            nonZeroDays = nonZero;
            variance = sum / values.length;
        }
    }

    private static final class Score {
        final Model model; final double error; final double bias;
        final List<BacktestResult> folds;
        Score(Model model, double error, double bias, List<BacktestResult> folds) {
            this.model = model; this.error = error; this.bias = bias;
            this.folds = folds;
        }
    }

    public static final class BacktestResult {
        public final String model;
        public final String trainingCutoff;
        public final int trainingDays;
        public final int horizonDays;
        public final double predictedDemand;
        public final double actualDemand;
        public final double absoluteError;
        public final double bias;

        BacktestResult(String model, String trainingCutoff, int trainingDays, int horizonDays,
                double predictedDemand,
                double actualDemand, double absoluteError, double bias) {
            this.model = model;
            this.trainingCutoff = trainingCutoff;
            this.trainingDays = trainingDays;
            this.horizonDays = horizonDays;
            this.predictedDemand = predictedDemand;
            this.actualDemand = actualDemand;
            this.absoluteError = absoluteError;
            this.bias = bias;
        }
    }

    public static final class Result {
        public String model = "";
        public String modelVersion = "";
        public String policyVersion = "";
        public int historyDays;
        public int nonZeroDemandDays;
        public double expectedDemand;
        public double lowerDemand;
        public double upperDemand;
        public double backtestError;
        public double forecastBias;
        public boolean fallbackUsed;
        public String fallbackReason = "";
        public final List<BacktestResult> backtests = new ArrayList<BacktestResult>();
    }
}
