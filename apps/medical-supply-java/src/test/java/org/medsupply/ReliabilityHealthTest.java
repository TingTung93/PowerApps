package org.medsupply;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;

public final class ReliabilityHealthTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("medsupply-health-");
        Files.createDirectories(root.resolve("events/deep/one/two/three/four/five"));
        Files.createDirectories(root.resolve("unrelated/conflicted copy"));
        Files.createDirectories(root.resolve("exports"));
        Files.write(root.resolve("events/deep/conflicted copy.json"), new byte[] {1});
        Map<String, Object> health = ReliabilityHealth.inspect(root, 0, new ArrayList<String>());
        check("1".equals(Json.str(health, "conflictCopies")), "only app areas inspected");
        check(!Boolean.TRUE.equals(health.get("healthy")), "conflict is reported");
        System.out.println("ReliabilityHealthTest: PASS");
    }

    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
    }
}
