package org.medsupply;

/** Canonical quantity reducer used by history and analytics projections. */
public final class InventoryBalanceReducer {
    private InventoryBalanceReducer() {}

    public static int after(SupplyEvent event, int before) {
        int quantity = quantity(event.payload(SupplyEvents.K_QUANTITY));
        if (SupplyEvents.STOCK_RECEIVED.equals(event.eventType)) return before + quantity;
        if (SupplyEvents.STOCK_PICKED.equals(event.eventType)) return before - quantity;
        if (SupplyEvents.STOCK_ADJUSTED.equals(event.eventType)
                || SupplyEvents.STOCK_CORRECTED.equals(event.eventType)) return quantity;
        return before;
    }

    public static int quantity(String value) {
        try {
            return Math.max(0, Integer.parseInt(value));
        } catch (RuntimeException ex) {
            return 0;
        }
    }
}
