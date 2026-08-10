package org.medsupply;

import java.nio.file.Files;
import java.nio.file.Path;

public final class UserOnboardingLedgerTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("medsupply-users");
        UserOnboardingLedger ledger = new UserOnboardingLedger(root);
        ledger.append("DOMAIN\\alice", "Alice Smith", false);
        ledger.append("DOMAIN\\bob", "Bob Jones", true);
        ledger.append("DOMAIN\\alice", "Alice Smith", true);
        check("Alice Smith".equals(ledger.state("domain\\ALICE").displayName), "case-insensitive account lookup");
        check(ledger.state("DOMAIN\\alice").walkthroughComplete, "alice completion updated");
        check("Bob Jones".equals(ledger.state("DOMAIN\\bob").displayName), "bob remains registered");
        check(ledger.users().size() == 2, "ledger retains both users");
        check(Files.list(root.resolve("configuration/onboarding-users")).count() == 3, "immutable status history retained");
        System.out.println("UserOnboardingLedgerTest: PASS");
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
