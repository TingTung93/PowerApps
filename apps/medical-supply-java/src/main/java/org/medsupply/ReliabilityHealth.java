package org.medsupply;

import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ReliabilityHealth {
    private static final int MAX_INSPECTED_ENTRIES = 5000;
    private static final int MAX_DEPTH = 4;
    private ReliabilityHealth() {}

    public static Map<String, Object> inspect(Path root, int pendingCount, List<String> loadErrors) {
        Map<String, Object> value = new LinkedHashMap<String, Object>();
        List<String> warnings = new ArrayList<String>();
        int[] budget = new int[] {MAX_INSPECTED_ENTRIES};
        int conflicts = 0;
        for (String area : new String[] {"events", "configuration", "exports", "history-segments", "checkpoints"})
            conflicts += countMatching(root.resolve(area), "conflicted copy", 0, budget);
        if (!Files.isDirectory(root) || !Files.isReadable(root)) warnings.add("The shared inventory folder is not available.");
        if (conflicts > 0) warnings.add(conflicts + " possible duplicate files need attention.");
        if (pendingCount > 0) warnings.add(pendingCount + " saved changes are waiting to update the shared folder.");
        warnings.addAll(loadErrors);
        value.put("rootReadable", Boolean.valueOf(Files.isReadable(root)));
        value.put("rootWritable", Boolean.valueOf(Files.isWritable(root)));
        value.put("eventDirectoryPresent", Boolean.valueOf(Files.isDirectory(root.resolve("events"))));
        value.put("onboardingCovered", Boolean.valueOf(Files.isDirectory(root.resolve("configuration").resolve("onboarding-users"))));
        value.put("projectionCovered", Boolean.valueOf(Files.isRegularFile(root.resolve(InventoryLedgerWriter.RELATIVE_PATH))));
        value.put("checkpointPresent", Boolean.valueOf(Files.isRegularFile(root.resolve("checkpoints").resolve("latest.json"))));
        value.put("conflictCopies", Integer.valueOf(conflicts)); value.put("warnings", warnings);
        value.put("inspectionLimited", Boolean.valueOf(budget[0] == 0));
        if (budget[0] == 0)
            warnings.add("The file check could not inspect everything. Ask support to review the shared inventory folder.");
        value.put("healthy", Boolean.valueOf(warnings.isEmpty())); return value;
    }

    private static int countMatching(Path root, String fragment, int depth, int[] budget) {
        if (depth > MAX_DEPTH || budget[0] <= 0 || !Files.isDirectory(root)) return 0;
        int count = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(root)) {
            for (Path child : stream) {
                if (budget[0]-- <= 0) break;
                if (child.getFileName().toString().toLowerCase().contains(fragment)) count++;
                if (Files.isDirectory(child) && !Files.isSymbolicLink(child))
                    count += countMatching(child, fragment, depth + 1, budget);
            }
        } catch (Exception ignored) { }
        return count;
    }
}
