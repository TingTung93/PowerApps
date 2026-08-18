package org.medsupply;

import java.util.Locale;

/** Auditable reasons for removing stock and whether the removal represents demand. */
public enum RemovalReason {
    USED(true, "Used"),
    WASTED(false, "Wasted"),
    EXPIRED(false, "Expired"),
    DAMAGED(false, "Damaged"),
    DESTROYED(false, "Destroyed"),
    RECALLED(false, "Recalled"),
    OTHER(false, "Other");

    public final boolean consumption;
    public final String label;

    RemovalReason(boolean consumption, String label) {
        this.consumption = consumption;
        this.label = label;
    }

    public static RemovalReason parse(String value) {
        String normalized = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        try {
            RemovalReason reason = valueOf(normalized);
            if (reason == EXPIRED || reason == RECALLED || reason == OTHER) throw new IllegalArgumentException();
            return reason;
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Choose a valid reason for removing this stock.");
        }
    }

    public static RemovalReason fromEvent(String value) {
        try {
            return parse(value.length() == 0 ? "USED" : value);
        } catch (RuntimeException ex) {
            return OTHER;
        }
    }
}
