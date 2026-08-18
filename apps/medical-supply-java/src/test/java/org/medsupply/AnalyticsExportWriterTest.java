package org.medsupply;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class AnalyticsExportWriterTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("analytics-export-");
        SupplyEvents.Identity id = new SupplyEvents.Identity("device", "domain\\user", "session");
        List<SupplyEvent> events = new ArrayList<SupplyEvent>();
        events.add(SupplyEvents.productRegistered(id, "2026-08-01T00:00:00Z", "g1",
                "Gauze", "Maker", "Supply", 1.0, -1, "", "MANUAL"));
        events.add(SupplyEvents.stockReceived(id, "2026-08-02T00:00:00Z", "g1",
                "EXPIRED", "2026-08-10", "", 5));
        events.add(SupplyEvents.stockReceived(id, "2026-08-03T00:00:00Z", "g1",
                "CURRENT", "2026-09-10", "", 7));
        events.add(SupplyEvents.stockPicked(id, "2024-01-01T00:00:00Z", "g1",
                "CURRENT", "2026-09-10", 1));
        Projection projection = Projection.replay(events);

        new AnalyticsExportWriter().write(root, projection, events,
                Instant.parse("2026-08-12T00:00:00Z"),
                new ReorderAdvisor.Params(90, 7, 7, 28), 730, 50);

        String snapshot = read(root.resolve(AnalyticsExportWriter.SNAPSHOT));
        check(snapshot.contains("CURRENT"), "unexpired stock exported");
        check(!snapshot.contains("EXPIRED"), "expired stock excluded from current snapshot");
        String activity = read(root.resolve(AnalyticsExportWriter.ACTIVITY));
        check(!activity.contains("2024-01-01"), "activity retention is enforced");
        System.out.println("AnalyticsExportWriterTest: PASS");
    }

    private static String read(Path file) throws Exception {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
