package org.medsupply;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.awt.Desktop;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JFileChooser;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;

public final class BrowserServer {
    private final AppService service;
    private final AppConfig config;
    private final FolderPicker folderPicker;
    private final String token = UUID.randomUUID().toString() + UUID.randomUUID().toString();
    private final CountDownLatch stopped = new CountDownLatch(1);
    private HttpServer server;
    private String origin;
    private JFrame controlWindow;

    public BrowserServer(AppService service, AppConfig config) {
        this(service, config, new NativeFolderPicker());
    }

    BrowserServer(AppService service, AppConfig config, FolderPicker folderPicker) {
        this.service = service;
        this.config = config;
        this.folderPicker = folderPicker;
    }

    interface FolderPicker {
        Path choose(Path initialFolder) throws IOException;
    }

    public String token() {
        return token;
    }

    public String start() throws IOException {
        InetAddress loopback = InetAddress.getByName("127.0.0.1");
        server = HttpServer.create(new InetSocketAddress(loopback, 0), 0);
        origin = "http://127.0.0.1:" + server.getAddress().getPort();
        server.createContext("/api/", new ApiHandler());
        server.createContext("/", new StaticHandler());
        server.setExecutor(Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "medsupply-http");
            thread.setDaemon(true);
            return thread;
        }));
        server.start();
        return origin;
    }

    public void startAndOpen() throws Exception {
        start();
        URI uri = URI.create(origin + "/");
        System.out.println("Medical Supply UI: " + uri);
        if (Boolean.getBoolean("medsupply.noDesktop")) {
            // Automated/smoke runs attach a browser explicitly.
        } else if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            showControlWindow(uri);
            try {
                Desktop.getDesktop().browse(uri);
            } catch (IOException ex) {
                stop();
                throw ex;
            }
        } else {
            stop();
            throw new IOException("No supported system browser was found. Run with --classic-ui.");
        }
        stopped.await();
    }

    public synchronized void stop() {
        if (server != null) server.stop(0);
        server = null;
        service.close();
        JFrame window = controlWindow;
        controlWindow = null;
        if (window != null) {
            if (SwingUtilities.isEventDispatchThread()) {
                window.dispose();
            } else {
                SwingUtilities.invokeLater(window::dispose);
            }
        }
        stopped.countDown();
    }

    private void showControlWindow(URI uri) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JFrame window = new JFrame("Medical Supply Tracking");
            window.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            window.addWindowListener(new WindowAdapter() {
                public void windowClosing(WindowEvent event) {
                    stop();
                }
            });

            JLabel status = new JLabel("Medical Supply is running. Close this window to stop the app.");
            JTextField address = new JTextField(uri.toString());
            address.setEditable(false);
            address.setCaretPosition(0);

            JButton open = new JButton("Open browser");
            open.addActionListener(event -> {
                try {
                    Desktop.getDesktop().browse(uri);
                } catch (IOException ex) {
                    status.setText("Could not open the browser: " + ex.getMessage());
                }
            });
            JButton stopButton = new JButton("Stop app");
            stopButton.addActionListener(event -> stop());

            JPanel buttons = new JPanel();
            buttons.add(open);
            buttons.add(stopButton);
            JPanel content = new JPanel(new BorderLayout(8, 8));
            content.setBorder(javax.swing.BorderFactory.createEmptyBorder(14, 14, 14, 14));
            content.add(status, BorderLayout.NORTH);
            content.add(address, BorderLayout.CENTER);
            content.add(buttons, BorderLayout.SOUTH);
            window.setContentPane(content);
            window.setMinimumSize(new Dimension(500, 150));
            window.pack();
            window.setLocationByPlatform(true);
            controlWindow = window;
            window.setVisible(true);
        });
    }

    private Map<String, Object> route(String path, String method, Map<String, String> body) throws IOException {
        Instant now = Instant.now();
        if ("/api/state".equals(path) && "GET".equals(method)) {
            return service.snapshot(now);
        }
        if ("/api/identity/register".equals(path))
            return service.registerIdentity(required(body, "displayName"));
        if ("/api/onboarding/complete".equals(path))
            return service.completeWalkthrough("true".equalsIgnoreCase(value(body, "skipped", "false")));
        if ("/api/shutdown".equals(path)) {
            new Thread(() -> {
                try { Thread.sleep(100L); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
                stop();
            }, "medsupply-shutdown").start();
            return message("Shutting down.");
        }
        if (!service.identityRegistered() && !"/api/choose-folder".equals(path))
            throw new AppService.BadRequest("Enter your name before using Medical Supply.");
        if ("/api/choose-folder".equals(path)) {
            Path selected = folderPicker.choose(config.sharedRoot);
            if (selected == null) {
                Map<String, Object> response = message("Folder selection cancelled.");
                response.put("cancelled", Boolean.TRUE);
                return response;
            }
            service.configure(selected);
            Map<String, Object> response = message("Shared inventory folder connected.");
            response.put("sharedRoot", config.sharedRoot.toString());
            return response;
        }
        if ("/api/preview-receive".equals(path)) {
            return service.previewReceive(required(body, "raw"));
        }
        if ("/api/udi/assemble".equals(path)) return service.assembleUdi(value(body, "sessionKey", "default"),
                value(body, "symbol", ""), "true".equalsIgnoreCase(value(body, "completePending", "false")),
                "true".equalsIgnoreCase(value(body, "cancel", "false")));
        if ("/api/item-history".equals(path)) {
            return service.itemHistory(required(body, "gtin"), value(body, "lot", ""),
                    value(body, "expirationIso", ""));
        }
        if ("/api/settings".equals(path)) {
            return service.updateSettings(body);
        }
        if ("/api/shared-history-settings".equals(path))
            return service.updateSharedHistorySettings(intValue(body, "historyRetentionDays", 730),
                    intValue(body, "historyEntriesPerLot", 50));
        if ("/api/distro".equals(path)) return service.updateDistro(value(body, "members", ""));
        if ("/api/receive".equals(path)) {
            return service.receive(required(body, "raw"), intValue(body, "quantity", 1),
                    "true".equalsIgnoreCase(value(body, "force", "false")));
        }
        if ("/api/pick".equals(path)) {
            return service.pick(required(body, "gtin"), value(body, "lot", ""),
                    value(body, "expirationIso", ""), intValue(body, "quantity", 1),
                    required(body, "reason"));
        }
        if ("/api/adjust".equals(path)) {
            return service.adjust(required(body, "gtin"), value(body, "lot", ""),
                    value(body, "expirationIso", ""), intValue(body, "quantity", 0));
        }
        if ("/api/archive".equals(path)) {
            return service.archive(required(body, "gtin"), value(body, "lot", ""),
                    value(body, "expirationIso", ""), required(body, "reason"));
        }
        if ("/api/restore".equals(path)) {
            return service.restore(required(body, "gtin"), value(body, "lot", ""),
                    value(body, "expirationIso", ""), value(body, "reason", "Restored by operator"));
        }
        if ("/api/disposition".equals(path))
            return service.changeDisposition(required(body, "gtin"), value(body, "lot", ""),
                    value(body, "expirationIso", ""), required(body, "disposition"), required(body, "reason"));
        if ("/api/correct".equals(path))
            return service.correct(required(body, "gtin"), value(body, "lot", ""),
                    value(body, "expirationIso", ""), intValue(body, "quantity", 0),
                    required(body, "eventId"), required(body, "reason"));
        if ("/api/archive-expired".equals(path)) return service.archiveExpired(now);
        if ("/api/retire-product".equals(path))
            return service.retireProduct(required(body, "gtin"), required(body, "reason"));
        if ("/api/register".equals(path)) {
            return service.registerProduct(required(body, "gtin"), required(body, "name"),
                    value(body, "manufacturer", ""), value(body, "category", ""),
                    doubleValue(body, "unitPrice"), intValue(body, "par", -1),
                    value(body, "notes", ""), value(body, "source", "MANUAL"));
        }
        if ("/api/gudid".equals(path)) {
            return service.lookupGudid(required(body, "gtin"));
        }
        if ("/api/gudid/auto-register".equals(path))
            return service.autoRegisterFromGudid(required(body, "gtin"));
        if ("/api/integration/republish".equals(path)) return service.republishProjection();
        if ("/api/session-summary".equals(path)) return service.sessionSummary();
        if ("/api/report".equals(path)) {
            ManagementReport.Result result = service.writeManagementReport(now);
            Map<String, Object> response = message("Report created.");
            response.put("htmlFile", result.html.getFileName().toString());
            response.put("csvFile", result.csv.getFileName().toString());
            response.put("pdfFile", result.pdf.getFileName().toString());
            return response;
        }
        return null;
    }

    private final class ApiHandler implements HttpHandler {
        public void handle(HttpExchange exchange) throws IOException {
            try {
                secure(exchange);
                Map<String, String> body = "GET".equals(exchange.getRequestMethod())
                        ? new LinkedHashMap<String, String>() : body(exchange);
                Map<String, Object> response = route(exchange.getRequestURI().getPath(),
                        exchange.getRequestMethod(), body);
                if (response == null) { send(exchange, 404, message("Not found.")); return; }
                send(exchange, 200, response);
            } catch (AppService.BadRequest ex) {
                send(exchange, 400, message(ex.getMessage()));
            } catch (Exception ex) {
                send(exchange, 500, message("Medical Supply could not finish that action. " + ex.getMessage()));
            }
        }

        private void secure(HttpExchange exchange) {
            String supplied = exchange.getRequestHeaders().getFirst("X-Session-Token");
            if (!token.equals(supplied)) throw new AppService.BadRequest("Invalid local session token.");
            String requestOrigin = exchange.getRequestHeaders().getFirst("Origin");
            if (requestOrigin != null && !origin.equals(requestOrigin))
                throw new AppService.BadRequest("Invalid request origin.");
        }
    }

    private final class StaticHandler implements HttpHandler {
        public void handle(HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();
            if ("/".equals(path)) path = "/index.html";
            if (path.contains("..")) { exchange.sendResponseHeaders(404, -1); return; }
            byte[] bytes = resource("/web" + path);
            if (bytes == null) { exchange.sendResponseHeaders(404, -1); return; }
            if ("/index.html".equals(path)) {
                bytes = new String(bytes, StandardCharsets.UTF_8)
                        .replace("__SESSION_TOKEN__", token).getBytes(StandardCharsets.UTF_8);
            }
            Headers headers = exchange.getResponseHeaders();
            headers.set("Content-Type", contentType(path));
            headers.set("X-Content-Type-Options", "nosniff");
            headers.set("Cache-Control", "no-store");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        }
    }

    private static byte[] resource(String name) throws IOException {
        InputStream in = BrowserServer.class.getResourceAsStream(name);
        if (in == null) return null;
        try { return readBounded(in, 5 * 1024 * 1024); } finally { in.close(); }
    }

    private static Map<String, String> body(HttpExchange exchange) throws IOException {
        byte[] bytes = readBounded(exchange.getRequestBody(), 1024 * 1024);
        Map<String, Object> parsed = Json.asMap(Json.parse(new String(bytes, StandardCharsets.UTF_8)));
        Map<String, String> flat = new LinkedHashMap<String, String>();
        for (Map.Entry<String, Object> entry : parsed.entrySet()) flat.put(entry.getKey(), Json.str(parsed, entry.getKey()));
        return flat;
    }

    private static void send(HttpExchange exchange, int status, Map<String, Object> value) throws IOException {
        byte[] bytes = Json.write(value).getBytes(StandardCharsets.UTF_8);
        Headers headers = exchange.getResponseHeaders();
        headers.set("Content-Type", "application/json; charset=utf-8");
        headers.set("Cache-Control", "no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static byte[] readBounded(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = in.read(buffer)) >= 0) {
            total += read;
            if (total > limit) throw new IOException("Input exceeds limit.");
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static String contentType(String path) {
        if (path.endsWith(".html")) return "text/html; charset=utf-8";
        if (path.endsWith(".js")) return "text/javascript; charset=utf-8";
        if (path.endsWith(".css")) return "text/css; charset=utf-8";
        return "application/octet-stream";
    }

    private static Map<String, Object> message(String text) {
        Map<String, Object> response = new LinkedHashMap<String, Object>();
        response.put("message", text);
        return response;
    }

    private static String required(Map<String, String> values, String key) {
        String value = values.get(key);
        if (value == null || value.trim().length() == 0) throw new AppService.BadRequest("Missing " + key + ".");
        return value.trim();
    }

    private static String value(Map<String, String> values, String key, String fallback) {
        String value = values.get(key);
        return value == null ? fallback : value.trim();
    }

    private static int intValue(Map<String, String> values, String key, int fallback) {
        try { return Integer.parseInt(value(values, key, String.valueOf(fallback))); }
        catch (NumberFormatException ex) { throw new AppService.BadRequest("Invalid " + key + "."); }
    }

    private static double doubleValue(Map<String, String> values, String key) {
        try { return Double.parseDouble(value(values, key, "0")); }
        catch (NumberFormatException ex) { throw new AppService.BadRequest("Invalid " + key + "."); }
    }

    private static final class NativeFolderPicker implements FolderPicker {
        public Path choose(Path initialFolder) throws IOException {
            if (GraphicsEnvironment.isHeadless()) {
                throw new AppService.BadRequest(
                        "The folder picker is unavailable in headless mode. Use the classic UI.");
            }
            if (System.getProperty("os.name", "").toLowerCase(Locale.ENGLISH).contains("windows")) {
                return chooseWithWindowsShell(initialFolder);
            }
            return chooseWithSwing(initialFolder);
        }

        private Path chooseWithWindowsShell(Path initialFolder) throws IOException {
            String initial = initialFolder == null ? "" : initialFolder.toAbsolutePath().toString();
            String script = "$ProgressPreference='SilentlyContinue';"
                    + "[Console]::OutputEncoding=New-Object System.Text.UTF8Encoding($false);"
                    + "$shell=New-Object -ComObject Shell.Application;"
                    + "$folder=$shell.BrowseForFolder(0,'Select synchronized OneDrive folder',65,'"
                    + initial.replace("'", "''") + "');"
                    + "if($folder){$bytes=[Text.Encoding]::UTF8.GetBytes($folder.Self.Path);"
                    + "[Console]::Out.Write('MEDSUPPLY_PATH_BASE64:'+([Convert]::ToBase64String($bytes)))}";
            String encoded = Base64.getEncoder().encodeToString(
                    script.getBytes(StandardCharsets.UTF_16LE));
            Process process = new ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-STA", "-EncodedCommand", encoded)
                    .redirectErrorStream(true)
                    .start();
            String output;
            try (InputStream input = process.getInputStream()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[1024];
                int count;
                while ((count = input.read(buffer)) >= 0) {
                    bytes.write(buffer, 0, count);
                }
                output = new String(bytes.toByteArray(), StandardCharsets.UTF_8).trim();
            }
            try {
                int exitCode = process.waitFor();
                if (exitCode != 0) {
                    throw new IOException("Windows folder picker failed: " + output);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IOException("Folder selection was interrupted.", ex);
            }
            return parseWindowsPickerOutput(output);
        }

        private Path chooseWithSwing(Path initialFolder) throws IOException {
            AtomicReference<Path> selected = new AtomicReference<Path>();
            AtomicReference<RuntimeException> failure = new AtomicReference<RuntimeException>();
            try {
                SwingUtilities.invokeAndWait(() -> {
                    try {
                        JFileChooser chooser = initialFolder == null
                                ? new JFileChooser() : new JFileChooser(initialFolder.toFile());
                        chooser.setDialogTitle("Select synchronized OneDrive folder");
                        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
                        chooser.setAcceptAllFileFilterUsed(false);
                        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                            selected.set(chooser.getSelectedFile().toPath());
                        }
                    } catch (RuntimeException ex) {
                        failure.set(ex);
                    }
                });
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IOException("Folder selection was interrupted.", ex);
            } catch (java.lang.reflect.InvocationTargetException ex) {
                throw new IOException("Folder picker failed.", ex.getCause());
            }
            if (failure.get() != null) throw new IOException("Folder picker failed.", failure.get());
            return selected.get();
        }
    }

    static Path parseWindowsPickerOutput(String output) throws IOException {
        String marker = "MEDSUPPLY_PATH_BASE64:";
        int start = output == null ? -1 : output.indexOf(marker);
        if (start < 0) return null;
        start += marker.length();
        int end = start;
        while (end < output.length()) {
            char value = output.charAt(end);
            if (!(value >= 'A' && value <= 'Z') && !(value >= 'a' && value <= 'z')
                    && !(value >= '0' && value <= '9') && value != '+' && value != '/' && value != '=') break;
            end++;
        }
        if (end == start) throw new IOException("Windows folder picker returned an invalid folder.");
        try {
            String selected = new String(Base64.getDecoder().decode(output.substring(start, end)), StandardCharsets.UTF_8);
            return Paths.get(selected);
        } catch (RuntimeException ex) {
            throw new IOException("Windows folder picker returned an invalid folder.", ex);
        }
    }
}
