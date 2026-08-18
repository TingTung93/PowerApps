package org.medsupply;

/** Separates operational demand from receipts, losses, and corrections. */
public final class ActivityClassifier {
    public enum Kind { CONSUMPTION, RECEIPT, LOSS, CORRECTION, OTHER }

    private ActivityClassifier() {}

    public static Kind classify(SupplyEvent event) {
        if (SupplyEvents.STOCK_PICKED.equals(event.eventType)) {
            RemovalReason reason = RemovalReason.fromEvent(event.payload(SupplyEvents.K_REASON));
            return reason.consumption ? Kind.CONSUMPTION : Kind.LOSS;
        }
        if (SupplyEvents.STOCK_RECEIVED.equals(event.eventType)) return Kind.RECEIPT;
        if (SupplyEvents.STOCK_ADJUSTED.equals(event.eventType)
                || SupplyEvents.STOCK_CORRECTED.equals(event.eventType)) return Kind.CORRECTION;
        if (SupplyEvents.STOCK_VOIDED.equals(event.eventType)) return Kind.LOSS;
        return Kind.OTHER;
    }
}
