package org.medsupply;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Creates deterministic checksum-named audit bundles for closed months; source events stay untouched. */
public final class HistoryBundleWriter {
    public int writeClosedMonths(Path sharedRoot, List<SupplyEvent> input, Instant now) throws IOException {
        Map<String, List<SupplyEvent>> months = new LinkedHashMap<String, List<SupplyEvent>>();
        String openMonth = YearMonth.from(now.atZone(ZoneOffset.UTC)).toString();
        for (SupplyEvent event : input) {
            String month;
            try { month = YearMonth.from(Instant.parse(event.occurredUtc).atZone(ZoneOffset.UTC)).toString(); }
            catch (Exception ex) { continue; }
            if (month.compareTo(openMonth) >= 0) continue;
            List<SupplyEvent> events = months.get(month);
            if (events == null) { events = new ArrayList<SupplyEvent>(); months.put(month, events); }
            events.add(event);
        }
        Path directory = sharedRoot.resolve("history-segments"); Files.createDirectories(directory);
        int written = 0;
        for (Map.Entry<String, List<SupplyEvent>> group : months.entrySet()) {
            List<SupplyEvent> events = group.getValue();
            Collections.sort(events, Comparator.comparing((SupplyEvent e) -> e.occurredUtc).thenComparing(e -> e.eventId));
            StringBuilder jsonl = new StringBuilder();
            Map<String, List<Object>> byLot = new LinkedHashMap<String, List<Object>>();
            for (SupplyEvent event : events) {
                jsonl.append(SupplyEventJson.write(event));
                String key = event.payload(SupplyEvents.K_ITEM_KEY);
                if (key.length() > 0) {
                    List<Object> ids = byLot.get(key); if (ids == null) { ids = new ArrayList<Object>(); byLot.put(key, ids); }
                    ids.add(event.eventId);
                }
            }
            byte[] eventBytes = jsonl.toString().getBytes(StandardCharsets.UTF_8);
            String hash = InventoryLedgerWriter.sha256(eventBytes);
            Path target = directory.resolve(group.getKey() + "-" + hash.substring(0, 16) + ".zip");
            if (Files.isRegularFile(target)) continue;
            Map<String, Object> manifest = new LinkedHashMap<String, Object>();
            manifest.put("schemaVersion", Integer.valueOf(1)); manifest.put("period", group.getKey());
            manifest.put("eventCount", Integer.valueOf(events.size())); manifest.put("firstEventUtc", events.get(0).occurredUtc);
            manifest.put("lastEventUtc", events.get(events.size() - 1).occurredUtc);
            manifest.put("eventsSha256", hash); manifest.put("sourceEventsRetained", Boolean.TRUE);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
                put(zip, "events.jsonl", eventBytes); put(zip, "lot-index.json", Json.write(byLot).getBytes(StandardCharsets.UTF_8));
                put(zip, "manifest.json", Json.write(manifest).getBytes(StandardCharsets.UTF_8));
            }
            Path partial = target.resolveSibling(target.getFileName() + ".partial");
            Files.write(partial, bytes.toByteArray()); Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING); written++;
        }
        return written;
    }

    private static void put(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        ZipEntry entry = new ZipEntry(name); entry.setTime(0L); zip.putNextEntry(entry); zip.write(bytes); zip.closeEntry();
    }
}
