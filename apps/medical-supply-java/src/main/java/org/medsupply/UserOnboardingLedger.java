package org.medsupply;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Immutable, shared onboarding records. OneDrive merges distinct record files without replacing users. */
public final class UserOnboardingLedger {
    public static final class State {
        public final String windowsAccount;
        public final String displayName;
        public final boolean walkthroughComplete;
        public final String walkthroughStatus;
        public final String recordId;
        State(String account, String name, boolean complete) {
            this(account, name, complete, complete ? "COMPLETED" : "NOT_STARTED", "");
        }
        State(String account, String name, boolean complete, String status) {
            this(account, name, complete, status, "");
        }
        State(String account, String name, boolean complete, String status, String id) {
            windowsAccount = account; displayName = name; walkthroughComplete = complete;
            walkthroughStatus = status; recordId = id;
        }
    }

    private final Path records;
    private long lastTimestamp;

    public UserOnboardingLedger(Path sharedRoot) throws IOException {
        records = sharedRoot.resolve("configuration").resolve("onboarding-users");
        Files.createDirectories(records);
    }

    public synchronized State state(String account) {
        Map<String, Object> latest = latestByAccount().get(account.toLowerCase());
        if (latest == null) return new State(account, "", false);
        boolean complete = "true".equals(Json.str(latest, "walkthroughComplete"));
        String status = Json.str(latest, "walkthroughStatus");
        if (status.length() == 0) status = complete ? "COMPLETED" : "NOT_STARTED";
        return new State(account, Json.str(latest, "displayName"), complete, status,
                Json.str(latest, "recordId"));
    }

    public synchronized List<Object> users() {
        List<Object> result = new ArrayList<Object>();
        for (Map<String, Object> record : latestByAccount().values()) result.add(record);
        return result;
    }

    public synchronized State append(String account, String displayName, boolean complete) throws IOException {
        return append(account, displayName, complete, complete ? "COMPLETED" : "NOT_STARTED");
    }

    public synchronized State append(String account, String displayName, boolean complete, String status) throws IOException {
        long timestamp = Math.max(System.currentTimeMillis(), lastTimestamp + 1);
        lastTimestamp = timestamp;
        Map<String, Object> value = new LinkedHashMap<String, Object>();
        value.put("schemaVersion", "1");
        String recordId = UUID.randomUUID().toString();
        value.put("recordId", recordId);
        value.put("windowsAccount", account);
        value.put("displayName", displayName);
        value.put("walkthroughComplete", Boolean.valueOf(complete));
        value.put("walkthroughStatus", status);
        value.put("updatedUtc", Instant.ofEpochMilli(timestamp).toString());
        String filename = hash(account) + "-" + timestamp + "-" + UUID.randomUUID() + ".json";
        Path target = records.resolve(filename);
        Path partial = records.resolve(filename + ".partial");
        Files.write(partial, Json.write(value).getBytes(StandardCharsets.UTF_8));
        try { Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException ex) { Files.move(partial, target); }
        return new State(account, displayName, complete, status, recordId);
    }

    private Map<String, Map<String, Object>> latestByAccount() {
        Map<String, Map<String, Object>> latest = new LinkedHashMap<String, Map<String, Object>>();
        try (java.nio.file.DirectoryStream<Path> stream = Files.newDirectoryStream(records, "*.json")) {
            for (Path file : stream) try {
                Map<String, Object> record = Json.asMap(Json.parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)));
                String account = Json.str(record, "windowsAccount");
                if (account.length() == 0) continue;
                String key = account.toLowerCase();
                Map<String, Object> prior = latest.get(key);
                if (prior == null || Json.str(record, "updatedUtc").compareTo(Json.str(prior, "updatedUtc")) > 0)
                    latest.put(key, record);
            } catch (Exception ignored) { /* A malformed sync artifact cannot impersonate a user. */ }
        } catch (IOException ignored) { }
        return latest;
    }

    private static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.toLowerCase().getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < 12; i++) out.append(String.format("%02x", digest[i] & 0xff));
            return out.toString();
        } catch (Exception ex) { throw new IllegalStateException(ex); }
    }
}
