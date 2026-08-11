package org.commercialtracking;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Generates a realistic, non-production manifest for visual DOCX review. */
public final class ManifestReviewFixture {
    private static final String[] TRACKING = {
        "1Z999AA10123456784", "784533267894", "9400111899560000000001", "9274899996543210123456",
        "JD014600003828000001", "TBA309876543210", "420981019261290123456789012345",
        "1Z204E380338943508", "61299999999999999999", "9405511899223856928499",
        "1Z88W33Y0392751867", "748909876543", "420100019274890123456789012345",
        "JD014600006543210987", "TBA318765432109", "9400100000000000000007",
        "1Z45F67A0293847561", "9274891234567890123450"
    };
    private static final String[] CARRIERS = { "UPS", "FedEx", "USPS", "DHL Express" };
    private static final String[] LOCATIONS = {
        "Main Receiving", "North Campus Loading Dock", "Mailroom - Building C", "Warehouse Bay 12"
    };
    private static final String[] RECIPIENTS = {
        "Jordan Smith", "Cardiology Administration", "Facilities and Clinical Engineering",
        "Alexandra Hernandez-Washington", "Unassigned", "Pharmacy Receiving - Second Floor"
    };

    private ManifestReviewFixture() { }

    public static void main(String[] args) throws Exception {
        System.setProperty("commercialtracking.noDesktop", "true");
        Path output = args.length == 0
                ? Paths.get("review-fixtures", "CommercialTracking-Manifest-Review.docx")
                : Paths.get(args[0]);
        output = output.toAbsolutePath().normalize();
        if (output.getParent() != null) Files.createDirectories(output.getParent());

        List<TrackingEvent> events = new ArrayList<TrackingEvent>();
        Instant base = Instant.parse("2026-08-10T16:05:00Z");
        for (int i = 0; i < TRACKING.length; i++) {
            TrackingEvent event = new TrackingEvent();
            event.eventType = "PACKAGE_RECEIVED";
            event.trackingNumber = TRACKING[i];
            event.carrier = CARRIERS[i % CARRIERS.length];
            event.location = LOCATIONS[i % LOCATIONS.length];
            event.recipient = "Unassigned".equals(RECIPIENTS[i % RECIPIENTS.length])
                    ? "" : RECIPIENTS[i % RECIPIENTS.length];
            event.deviceId = i % 3 == 0 ? "RECEIVING-WS-07" : "MAILROOM-02";
            event.actor = i % 2 == 0 ? "CLINIC\\jsmith" : "CLINIC\\tmorgan";
            event.actorDisplayName = i == TRACKING.length - 1 ? "" : i % 2 == 0 ? "Jordan Smith" : "Taylor Morgan";
            if (i % 3 == 0) {
                event.labelFormat = i % 2 == 0 ? "ANSI MH10 / carrier 2D label" : "GS1 Data Matrix";
                event.consigneeName = i % 2 == 0 ? "Jamie Lee" : "Alexandra Hernandez-Washington";
                event.consigneeCompany = "North Valley Specialty Clinic";
                event.consigneeAddress = "100 Main Street, Building C, Seattle, WA";
                event.consigneePostalCode = "98101";
                event.consignorName = "Morgan Reed";
                event.consignorCompany = "Regional Medical Supply Warehouse";
                event.consignorAddress = "50 Industrial Way, Tacoma, WA";
                event.consignorPostalCode = "98402";
                event.shippingService = "Priority Overnight";
                event.routingCode = "SEA-NORTH-04";
            }
            event.occurredUtc = base.plusSeconds(i * 437L).toString();
            events.add(event);
        }

        Path root = output.getParent().resolve("fixture-work");
        ManifestWriter.Result generated = new ManifestWriter().write(root,
                "MNF-20260810124500-REVIEW", "inbound", "Main Receiving and North Campus",
                "2026-08-10", "12h", events);
        Files.copy(generated.path, output, StandardCopyOption.REPLACE_EXISTING);
        System.out.println("Review fixture: " + output);
    }
}
