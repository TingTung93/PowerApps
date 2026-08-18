package org.medsupply;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/** Canonical definition of stock that can satisfy current demand. */
public final class StockAvailability {
    private StockAvailability() {}

    public static boolean usable(StockLine line, Instant now) {
        if (line == null || !line.active || line.quantity <= 0
                || !"AVAILABLE".equals(line.disposition)) return false;
        if (line.expirationIso == null || line.expirationIso.length() == 0) return true;
        try {
            LocalDate today = now.atZone(ZoneOffset.UTC).toLocalDate();
            return !LocalDate.parse(line.expirationIso).isBefore(today);
        } catch (RuntimeException ex) {
            return false;
        }
    }

}
