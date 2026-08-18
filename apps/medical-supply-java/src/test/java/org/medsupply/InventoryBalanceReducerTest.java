package org.medsupply;

public final class InventoryBalanceReducerTest {
    private static final SupplyEvents.Identity ID = new SupplyEvents.Identity("d", "a", "s");

    public static void main(String[] args) {
        overdrawMatchesAuthoritativeReplay();
        voidAndRestorePreserveQuantity();
        System.out.println("InventoryBalanceReducerTest: PASS");
    }

    private static void overdrawMatchesAuthoritativeReplay() {
        SupplyEvent pick = SupplyEvents.stockPicked(ID, "2026-08-01T00:00:00Z",
                "g", "L", "", 8);
        check(InventoryBalanceReducer.after(pick, 5) == -3,
                "reducer preserves authoritative negative intermediate balance");
    }

    private static void voidAndRestorePreserveQuantity() {
        SupplyEvent voided = SupplyEvents.stockVoided(ID, "2026-08-01T00:00:00Z",
                "g", "L", "", "mistake");
        SupplyEvent restored = SupplyEvents.stockRestored(ID, "2026-08-02T00:00:00Z",
                "g", "L", "", "restored");
        int afterVoid = InventoryBalanceReducer.after(voided, 12);
        check(afterVoid == 12, "void changes status, not physical quantity");
        check(InventoryBalanceReducer.after(restored, afterVoid) == 12,
                "restore retains the physical quantity");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
