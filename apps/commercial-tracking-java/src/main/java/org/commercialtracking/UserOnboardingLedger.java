package org.commercialtracking;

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

/** Immutable, shared onboarding records keyed by authenticated Windows principal. */
public final class UserOnboardingLedger {
    public static final class State {
        public final String windowsAccount;
        public final String displayName;
        public final boolean walkthroughComplete;
        State(String account, String name, boolean complete) {
            windowsAccount = account; displayName = name; walkthroughComplete = complete;
        }
    }
    private final Path records;
    private long lastTimestamp;
    public UserOnboardingLedger(Path sharedRoot) throws IOException {
        records = sharedRoot.resolve("configuration").resolve("onboarding-users");
        Files.createDirectories(records);
    }
    public synchronized State state(String account) {
        Map<String, String> latest = latestByAccount().get(account.toLowerCase());
        return latest == null ? new State(account, "", false) : new State(account,
                value(latest, "displayName"), Boolean.parseBoolean(value(latest, "walkthroughComplete")));
    }
    public synchronized List<Object> users() {
        List<Object> result = new ArrayList<Object>();
        for (Map<String, String> record : latestByAccount().values()) result.add(new LinkedHashMap<String, String>(record));
        return result;
    }
    public synchronized State append(String account, String displayName, boolean complete) throws IOException {
        long timestamp = Math.max(System.currentTimeMillis(), lastTimestamp + 1); lastTimestamp = timestamp;
        Map<String, String> value = new LinkedHashMap<String, String>();
        value.put("schemaVersion", "1"); value.put("recordId", UUID.randomUUID().toString());
        value.put("windowsAccount", account); value.put("displayName", displayName);
        value.put("walkthroughComplete", String.valueOf(complete)); value.put("updatedUtc", Instant.ofEpochMilli(timestamp).toString());
        String filename = hash(account) + "-" + timestamp + "-" + UUID.randomUUID() + ".json";
        Path target = records.resolve(filename); Path partial = records.resolve(filename + ".partial");
        Files.write(partial, JsonFlat.write(value).getBytes(StandardCharsets.UTF_8));
        try { Files.move(partial, target, StandardCopyOption.ATOMIC_MOVE); }
        catch (AtomicMoveNotSupportedException ex) { Files.move(partial, target); }
        return new State(account, displayName, complete);
    }
    private Map<String, Map<String, String>> latestByAccount() {
        Map<String, Map<String, String>> latest = new LinkedHashMap<String, Map<String, String>>();
        try (java.nio.file.DirectoryStream<Path> stream = Files.newDirectoryStream(records, "*.json")) {
            for (Path file : stream) try {
                Map<String, String> record = JsonFlat.read(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
                String account = value(record, "windowsAccount"); if (account.length() == 0) continue;
                String key = account.toLowerCase(); Map<String, String> prior = latest.get(key);
                if (prior == null || value(record, "updatedUtc").compareTo(value(prior, "updatedUtc")) > 0) latest.put(key, record);
            } catch (Exception ignored) { }
        } catch (IOException ignored) { }
        return latest;
    }
    private static String value(Map<String, String> values, String key) { String v = values.get(key); return v == null ? "" : v; }
    private static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.toLowerCase().getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(); for (int i = 0; i < 12; i++) out.append(String.format("%02x", digest[i] & 0xff)); return out.toString();
        } catch (Exception ex) { throw new IllegalStateException(ex); }
    }
}
