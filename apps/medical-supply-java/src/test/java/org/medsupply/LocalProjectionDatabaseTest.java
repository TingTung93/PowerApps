package org.medsupply;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class LocalProjectionDatabaseTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("medical-supply-db-");
        LocalProjectionDatabase database = new LocalProjectionDatabase(root, "domain\\nurse");
        SupplyEvents.Identity identity = new SupplyEvents.Identity(
                "device", "domain\\user", "transaction", "Nurse Example", "registration");
        List<SupplyEvent> events = new ArrayList<SupplyEvent>();
        events.add(SupplyEvents.productRegistered(identity, "2026-08-01T00:00:00Z",
                "00380740000010", "Syringe", "Maker", "Supply", 2.0, 10, "", "GUDID"));
        events.add(SupplyEvents.stockReceived(identity, "2026-08-02T00:00:00Z",
                "00380740000010", "LOT-1", "2027-01-31", "barcode", 12));
        Projection projection = Projection.replay(events);

        database.synchronize(events, projection);
        database.synchronize(events, projection);

        check(Files.isRegularFile(database.path()), "database created locally");
        check(database.eventCount() == 2, "event import is idempotent");
        forecastSettingsInvalidateCache(database, events, projection);
        reconcilesChangedAndShrinkingSources(database, identity, events);
        check(database.path().startsWith(root.resolve("database").resolve("users")),
                "database stays in user-scoped local storage");
        LocalProjectionDatabase other = new LocalProjectionDatabase(root, "domain\\technician");
        check(!other.path().equals(database.path()), "Windows accounts use separate databases");
        rebuildsIncompatibleSchema(root, events, projection);
        Files.write(database.path(), new byte[] {1, 2, 3, 4});
        database.synchronize(events, projection);
        check(database.eventCount() == 2, "unreadable database rebuilt from events");
        try (java.util.stream.Stream<Path> files = Files.list(database.path().getParent())) {
            check(files.anyMatch(path -> path.getFileName().toString().contains(".unreadable-")),
                    "unreadable database retained for support");
        }
        System.out.println("LocalProjectionDatabaseTest: PASS");
    }

    private static void forecastSettingsInvalidateCache(LocalProjectionDatabase database,
            List<SupplyEvent> events, Projection projection) throws Exception {
        database.synchronize(events, projection, new ReorderAdvisor.Params(90, 7, 7, 14));
        String fourteenDays = database.cachedProjectionKey();
        database.synchronize(events, projection, new ReorderAdvisor.Params(90, 7, 7, 28));
        String twentyEightDays = database.cachedProjectionKey();
        check(!twentyEightDays.equals(fourteenDays),
                "planning settings participate in local forecast cache identity");
    }

    private static void reconcilesChangedAndShrinkingSources(LocalProjectionDatabase database,
            SupplyEvents.Identity identity, List<SupplyEvent> original) throws Exception {
        List<SupplyEvent> replacement = new ArrayList<SupplyEvent>();
        replacement.add(original.get(0));
        SupplyEvent changed = SupplyEvents.stockReceived(identity, "2026-08-03T00:00:00Z",
                "00380740000010", "LOT-2", "2027-02-28", "barcode", 4);
        replacement.add(changed);
        database.synchronize(replacement, Projection.replay(replacement));
        check(database.hasEvent(changed.eventId), "equal-count changed source is synchronized");
        check(!database.hasEvent(original.get(1).eventId), "replaced source event is removed");
        List<SupplyEvent> smaller = new ArrayList<SupplyEvent>();
        smaller.add(original.get(0));
        database.synchronize(smaller, Projection.replay(smaller));
        check(database.eventCount() == 1, "shrinking authoritative source is reconciled");
        database.synchronize(original, Projection.replay(original));
    }

    private static void rebuildsIncompatibleSchema(Path root, List<SupplyEvent> events,
            Projection projection) throws Exception {
        LocalProjectionDatabase old = new LocalProjectionDatabase(root, "domain\\old-schema");
        Files.createDirectories(old.path().getParent());
        Class.forName("org.sqlite.JDBC");
        try (java.sql.Connection connection = java.sql.DriverManager.getConnection(
                "jdbc:sqlite:" + old.path().toAbsolutePath());
                java.sql.Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE inventory_events (event_id TEXT PRIMARY KEY)");
            statement.execute("PRAGMA user_version=1");
        }
        old.synchronize(events, projection);
        check(old.eventCount() == events.size(), "incompatible disposable schema rebuilt");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
