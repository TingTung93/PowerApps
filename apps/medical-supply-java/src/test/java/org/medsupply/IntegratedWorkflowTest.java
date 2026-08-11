package org.medsupply;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;

public final class IntegratedWorkflowTest {
    public static void main(String[] args) throws Exception {
        Path base = Files.createTempDirectory("medsupply-integrated-");
        System.setProperty("medsupply.localBase", base.toString());
        AppConfig config = AppConfig.load();
        GudidClient client = new GudidClient("https://fixture", url ->
                "{\"gudid\":{\"device\":{\"brandName\":\"Fixture Device\",\"companyName\":\"Fixture Co\",\"gmdnTerms\":{\"gmdn\":[]}}}}");
        AppService service = new AppService(config, client);
        Path shared = base.resolve("shared"); service.configure(shared);
        service.registerIdentity("Integrated Operator");
        service.store().append(SupplyEvents.distroUpdated(service.identity(), "2026-01-15T00:00:00Z", ""));
        service.reload();

        Map<String, Object> registered = service.autoRegisterFromGudid("00380740000010");
        check("AUTO_REGISTERED".equals(Json.str(registered, "outcome")), "automatic registration");
        check("GUDID".equals(service.catalog().get("00380740000010").source), "verified provenance");
        service.receive("01003807400000101727013110LOT-7" + (char) 29 + "21SER-9", 3, false);
        StockLine line = service.stock().get(0);
        check("AVAILABLE".equals(line.disposition), "available receipt");
        service.changeDisposition(line.gtin, line.lot, line.expirationIso, "QUARANTINED", "Inspection");
        check(!service.stock().get(0).active, "quarantine blocks issue");
        service.changeDisposition(line.gtin, line.lot, line.expirationIso, "AVAILABLE", "Inspection passed");
        Map<String, Object> history = service.itemHistory(line.gtin, line.lot, line.expirationIso);
        Map<String, Object> first = Json.asMap(Json.asList(history.get("events")).get(0));
        service.correct(line.gtin, line.lot, line.expirationIso, 2, Json.str(first, "eventId"), "Duplicate unit");
        check(service.stock().get(0).quantity == 2, "superseding correction");
        service.updateSharedHistorySettings(730, 50);
        Map<String, Object> snapshot = service.snapshot(Instant.now());
        Map<String, Object> integration = Json.asMap(snapshot.get("integration"));
        check("1".equals(Json.str(integration, "activeRows")), "one active lot export");
        check(Files.isRegularFile(shared.resolve(InventoryLedgerWriter.INACTIVE_RELATIVE_PATH)), "inactive export");
        check(Files.isRegularFile(shared.resolve(InventoryLedgerWriter.HISTORY_RELATIVE_PATH)), "history export");
        check(Files.isRegularFile(shared.resolve("checkpoints/latest.json")), "checkpoint");
        check(Files.list(shared.resolve("history-segments")).findAny().isPresent(), "closed-period bundle");
        String active = new String(Files.readAllBytes(shared.resolve(InventoryLedgerWriter.RELATIVE_PATH)), StandardCharsets.UTF_8);
        check(active.contains("Integrated Operator"), "operator snapshot exported");
        System.out.println("IntegratedWorkflowTest: PASS");
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
