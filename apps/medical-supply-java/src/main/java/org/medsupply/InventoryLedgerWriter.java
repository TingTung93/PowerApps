package org.medsupply;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Publishes the read-only current-inventory projection consumed by Power Automate. */
public final class InventoryLedgerWriter {
    public static final String RELATIVE_PATH = "exports/current-inventory.csv";

    public Path write(Path sharedRoot, List<StockLine> stock) throws IOException {
        Path directory = sharedRoot.resolve("exports");
        Files.createDirectories(directory);
        Path target = directory.resolve("current-inventory.csv");
        List<StockLine> rows = new ArrayList<StockLine>(stock);
        Collections.sort(rows, Comparator.comparing((StockLine row) -> externalKey(row.itemKey)));

        StringBuilder csv = new StringBuilder();
        csv.append("inventory_key,source_item_key,gtin,lot,expiration_date,product_name,manufacturer,category,quantity,active,unit_price,par_level,last_activity_utc,last_device\r\n");
        for (StockLine row : rows) {
            csv.append(field(externalKey(row.itemKey))).append(',')
                    .append(field(row.itemKey)).append(',').append(field(row.gtin)).append(',')
                    .append(field(row.lot)).append(',').append(field(row.expirationIso)).append(',')
                    .append(field(row.name)).append(',').append(field(row.manufacturer)).append(',')
                    .append(field(row.category)).append(',').append(row.quantity).append(',')
                    .append(row.active ? "true" : "false").append(',')
                    .append(Double.toString(row.unitPrice)).append(',').append(row.par).append(',')
                    .append(field(row.lastEventUtc)).append(',').append(field(row.lastDevice)).append("\r\n");
        }
        byte[] content = csv.toString().getBytes(StandardCharsets.UTF_8);
        if (Files.isRegularFile(target) && Arrays.equals(Files.readAllBytes(target), content)) return target;

        Path temporary = directory.resolve("current-inventory." + UUID.randomUUID() + ".tmp");
        Files.write(temporary, content);
        IOException failure = null;
        try {
            for (int attempt = 0; attempt < 3; attempt++) {
                try {
                    try { Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
                    catch (AtomicMoveNotSupportedException ex) {
                        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                    return target;
                } catch (IOException ex) {
                    failure = ex;
                    if (attempt < 2) try { Thread.sleep(50L * (attempt + 1)); }
                    catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Interrupted while publishing current inventory.", interrupted);
                    }
                }
            }
            throw failure == null ? new IOException("Could not publish current inventory.") : failure;
        } finally { Files.deleteIfExists(temporary); }
    }

    static String externalKey(String itemKey) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((itemKey == null ? "" : itemKey).getBytes(StandardCharsets.UTF_8));
            StringBuilder value = new StringBuilder();
            for (byte part : digest) value.append(String.format("%02x", part & 0xff));
            return value.toString();
        } catch (Exception ex) { throw new IllegalStateException(ex); }
    }

    private static String field(String value) {
        String safe = value == null ? "" : value;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }
}
