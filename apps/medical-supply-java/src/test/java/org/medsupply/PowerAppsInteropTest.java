package org.medsupply;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

public final class PowerAppsInteropTest {
    public static void main(String[] args) throws Exception {
        Path shared = Files.createTempDirectory("power-apps-shared-");
        Path local = Files.createTempDirectory("power-apps-local-");
        EventStore store = new EventStore(shared, local);
        String productId = "11111111-1111-4111-8111-111111111111";
        write(shared, productId, command(productId, "REGISTER_PRODUCT", product("00012345678905")));
        PowerAppsInterop.Result first = new PowerAppsInterop().process(store,
                Projection.replay(store.loadAll().events));
        check(first.accepted == 1 && first.rejected == 0, "product command accepted");

        String receiveId = "22222222-2222-4222-8222-222222222222";
        Map<String, Object> receipt = stock("00012345678905", "LOT-1", "2027-12-31", 5);
        write(shared, receiveId, command(receiveId, "RECEIVE", receipt));
        PowerAppsInterop.Result second = new PowerAppsInterop().process(store,
                Projection.replay(store.loadAll().events));
        check(second.accepted == 1, "receipt accepted");
        check(Files.isRegularFile(shared.resolve(PowerAppsInterop.PROCESSED).resolve(receiveId + ".json")),
                "accepted command archived");
        check(Files.isRegularFile(shared.resolve("power-apps/receipts").resolve(receiveId + ".json")),
                "receipt published");

        String issueId = "33333333-3333-4333-8333-333333333333";
        write(shared, issueId, command(issueId, "ISSUE",
                stock("00012345678905", "LOT-1", "2027-12-31", 6)));
        PowerAppsInterop.Result third = new PowerAppsInterop().process(store,
                Projection.replay(store.loadAll().events));
        check(third.rejected == 1, "over-issue rejected");
        check(store.loadAll().events.size() == 2, "rejection creates no event");
        check(Files.isRegularFile(shared.resolve(PowerAppsInterop.REJECTED).resolve(issueId + ".json")),
                "rejected command archived");
        System.out.println("PowerAppsInteropTest: PASS");
    }

    private static Map<String, Object> command(String id, String operation, Map<String, Object> data) {
        Map<String, Object> value = new LinkedHashMap<String, Object>();
        value.put("schemaVersion", Integer.valueOf(1)); value.put("commandId", id);
        value.put("operation", operation); value.put("submittedUtc", "2026-08-21T18:00:00Z");
        value.put("submittedBy", "operator@example.org");
        value.put("submittedByDisplayName", "Power Apps Operator"); value.put("data", data);
        return value;
    }

    private static Map<String, Object> product(String gtin) {
        Map<String, Object> value = new LinkedHashMap<String, Object>();
        value.put("gtin", gtin); value.put("name", "Test Syringe");
        value.put("manufacturer", "Example"); value.put("category", "Supply");
        value.put("unitPrice", "1.25"); value.put("par", "10"); return value;
    }

    private static Map<String, Object> stock(String gtin, String lot, String expiration, int quantity) {
        Map<String, Object> value = new LinkedHashMap<String, Object>();
        value.put("gtin", gtin); value.put("lot", lot); value.put("expirationDate", expiration);
        value.put("quantity", Integer.toString(quantity)); value.put("reason", "USED"); return value;
    }

    private static void write(Path root, String id, Map<String, Object> value) throws Exception {
        Path inbox = root.resolve(PowerAppsInterop.INBOX); Files.createDirectories(inbox);
        Files.write(inbox.resolve(id + ".json"), (Json.write(value) + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
