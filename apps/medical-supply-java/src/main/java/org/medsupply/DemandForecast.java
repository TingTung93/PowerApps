package org.medsupply;

import java.util.ArrayList;
import java.util.List;

public final class DemandForecast {
    public String gtin = "";
    public String name = "";
    public int usableOnHand;
    public int consumed7;
    public int consumed30;
    public int consumed90;
    public double daily7;
    public double daily30;
    public double daily90;
    public double weightedDailyUse;
    public double daysOfSupply;
    public String estimatedDepletionDate = "";
    public int reorderPoint;
    public String suggestedReorderDate = "";
    public int suggestedOrderQuantity;
    public double averageDaysBetweenReceipts;
    public double medianDaysBetweenReceipts;
    public double averageReceiptQuantity;
    public String confidence = "LOW";
    public String forecastModel = "";
    public String modelVersion = "";
    public String policyVersion = "";
    public int historyDays;
    public int nonZeroDemandDays;
    public double expectedDemand;
    public double lowerDemandEstimate;
    public double upperDemandEstimate;
    public double backtestError;
    public double forecastBias;
    public boolean fallbackUsed;
    public String fallbackReason = "";
    public final List<AdaptiveForecastEngine.BacktestResult> backtests =
            new ArrayList<AdaptiveForecastEngine.BacktestResult>();
}
