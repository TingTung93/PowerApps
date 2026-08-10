package org.commercialtracking;

import java.nio.file.Files;
import java.nio.file.Path;

public final class UserOnboardingLedgerTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("commercial-users");
        UserOnboardingLedger ledger = new UserOnboardingLedger(root);
        ledger.append("DOMAIN\\alice", "Alice Smith", false);
        ledger.append("DOMAIN\\bob", "Bob Jones", true);
        ledger.append("DOMAIN\\alice", "Alice Smith", true);
        check(ledger.state("domain\\ALICE").walkthroughComplete, "case-insensitive completion lookup");
        check("Bob Jones".equals(ledger.state("DOMAIN\\bob").displayName), "new access does not invalidate bob");
        check(ledger.users().size() == 2, "ledger retains both users");
        check(Files.list(root.resolve("configuration/onboarding-users")).count() == 3, "immutable status history retained");
        System.out.println("UserOnboardingLedgerTest: PASS");
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
