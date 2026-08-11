package org.commercialtracking;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Writes the privacy-safe, read-only package register consumed by external integrations. */
public final class PackageRegisterWriter {
    public static final String RELATIVE_PATH = "exports/package-register.csv";

    public Path write(Path sharedRoot, List<PackageState> packages, ZoneId zone) throws IOException {
        Path directory = sharedRoot.resolve("exports");
        Files.createDirectories(directory);
        Path target = directory.resolve("package-register.csv");

        List<PackageState> received = new ArrayList<PackageState>();
        for (PackageState item : packages)
            if (item.receivedUtc != null && item.receivedUtc.length() > 0) received.add(item);
        Collections.sort(received, Comparator.comparing((PackageState item) -> item.trackingNumber,
                String.CASE_INSENSITIVE_ORDER));

        StringBuilder csv = new StringBuilder();
        csv.append("tracking_number,carrier,received_utc,received_local_date,facility_status,last_activity_utc\r\n");
        for (PackageState item : received) {
            csv.append(field(item.trackingNumber)).append(',').append(field(item.carrier)).append(',')
                    .append(field(item.receivedUtc)).append(',')
                    .append(field(TimeFormat.date(item.receivedUtc, zone))).append(',')
                    .append(field(publicStatus(item.status))).append(',')
                    .append(field(item.lastEventUtc)).append("\r\n");
        }
        byte[] content = csv.toString().getBytes(StandardCharsets.UTF_8);
        if (Files.isRegularFile(target) && java.util.Arrays.equals(Files.readAllBytes(target), content)) return target;

        Path temporary = directory.resolve("package-register." + UUID.randomUUID().toString() + ".tmp");
        Files.write(temporary, content);
        IOException failure = null;
        try {
            for (int attempt = 0; attempt < 3; attempt++) {
                try {
                    try {
                        Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    } catch (AtomicMoveNotSupportedException ex) {
                        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                    return target;
                } catch (IOException ex) {
                    failure = ex;
                    if (attempt < 2) try { Thread.sleep(50L * (attempt + 1)); }
                    catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Interrupted while publishing package register.", interrupted);
                    }
                }
            }
            throw failure == null ? new IOException("Could not publish package register.") : failure;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static String publicStatus(String status) {
        if ("READY_FOR_PICKUP".equals(status)) return "AT_FACILITY";
        if ("PICKED_UP".equals(status)) return "RELEASED";
        if ("CONFLICT".equals(status)) return "NEEDS_REVIEW";
        if ("VOIDED".equals(status)) return "VOIDED";
        return status == null || status.length() == 0 ? "UNKNOWN" : status;
    }

    private static String field(String value) {
        String safe = value == null ? "" : value;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }
}
