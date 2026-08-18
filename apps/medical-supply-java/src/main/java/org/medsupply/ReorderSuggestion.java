package org.medsupply;

public final class ReorderSuggestion {
    public String gtin = "";
    public String name = "";
    public int onHand;
    public boolean parProvided;
    public int par = -1;
    public double avgDailyUsage;
    public int reorderPoint;
    public int suggestedPar;
    public int suggestedOrderQty;
    public double estimatedCost;
    public boolean needsReorder;
    public boolean insufficientHistory;
    public double daysOfSupply;
    public String estimatedDepletionDate = "";
    public String suggestedReorderDate = "";
    public double averageDaysBetweenReceipts;
    public double medianDaysBetweenReceipts;
    public double averageReceiptQuantity;
    public String confidence = "LOW";
    public String explanation = "";
    public String forecastModel = "";
    public double expectedDemand;
    public double lowerDemandEstimate;
    public double upperDemandEstimate;
    public double backtestError;
    public boolean fallbackUsed;
    public String fallbackReason = "";
}
