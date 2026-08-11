package org.medsupply;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rebuildable, checksum-protected replay boundary metadata. Never replaces source events. */
public final class CheckpointWriter {
    public Path write(Path sharedRoot, List<SupplyEvent> events, Projection projection) throws IOException {
        StringBuilder ordered = new StringBuilder();
        String boundary = "";
        for (SupplyEvent event : events) { ordered.append(event.eventId).append('\n'); boundary = event.eventId; }
        Map<String, Object> value = new LinkedHashMap<String, Object>();
        value.put("schemaVersion", Integer.valueOf(1)); value.put("generatedUtc", Instant.now().toString());
        value.put("eventCount", Integer.valueOf(events.size())); value.put("catalogCount", Integer.valueOf(projection.catalog().size()));
        value.put("lotCount", Integer.valueOf(projection.stock().size())); value.put("boundaryEventId", boundary);
        value.put("orderedEventIdsSha256", InventoryLedgerWriter.sha256(ordered.toString().getBytes(StandardCharsets.UTF_8)));
        byte[] content = (Json.write(value) + "\n").getBytes(StandardCharsets.UTF_8);
        Path directory = sharedRoot.resolve("checkpoints"); Files.createDirectories(directory);
        Path target = directory.resolve("latest.json"); Path partial = directory.resolve("latest.partial");
        Files.write(partial, content);
        try { Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
        catch (AtomicMoveNotSupportedException ex) { Files.move(partial, target, StandardCopyOption.REPLACE_EXISTING); }
        return target;
    }
}
