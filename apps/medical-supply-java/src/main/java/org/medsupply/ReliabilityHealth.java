package org.medsupply;

import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ReliabilityHealth {
    private ReliabilityHealth() {}

    public static Map<String, Object> inspect(Path root, int pendingCount, List<String> loadErrors) {
        Map<String, Object> value = new LinkedHashMap<String, Object>();
        List<String> warnings = new ArrayList<String>();
        int conflicts = countMatching(root, "conflicted copy");
        if (!Files.isReadable(root) || !Files.isWritable(root)) warnings.add("Shared root is not fully available.");
        if (conflicts > 0) warnings.add(conflicts + " possible OneDrive conflict copies detected.");
        if (pendingCount > 0) warnings.add(pendingCount + " local writes are awaiting publication.");
        warnings.addAll(loadErrors);
        value.put("rootReadable", Boolean.valueOf(Files.isReadable(root)));
        value.put("rootWritable", Boolean.valueOf(Files.isWritable(root)));
        value.put("eventDirectoryPresent", Boolean.valueOf(Files.isDirectory(root.resolve("events"))));
        value.put("onboardingCovered", Boolean.valueOf(Files.isDirectory(root.resolve("configuration").resolve("onboarding-users"))));
        value.put("projectionCovered", Boolean.valueOf(Files.isRegularFile(root.resolve(InventoryLedgerWriter.RELATIVE_PATH))));
        value.put("checkpointPresent", Boolean.valueOf(Files.isRegularFile(root.resolve("checkpoints").resolve("latest.json"))));
        value.put("conflictCopies", Integer.valueOf(conflicts)); value.put("warnings", warnings);
        value.put("healthy", Boolean.valueOf(warnings.isEmpty())); return value;
    }

    private static int countMatching(Path root, String fragment) {
        int count = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(root)) {
            for (Path child : stream) {
                if (child.getFileName().toString().toLowerCase().contains(fragment)) count++;
                if (Files.isDirectory(child) && !Files.isSymbolicLink(child)) count += countMatching(child, fragment);
            }
        } catch (Exception ignored) { }
        return count;
    }
}
