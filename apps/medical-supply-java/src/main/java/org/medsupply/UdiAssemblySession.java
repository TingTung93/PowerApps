package org.medsupply;

/** Shared deterministic assembler for two-symbol stacked GS1 UDI labels. */
public final class UdiAssemblySession {
    private static final char GS = (char) 29;

    public static final class Result {
        public final String status;
        public final String firstSymbol;
        public final String secondSymbol;
        public final String combined;
        public final Gs1Scan parsed;
        Result(String value, String first, String second, String joined, Gs1Scan scan) {
            status = value; firstSymbol = first; secondSymbol = second; combined = joined; parsed = scan;
        }
    }

    private String pending = "";
    private long pendingAt;
    private final long timeoutMillis;

    public UdiAssemblySession() { this(30000L); }
    UdiAssemblySession(long timeout) { timeoutMillis = timeout; }

    public synchronized Result accept(String symbol, long nowMillis) {
        String clean = symbol == null ? "" : symbol.trim();
        if (clean.length() == 0) return result("INVALID", "", "", "");
        if (pending.length() > 0 && nowMillis - pendingAt > timeoutMillis) pending = "";
        boolean primary = hasAi(clean, "01");
        boolean production = hasProductionAi(clean) && !primary;
        if (pending.length() == 0) {
            if (primary && !hasProductionAi(clean)) {
                pending = clean; pendingAt = nowMillis;
                return result("WAITING", clean, "", clean);
            }
            if (production) {
                pending = clean; pendingAt = nowMillis;
                return result("WAITING", clean, "", clean);
            }
            return result("COMPLETE", clean, "", clean);
        }
        boolean pendingPrimary = hasAi(pending, "01");
        if ((pendingPrimary && production) || (!pendingPrimary && primary)) {
            String first = pending;
            String joined = pendingPrimary ? normalize(pending) + GS + normalize(clean)
                    : normalize(clean) + GS + normalize(pending);
            pending = "";
            return result("COMPLETE", first, clean, joined);
        }
        String old = pending;
        pending = clean; pendingAt = nowMillis;
        return result("REPLACED", old, clean, clean);
    }

    public synchronized Result completePrimaryOnly() {
        if (pending.length() == 0) return result("INVALID", "", "", "");
        String value = pending; pending = "";
        return result("COMPLETE", value, "", value);
    }

    public synchronized void cancel() { pending = ""; }

    private static Result result(String status, String first, String second, String joined) {
        return new Result(status, first, second, joined, Gs1Parser.parse(joined));
    }

    private static boolean hasAi(String raw, String ai) {
        String value = normalize(raw);
        return value.startsWith(ai) || value.indexOf(String.valueOf(GS) + ai) >= 0;
    }

    private static boolean hasProductionAi(String raw) {
        return hasAi(raw, "10") || hasAi(raw, "11") || hasAi(raw, "15")
                || hasAi(raw, "17") || hasAi(raw, "21");
    }

    private static String normalize(String raw) {
        String value = raw.trim();
        if (value.startsWith("]d2") || value.startsWith("]C1")) value = value.substring(3);
        return value.replace("(", "").replace(")", "");
    }
}
