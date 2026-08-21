package org.medsupply;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Connector-neutral command inbox used by Power Automate/Power Apps. */
public final class PowerAppsInterop {
    public static final String ROOT = "power-apps";
    public static final String INBOX = ROOT + "/inbox";
    public static final String PROCESSED = ROOT + "/processed";
    public static final String REJECTED = ROOT + "/rejected";

    public static final class Result {
        public int accepted;
        public int rejected;
        public final List<String> warnings = new ArrayList<String>();
    }

    public Result process(EventStore store, Projection projection) {
        Result result = new Result();
        Path root = store.getSharedRoot();
        Path inbox = root.resolve(INBOX);
        try {
            Files.createDirectories(inbox);
            Files.createDirectories(root.resolve(PROCESSED));
            Files.createDirectories(root.resolve(REJECTED));
            List<Path> commands = new ArrayList<Path>();
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(inbox, "*.json")) {
                for (Path path : stream) commands.add(path);
            }
            Collections.sort(commands, Comparator.comparing(path -> path.getFileName().toString()));
            Projection current = projection;
            for (Path command : commands) {
                if (processOne(store, current, command, result))
                    current = Projection.replay(store.loadAll().events);
            }
        } catch (IOException ex) {
            result.warnings.add("Power Apps inbox could not be processed: " + ex.getMessage());
        }
        return result;
    }

    private boolean processOne(EventStore store, Projection projection, Path file, Result result) {
        String commandId = file.getFileName().toString().replaceFirst("\\.json$", "");
        try {
            if (Files.size(file) > 65536) throw new IllegalArgumentException("Command exceeds 64 KB");
            Map<String, Object> command = Json.asMap(Json.parse(
                    new String(Files.readAllBytes(file), StandardCharsets.UTF_8)));
            commandId = required(command, "commandId", 36);
            UUID.fromString(commandId);
            if (!file.getFileName().toString().equals(commandId + ".json"))
                throw new IllegalArgumentException("Filename must be <commandId>.json");
            if (!"1".equals(Json.str(command, "schemaVersion")))
                throw new IllegalArgumentException("Unsupported schemaVersion");
            String submittedUtc = required(command, "submittedUtc", 40);
            Instant.parse(submittedUtc);
            String user = required(command, "submittedBy", 200);
            String display = optional(command, "submittedByDisplayName", 120);
            String operation = required(command, "operation", 40).toUpperCase();
            Map<String, Object> data = Json.asMap(command.get("data"));
            SupplyEvents.Identity identity = new SupplyEvents.Identity(
                    "power-apps", "powerapps:" + user, commandId, display, commandId);
            SupplyEvent event = event(operation, identity, submittedUtc, data, projection);
            event.eventId = commandId;
            store.append(event);
            writeReceipt(store.getSharedRoot(), commandId, operation, "ACCEPTED", event.eventId, "");
            move(file, store.getSharedRoot().resolve(PROCESSED).resolve(file.getFileName()));
            result.accepted++;
            return true;
        } catch (Exception ex) {
            try {
                writeReceipt(store.getSharedRoot(), safeReceiptId(commandId), "", "REJECTED", "", safe(ex.getMessage()));
                move(file, store.getSharedRoot().resolve(REJECTED).resolve(file.getFileName()));
            } catch (IOException moveError) {
                result.warnings.add(file.getFileName() + ": " + moveError.getMessage());
            }
            result.rejected++;
            return false;
        }
    }

    private static SupplyEvent event(String operation, SupplyEvents.Identity id, String now,
            Map<String, Object> data, Projection projection) {
        String gtin = required(data, "gtin", 64);
        if ("REGISTER_PRODUCT".equals(operation)) {
            return SupplyEvents.productRegistered(id, now, gtin, required(data, "name", 500),
                    optional(data, "manufacturer", 500), optional(data, "category", 500),
                    decimal(data, "unitPrice", 0.0), integer(data, "par", -1),
                    optional(data, "notes", 10000), "POWER_APPS");
        }
        String lot = optional(data, "lot", 500);
        String expiration = optional(data, "expirationDate", 10);
        int quantity = integer(data, "quantity", "ADJUST".equals(operation) ? 0 : 1);
        if ("RECEIVE".equals(operation)) {
            if (!projection.catalog().containsKey(gtin) || !projection.catalog().get(gtin).active)
                throw new IllegalArgumentException("Product is not active in the catalog");
            return SupplyEvents.stockReceived(id, now, gtin, lot, expiration,
                    optional(data, "barcode", 1000), quantity, optional(data, "serial", 500));
        }
        StockLine current = find(projection, gtin, lot, expiration);
        if (current == null) throw new IllegalArgumentException("Inventory lot was not found");
        if ("ISSUE".equals(operation)) {
            if (quantity > current.quantity) throw new IllegalArgumentException("Quantity exceeds current on-hand balance");
            return SupplyEvents.stockPicked(id, now, gtin, lot, expiration, quantity,
                    quantity == current.quantity, optional(data, "reason", 1000));
        }
        if ("ADJUST".equals(operation))
            return SupplyEvents.stockAdjusted(id, now, gtin, lot, expiration, quantity);
        throw new IllegalArgumentException("Unsupported operation: " + operation);
    }

    private static StockLine find(Projection projection, String gtin, String lot, String expiration) {
        String key = ItemKey.of(gtin, lot, expiration);
        for (StockLine line : projection.stock()) if (key.equals(line.itemKey)) return line;
        return null;
    }

    private static void writeReceipt(Path root, String id, String operation, String status,
            String eventId, String error) throws IOException {
        Map<String, Object> receipt = new LinkedHashMap<String, Object>();
        receipt.put("schemaVersion", Integer.valueOf(1)); receipt.put("commandId", id);
        receipt.put("operation", operation); receipt.put("status", status);
        receipt.put("eventId", eventId); receipt.put("processedUtc", Instant.now().toString());
        receipt.put("error", error);
        Path receipts = root.resolve(ROOT).resolve("receipts");
        Files.createDirectories(receipts);
        Path temporary = receipts.resolve(id + ".json.tmp");
        Files.write(temporary, (Json.write(receipt) + "\n").getBytes(StandardCharsets.UTF_8));
        Files.move(temporary, receipts.resolve(id + ".json"), StandardCopyOption.REPLACE_EXISTING);
    }

    private static void move(Path from, Path to) throws IOException {
        Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String required(Map<String, Object> map, String key, int max) {
        String value = Json.str(map, key).trim();
        if (value.length() == 0) throw new IllegalArgumentException(key + " is required");
        if (value.length() > max) throw new IllegalArgumentException(key + " is too long");
        return value;
    }

    private static String optional(Map<String, Object> map, String key, int max) {
        String value = Json.str(map, key).trim();
        if (value.length() > max) throw new IllegalArgumentException(key + " is too long");
        return value;
    }

    private static int integer(Map<String, Object> map, String key, int min) {
        try {
            int value = Integer.parseInt(Json.str(map, key));
            if (value < min) throw new IllegalArgumentException(key + " must be at least " + min);
            return value;
        } catch (NumberFormatException ex) { throw new IllegalArgumentException(key + " is invalid"); }
    }

    private static double decimal(Map<String, Object> map, String key, double min) {
        try {
            double value = Double.parseDouble(Json.str(map, key));
            if (!Double.isFinite(value) || value < min) throw new IllegalArgumentException(key + " is invalid");
            return value;
        } catch (NumberFormatException ex) { throw new IllegalArgumentException(key + " is invalid"); }
    }

    private static String safe(String value) { return value == null ? "Command could not be processed" : value; }

    private static String safeReceiptId(String value) {
        try { return UUID.fromString(value).toString(); }
        catch (RuntimeException ex) { return "invalid-" + UUID.randomUUID().toString(); }
    }
}
