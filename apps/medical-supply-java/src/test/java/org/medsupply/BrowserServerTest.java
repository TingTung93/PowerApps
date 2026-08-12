package org.medsupply;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class BrowserServerTest {
    public static void main(String[] args) throws Exception {
        Path base = Files.createTempDirectory("medsupply-http");
        System.setProperty("medsupply.localBase", base.toString());
        System.setProperty("medsupply.noDesktop", "true");
        AppConfig config = AppConfig.load();
        String encodedPickerPath = java.util.Base64.getEncoder().encodeToString(
                "Y:\\MedicalSupply".getBytes(StandardCharsets.UTF_8));
        Path parsedPickerPath = BrowserServer.parseWindowsPickerOutput(
                "#< CLIXML startup noise<Objs>...</Objs>MEDSUPPLY_PATH_BASE64:" + encodedPickerPath + "<Objs>more noise</Objs>");
        check("Y:\\MedicalSupply".equals(parsedPickerPath.toString()), "folder picker ignores PowerShell startup output");
        AppService svc = new AppService(config, null);
        Path selected = base.resolve("shared");
        BrowserServer server = new BrowserServer(svc, config, initial -> selected);
        String origin = server.start();
        try {
            Map<String, Object> configure = post(origin, "/api/choose-folder", server.token(), "{}");
            check(configure.containsKey("message"), "configure allowed before onboarding");
            Map<String, Object> blocked = post(origin, "/api/report", server.token(), "{}");
            check(Json.str(blocked, "message").contains("Enter your name"), "operations blocked before identity registration");
            post(origin, "/api/identity/register", server.token(), "{\"displayName\":\"Browser Test Operator\"}");
            Map<String, Object> onboarding = get(origin, "/api/state", server.token());
            check(Boolean.TRUE.equals(onboarding.get("identityRegistered")), "identity registered");
            check(Boolean.FALSE.equals(onboarding.get("walkthroughComplete")), "walkthrough initially incomplete");
            post(origin, "/api/onboarding/complete", server.token(), "{\"skipped\":\"true\"}");
            Map<String, Object> skipped = get(origin, "/api/state", server.token());
            check("SKIPPED".equals(Json.str(skipped, "walkthroughStatus")), "walkthrough skip is audited");
            check(configure.containsKey("message"), "configure ok");
            check(selected.toAbsolutePath().normalize().toString().equals(
                    Json.str(configure, "sharedRoot")), "selected path returned");

            post(origin, "/api/register", server.token(),
                    "{\"gtin\":\"00380740000010\",\"name\":\"Stent\",\"manufacturer\":\"Abbott\","
                    + "\"category\":\"Coronary stent\",\"unitPrice\":\"10\",\"par\":\"4\","
                    + "\"notes\":\"\",\"source\":\"MANUAL\"}");
            post(origin, "/api/receive", server.token(),
                    "{\"raw\":\"010038074000001017261130" + "10L1\",\"quantity\":\"5\",\"force\":\"false\"}");

            Map<String, Object> state = get(origin, "/api/state", server.token());
            check(Json.asList(state.get("stock")).size() == 1, "one stock line via api");
            Map<String, Object> history = post(origin, "/api/item-history", server.token(),
                    "{\"gtin\":\"00380740000010\",\"lot\":\"L1\",\"expirationIso\":\"2026-11-30\"}");
            Map<String, Object> historyEvent = Json.asMap(Json.asList(history.get("events")).get(0));
            check("Browser Test Operator".equals(Json.str(historyEvent, "actorDisplayName")),
                    "history resolves registered operator name");
            check(!historyEvent.containsKey("deviceId"), "operator history omits workstation identity");

            Files.write(selected.resolve("events").resolve("late-corrupt.json"),
                    "not-json".getBytes(StandardCharsets.UTF_8));
            Map<String, Object> incomplete = get(origin, "/api/state", server.token());
            check(Boolean.FALSE.equals(incomplete.get("trailComplete")),
                    "poll discovers late corrupt event");
            Map<String, Object> blockedReport = post(origin, "/api/report", server.token(), "{}");
            check(Json.str(blockedReport, "message").contains("report is not ready"),
                    "report reload blocks stale incomplete trail");

            // Missing token is rejected.
            int status = statusOf(origin, "/api/state", null);
            check(status == 400 || status == 403, "missing token rejected: " + status);
        } finally {
            server.stop();
        }
        System.out.println("BrowserServerTest: PASS");
    }

    private static Map<String, Object> get(String origin, String path, String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(origin + path).openConnection();
        c.setRequestMethod("GET");
        if (token != null) c.setRequestProperty("X-Session-Token", token);
        return Json.asMap(Json.parse(read(c)));
    }

    private static Map<String, Object> post(String origin, String path, String token, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(origin + path).openConnection();
        c.setRequestMethod("POST");
        c.setRequestProperty("X-Session-Token", token);
        c.setDoOutput(true);
        try (OutputStream out = c.getOutputStream()) { out.write(body.getBytes(StandardCharsets.UTF_8)); }
        return Json.asMap(Json.parse(read(c)));
    }

    private static int statusOf(String origin, String path, String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(origin + path).openConnection();
        c.setRequestMethod("GET");
        if (token != null) c.setRequestProperty("X-Session-Token", token);
        return c.getResponseCode();
    }

    private static String read(HttpURLConnection c) throws Exception {
        java.io.InputStream in = c.getResponseCode() < 400 ? c.getInputStream() : c.getErrorStream();
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void check(boolean cond, String label) {
        if (!cond) throw new AssertionError("Failed: " + label);
    }
}
