package org.commercialtracking;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

public final class PackageRegisterWriterTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("package-register-test-");
        List<PackageState> packages = new ArrayList<PackageState>();
        PackageState received = item("1Z999AA10123456784", "UPS", "2026-08-10T16:05:00Z", "READY_FOR_PICKUP");
        PackageState released = item("9400111899560000000001", "USPS", "2026-08-09T10:30:00Z", "PICKED_UP");
        PackageState orphan = item("ORPHAN", "Other", "", "READY_FOR_PICKUP");
        packages.add(released); packages.add(orphan); packages.add(received);

        Path output = new PackageRegisterWriter().write(root, packages, ZoneId.of("America/Los_Angeles"));
        check(output.equals(root.resolve(PackageRegisterWriter.RELATIVE_PATH)), "stable integration path");
        String csv = new String(Files.readAllBytes(output), StandardCharsets.UTF_8);
        check(csv.startsWith("tracking_number,carrier,received_utc,received_local_date,facility_status,last_activity_utc"), "stable header");
        check(csv.contains("\"1Z999AA10123456784\",\"UPS\",\"2026-08-10T16:05:00Z\",\"2026-08-10\",\"AT_FACILITY\""), "received row");
        check(csv.contains("\"9400111899560000000001\",\"USPS\",\"2026-08-09T10:30:00Z\",\"2026-08-09\",\"RELEASED\""), "released row");
        check(!csv.contains("ORPHAN"), "packages never received are excluded");
        long modified = Files.getLastModifiedTime(output).toMillis();
        Thread.sleep(20);
        new PackageRegisterWriter().write(root, packages, ZoneId.of("America/Los_Angeles"));
        check(modified == Files.getLastModifiedTime(output).toMillis(), "unchanged register is not rewritten");
        check(Files.list(root.resolve("exports")).count() == 1, "no temporary files remain");
        System.out.println("PackageRegisterWriterTest: PASS");
    }

    private static PackageState item(String tracking, String carrier, String receivedUtc, String status) {
        PackageState item = new PackageState();
        item.trackingNumber = tracking; item.carrier = carrier; item.receivedUtc = receivedUtc;
        item.status = status; item.lastEventUtc = receivedUtc;
        return item;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
