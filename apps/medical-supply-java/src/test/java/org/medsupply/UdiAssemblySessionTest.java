package org.medsupply;

public final class UdiAssemblySessionTest {
    public static void main(String[] args) {
        UdiAssemblySession session = new UdiAssemblySession(1000L);
        UdiAssemblySession.Result waiting = session.accept("]d20100380740000010", 1L);
        check("WAITING".equals(waiting.status), "primary waits");
        UdiAssemblySession.Result complete = session.accept("]C11727013110LOT-7" , 2L);
        check("COMPLETE".equals(complete.status), "stack completes");
        check("00380740000010".equals(complete.parsed.gtin), "gtin parsed");
        check("LOT-7".equals(complete.parsed.lot), "lot parsed");
        check("2027-01-31".equals(complete.parsed.expirationIso), "expiry parsed");

        session.accept("10FIRST", 10L);
        UdiAssemblySession.Result reverse = session.accept("0100380740000010", 11L);
        check(reverse.parsed.success && "FIRST".equals(reverse.parsed.lot), "production-first supported");

        session.accept("0100380740000010", 20L);
        UdiAssemblySession.Result expired = session.accept("10WRONG", 2021L);
        check("WAITING".equals(expired.status), "expired pair is not joined");
        System.out.println("UdiAssemblySessionTest: PASS");
    }

    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
    }
}
