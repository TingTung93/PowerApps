package org.medsupply;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class AppService implements AutoCloseable {
    private final AppConfig config;
    private final AsyncProjectionDatabase localDatabase;
    private GudidClient gudid;
    private EventStore store;
    private UserOnboardingLedger userLedger;
    private Projection projection = Projection.replay(new ArrayList<SupplyEvent>());
    private final List<SupplyEvent> events = new ArrayList<SupplyEvent>();
    private final List<String> errors = new ArrayList<String>();
    private String refreshedUtc = "";
    private String inventoryLedgerWarning = "";
    private InventoryLedgerWriter.Publication publication;
    private PowerAppsInterop.Result interoperability = new PowerAppsInterop.Result();
    private int historyRetentionDays = 730;
    private int historyEntriesPerLot = 50;
    private final Map<String, UdiAssemblySession> udiSessions = new LinkedHashMap<String, UdiAssemblySession>();

    public AppService(AppConfig config, GudidClient gudid) {
        this.config = config;
        this.localDatabase = new AsyncProjectionDatabase(config.localRoot, config.actor);
        this.gudid = gudid;
        if (config.sharedRoot != null && Files.isDirectory(config.sharedRoot)) {
            try { openStore(config.sharedRoot); } catch (IOException ignored) { }
        }
    }

    public boolean configured() {
        return store != null;
    }

    public synchronized void configure(Path root) throws IOException {
        Files.createDirectories(root);
        Path probe = root.resolve(".medsupply-write-probe-" + UUID.randomUUID());
        try { Files.write(probe, new byte[] {1}); } finally { Files.deleteIfExists(probe); }
        openStore(root);
        config.sharedRoot = root.toAbsolutePath().normalize();
        config.save();
    }

    private void openStore(Path root) throws IOException {
        store = new EventStore(root, config.localRoot);
        userLedger = new UserOnboardingLedger(root);
        reload();
    }

    private UserOnboardingLedger.State onboarding() {
        return userLedger == null ? new UserOnboardingLedger.State(config.actor, "", false)
                : userLedger.state(config.actor);
    }

    public synchronized boolean identityRegistered() { return onboarding().displayName.length() > 0; }

    public synchronized void reload() {
        events.clear();
        errors.clear();
        if (store == null) {
            projection = Projection.replay(events);
            return;
        }
        EventStore.RetryResult retried = store.retryPending();
        errors.addAll(retried.errors);
        EventStore.LoadResult loaded = store.loadAll();
        events.addAll(loaded.events);
        errors.addAll(loaded.errors);
        projection = Projection.replay(events);
        if (errors.isEmpty()) {
            interoperability = new PowerAppsInterop().process(store, projection);
            errors.addAll(interoperability.warnings);
            if (interoperability.accepted > 0) {
                EventStore.LoadResult afterCommands = store.loadAll();
                events.clear(); events.addAll(afterCommands.events);
                errors.addAll(afterCommands.errors);
                projection = Projection.replay(events);
            }
        }
        localDatabase.synchronize(events, projection,
                new ReorderAdvisor.Params(config.reorderWindowDays, config.reorderLeadDays,
                        config.reorderSafetyDays, config.reorderCoverageDays));
        historyRetentionDays = 730;
        historyEntriesPerLot = 50;
        for (SupplyEvent event : events) if (SupplyEvents.SHARED_CONFIG_UPDATED.equals(event.eventType)) {
            historyRetentionDays = bounded(event.payload(SupplyEvents.K_HISTORY_RETENTION_DAYS), 730, 1, 3650);
            historyEntriesPerLot = bounded(event.payload(SupplyEvents.K_HISTORY_ENTRIES_PER_LOT), 50, 1, 50);
        }
        for (StockLine line : projection.stock()) {
            if (line.quantity < 0)
                errors.add("Negative inventory detected for " + line.itemKey
                        + "; concurrent removals require audit review.");
        }
        inventoryLedgerWarning = "";
        if (errors.isEmpty()) try {
            publication = new InventoryLedgerWriter().write(store.getSharedRoot(), projection.stock(), events,
                    historyRetentionDays, historyEntriesPerLot, true,
                    new ReorderAdvisor.Params(config.reorderWindowDays, config.reorderLeadDays,
                            config.reorderSafetyDays, config.reorderCoverageDays));
            new CheckpointWriter().write(store.getSharedRoot(), events, projection);
            if (store.pendingCount() == 0) new HistoryBundleWriter().writeClosedMonths(
                    store.getSharedRoot(), events, Instant.now());
        } catch (IOException ex) {
            inventoryLedgerWarning = "Current inventory export was not updated: " + ex.getMessage();
        }
        refreshedUtc = Instant.now().toString();
    }

    public List<StockLine> stock() {
        return projection.stock();
    }

    public Map<String, CatalogProduct> catalog() {
        return projection.catalog();
    }

    public List<String> errors() {
        return new ArrayList<String>(errors);
    }

    public List<SupplyEvent> events() {
        return new ArrayList<SupplyEvent>(events);
    }

    public DashboardMetrics dashboard(Instant now) {
        return InventoryAnalytics.compute(projection.stock(), events, now, config.staleDays);
    }

    public List<ReorderSuggestion> reorder(Instant now) {
        return ReorderAdvisor.advise(projection.catalog(), projection.stock(), events, now,
                new ReorderAdvisor.Params(config.reorderWindowDays, config.reorderLeadDays,
                        config.reorderSafetyDays, config.reorderCoverageDays));
    }

    public synchronized ManagementReport.Result writeManagementReport(Instant now) throws IOException {
        requireConfigured();
        reload();
        if (!errors.isEmpty() || store.pendingCount() > 0)
            throw new BadRequest("The report is not ready because some inventory changes have not finished saving. Try again shortly or ask for help.");
        return ManagementReport.write(store.getSharedRoot().resolve("reports"),
                dashboard(now), reorder(now), stock(), now);
    }

    public SupplyEvents.Identity identity() {
        UserOnboardingLedger.State user = onboarding();
        return new SupplyEvents.Identity(config.deviceId, config.actor, config.activeSessionId,
                user.displayName, user.recordId);
    }

    EventStore store() {
        return store;
    }

    GudidClient gudid() {
        return gudid;
    }

    AppConfig config() {
        return config;
    }

    public synchronized Map<String, Object> snapshot(Instant now) {
        reload();
        Map<String, Object> value = new LinkedHashMap<String, Object>();
        value.put("configured", Boolean.valueOf(store != null));
        value.put("localDatabasePath", localDatabase.path().toString());
        value.put("localDatabaseUpdating", Boolean.valueOf(localDatabase.updating()));
        value.put("localDatabaseWarning", localDatabase.warning());
        value.put("sharedRoot", config.sharedRoot == null ? "" : config.sharedRoot.toString());
        value.put("deviceId", config.deviceId);
        value.put("actor", config.actor);
        UserOnboardingLedger.State onboarding = onboarding();
        value.put("actorDisplayName", onboarding.displayName);
        value.put("identityRegistered", Boolean.valueOf(onboarding.displayName.length() > 0));
        value.put("walkthroughComplete", Boolean.valueOf(onboarding.walkthroughComplete));
        value.put("walkthroughStatus", onboarding.walkthroughStatus);
        value.put("knownUsers", userLedger == null ? new ArrayList<Object>() : userLedger.users());
        value.put("gudidEnabled", Boolean.valueOf(config.gudidEnabled && gudid != null));
        value.put("eventCount", Integer.valueOf(events.size()));
        value.put("pendingCount", Integer.valueOf(store == null ? 0 : store.pendingCount()));
        value.put("trailComplete", Boolean.valueOf(errors.isEmpty()
                && (store == null || store.pendingCount() == 0)));
        value.put("unreadableEventCount", Integer.valueOf(errors.size()));
        value.put("refreshedUtc", refreshedUtc);
        value.put("inventoryLedgerPath", store == null ? ""
                : store.getSharedRoot().resolve(InventoryLedgerWriter.RELATIVE_PATH).toString());
        value.put("inventoryLedgerReady", Boolean.valueOf(store != null && inventoryLedgerWarning.length() == 0
                && Files.isRegularFile(store.getSharedRoot().resolve(InventoryLedgerWriter.RELATIVE_PATH))));
        value.put("inventoryLedgerWarning", inventoryLedgerWarning);
        value.put("integration", integrationMap());
        value.put("historyRetentionDays", Integer.valueOf(historyRetentionDays));
        value.put("historyEntriesPerLot", Integer.valueOf(historyEntriesPerLot));
        value.put("demoMode", Boolean.valueOf(config.demoMode));
        String version = AppService.class.getPackage().getImplementationVersion();
        value.put("applicationVersion", version == null ? "development" : version);
        value.put("reliability", store == null ? new LinkedHashMap<String, Object>()
                : ReliabilityHealth.inspect(store.getSharedRoot(), store.pendingCount(), errors));
        value.put("dashboard", metricsMap(dashboard(now)));
        value.put("stock", stockMaps());
        value.put("catalog", catalogMaps());
        value.put("reorder", reorderMaps(now));
        value.put("settings", settingsMap());
        value.put("errors", new ArrayList<String>(errors));
        value.put("distro", distro());
        return value;
    }

    private List<String> distro() {
        String members = "";
        for (SupplyEvent event : events)
            if (SupplyEvents.DISTRO_UPDATED.equals(event.eventType))
                members = event.payload(SupplyEvents.K_MEMBERS);
        List<String> result = new ArrayList<String>();
        for (String member : members.split("\\n")) if (member.trim().length() > 0) result.add(member.trim());
        return result;
    }

    public synchronized Map<String, Object> updateDistro(String members) throws IOException {
        requireConfigured();
        reload();
        requireCompleteTrail();
        List<String> cleaned = new ArrayList<String>();
        for (String member : (members == null ? "" : members).split("[\\r\\n,;]+")) {
            String value = member.trim();
            if (value.length() == 0) continue;
            if (!value.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))
                throw new BadRequest("Invalid distribution address: " + value);
            if (!cleaned.contains(value)) cleaned.add(value);
        }
        StringBuilder serialized = new StringBuilder();
        for (String value : cleaned) {
            if (serialized.length() > 0) serialized.append('\n');
            serialized.append(value);
        }
        boolean queued = appendEvent(SupplyEvents.distroUpdated(identity(), nowIso(), serialized.toString()));
        reload();
        return ok("Email list saved.", queued);
    }

    private Map<String, Object> settingsMap() {
        Map<String, Object> value = new LinkedHashMap<String, Object>();
        value.put("deviceId", config.deviceId);
        value.put("actor", config.actor);
        value.put("actorDisplayName", onboarding().displayName);
        value.put("gudidEnabled", Boolean.valueOf(config.gudidEnabled));
        value.put("gudidEndpoint", config.gudidEndpoint);
        value.put("reorderWindowDays", Integer.valueOf(config.reorderWindowDays));
        value.put("reorderLeadDays", Integer.valueOf(config.reorderLeadDays));
        value.put("reorderSafetyDays", Integer.valueOf(config.reorderSafetyDays));
        value.put("reorderCoverageDays", Integer.valueOf(config.reorderCoverageDays));
        value.put("staleDays", Integer.valueOf(config.staleDays));
        value.put("scannerMinimumLength", Integer.valueOf(config.scannerMinimumLength));
        value.put("scannerAutoFocus", Boolean.valueOf(config.scannerAutoFocus));
        value.put("scannerSound", Boolean.valueOf(config.scannerSound));
        value.put("scannerAutoSubmit", Boolean.valueOf(config.scannerAutoSubmit));
        value.put("scannerDefaultQuantity", Integer.valueOf(config.scannerDefaultQuantity));
        value.put("gudidAutoRegistration", Boolean.valueOf(config.gudidAutoRegistration));
        value.put("compactMode", Boolean.valueOf(config.compactMode));
        return value;
    }

    public synchronized Map<String, Object> registerIdentity(String displayName) throws IOException {
        String cleaned = displayName == null ? "" : displayName.trim().replaceAll("\\s+", " ");
        if (cleaned.length() < 2) throw new BadRequest("Enter a name with at least 2 characters.");
        if (cleaned.length() > 120) throw new BadRequest("Your name must be 120 characters or fewer.");
        requireConfigured();
        UserOnboardingLedger.State current = onboarding();
        userLedger.append(config.actor, cleaned, current.displayName.length() == 0 ? false : current.walkthroughComplete);
        return ok("Your name has been saved for this Windows account.");
    }

    public synchronized Map<String, Object> completeWalkthrough(boolean skipped) throws IOException {
        requireConfigured();
        UserOnboardingLedger.State current = onboarding();
        if (current.displayName.length() == 0)
            throw new BadRequest("Enter your name before continuing.");
        userLedger.append(config.actor, current.displayName, true, skipped ? "SKIPPED" : "COMPLETED");
        return ok(skipped ? "Walkthrough skipped. You can start it later from Help." : "You're ready to use Medical Supply.");
    }

    public synchronized Map<String, Object> updateSettings(Map<String, String> values)
            throws IOException {
        String deviceId = requiredSetting(values, "deviceId");
        boolean gudidEnabled = Boolean.parseBoolean(setting(values, "gudidEnabled", "true"));
        int reorderWindowDays = intSetting(values, "reorderWindowDays", 30, 365);
        int reorderLeadDays = intSetting(values, "reorderLeadDays", 0, 120);
        int reorderSafetyDays = intSetting(values, "reorderSafetyDays", 0, 120);
        int reorderCoverageDays = intSetting(values, "reorderCoverageDays", 1, 365);
        int staleDays = intSetting(values, "staleDays", 1, 365);
        int scannerMinimumLength = intSetting(values, "scannerMinimumLength", 4, 100);
        boolean scannerAutoFocus = Boolean.parseBoolean(setting(values, "scannerAutoFocus", "true"));
        boolean scannerSound = Boolean.parseBoolean(setting(values, "scannerSound", "true"));
        boolean scannerAutoSubmit = Boolean.parseBoolean(setting(values, "scannerAutoSubmit", "false"));
        int scannerDefaultQuantity = values.containsKey("scannerDefaultQuantity")
                ? intSetting(values, "scannerDefaultQuantity", 1, 9999)
                : config.scannerDefaultQuantity;
        boolean gudidAutoRegistration = Boolean.parseBoolean(setting(values, "gudidAutoRegistration", "true"));
        boolean compactMode = Boolean.parseBoolean(setting(values, "compactMode", "false"));

        config.deviceId = deviceId;
        config.gudidEnabled = gudidEnabled;
        config.reorderWindowDays = reorderWindowDays;
        config.reorderLeadDays = reorderLeadDays;
        config.reorderSafetyDays = reorderSafetyDays;
        config.reorderCoverageDays = reorderCoverageDays;
        config.staleDays = staleDays;
        config.scannerMinimumLength = scannerMinimumLength;
        config.scannerAutoFocus = scannerAutoFocus;
        config.scannerSound = scannerSound;
        config.scannerAutoSubmit = scannerAutoSubmit;
        config.scannerDefaultQuantity = scannerDefaultQuantity;
        config.gudidAutoRegistration = gudidAutoRegistration;
        config.compactMode = compactMode;
        if (config.gudidEnabled && gudid == null) {
            gudid = new GudidClient(config.gudidEndpoint, new HttpsFetcher());
        }
        config.save();
        Map<String, Object> response = ok("Settings saved.");
        response.put("settings", settingsMap());
        return response;
    }

    private static String requiredSetting(Map<String, String> values, String key) {
        String value = setting(values, key, "");
        if (value.length() == 0) throw new BadRequest("Missing " + key + ".");
        return value;
    }

    private static String setting(Map<String, String> values, String key, String fallback) {
        String value = values.get(key);
        return value == null ? fallback : value.trim();
    }

    private static int intSetting(Map<String, String> values, String key, int min, int max) {
        try {
            int value = Integer.parseInt(setting(values, key, ""));
            if (value < min || value > max)
                throw new BadRequest(key + " must be between " + min + " and " + max + ".");
            return value;
        } catch (NumberFormatException ex) {
            throw new BadRequest("Invalid " + key + ".");
        }
    }

    static Map<String, Object> metricsMap(DashboardMetrics m) {
        Map<String, Object> value = new LinkedHashMap<String, Object>();
        value.put("expired", Integer.valueOf(m.expired));
        value.put("expiring7", Integer.valueOf(m.expiring7));
        value.put("expiring30", Integer.valueOf(m.expiring30));
        value.put("outOfStock", Integer.valueOf(m.outOfStock));
        value.put("stale", Integer.valueOf(m.stale));
        value.put("distinctSkus", Integer.valueOf(m.distinctSkus));
        value.put("totalUnits", Integer.valueOf(m.totalUnits));
        value.put("onHandValue", Double.valueOf(m.onHandValue));
        value.put("activeEventsLast7", Integer.valueOf(m.activeEventsLast7));
        return value;
    }

    private List<Object> stockMaps() {
        List<Object> rows = new ArrayList<Object>();
        for (StockLine line : projection.stock()) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("itemKey", line.itemKey);
            row.put("gtin", line.gtin);
            row.put("lot", line.lot);
            row.put("expirationIso", line.expirationIso);
            row.put("barcode", line.barcode);
            row.put("quantity", Integer.valueOf(line.quantity));
            row.put("active", Boolean.valueOf(line.active));
            row.put("disposition", line.disposition);
            row.put("dispositionReason", line.dispositionReason);
            row.put("name", line.name);
            row.put("manufacturer", line.manufacturer);
            row.put("category", line.category);
            row.put("unitPrice", Double.valueOf(line.unitPrice));
            row.put("par", Integer.valueOf(line.par));
            row.put("lastEventUtc", line.lastEventUtc);
            rows.add(row);
        }
        return rows;
    }

    private List<Object> catalogMaps() {
        List<Object> rows = new ArrayList<Object>();
        for (CatalogProduct p : projection.catalog().values()) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("gtin", p.gtin);
            row.put("name", p.name);
            row.put("manufacturer", p.manufacturer);
            row.put("category", p.category);
            row.put("unitPrice", Double.valueOf(p.unitPrice));
            row.put("par", Integer.valueOf(p.par));
            row.put("notes", p.notes);
            row.put("source", p.source);
            row.put("lookupUtc", p.lookupUtc);
            row.put("gudidSuggestion", p.gudidSuggestion);
            row.put("editedFields", p.editedFields);
            row.put("approvedByWindowsAccount", p.approvedByWindowsAccount);
            row.put("definitionEventId", p.definitionEventId);
            row.put("qualityFollowUp", Boolean.valueOf(p.qualityFollowUp));
            row.put("active", Boolean.valueOf(p.active));
            rows.add(row);
        }
        return rows;
    }

    private List<Object> reorderMaps(Instant now) {
        List<Object> rows = new ArrayList<Object>();
        for (ReorderSuggestion s : reorder(now)) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("gtin", s.gtin);
            row.put("name", s.name);
            row.put("onHand", Integer.valueOf(s.onHand));
            row.put("parProvided", Boolean.valueOf(s.parProvided));
            row.put("par", Integer.valueOf(s.par));
            row.put("avgDailyUsage", Double.valueOf(s.avgDailyUsage));
            row.put("reorderPoint", Integer.valueOf(s.reorderPoint));
            row.put("suggestedPar", Integer.valueOf(s.suggestedPar));
            row.put("suggestedOrderQty", Integer.valueOf(s.suggestedOrderQty));
            row.put("estimatedCost", Double.valueOf(s.estimatedCost));
            row.put("needsReorder", Boolean.valueOf(s.needsReorder));
            row.put("insufficientHistory", Boolean.valueOf(s.insufficientHistory));
            row.put("daysOfSupply", Double.valueOf(s.daysOfSupply));
            row.put("estimatedDepletionDate", s.estimatedDepletionDate);
            row.put("suggestedReorderDate", s.suggestedReorderDate);
            row.put("averageDaysBetweenReceipts",
                    Double.valueOf(s.averageDaysBetweenReceipts));
            row.put("confidence", s.confidence);
            row.put("explanation", s.explanation);
            row.put("forecastModel", s.forecastModel);
            row.put("expectedDemand", Double.valueOf(s.expectedDemand));
            row.put("lowerDemandEstimate", Double.valueOf(s.lowerDemandEstimate));
            row.put("upperDemandEstimate", Double.valueOf(s.upperDemandEstimate));
            row.put("backtestError", Double.valueOf(s.backtestError));
            row.put("fallbackUsed", Boolean.valueOf(s.fallbackUsed));
            row.put("fallbackReason", s.fallbackReason);
            rows.add(row);
        }
        return rows;
    }

    public static final class BadRequest extends RuntimeException {
        public BadRequest(String message) {
            super(message);
        }
    }

    private void requireConfigured() {
        if (store == null) throw new BadRequest("Choose the shared inventory folder first.");
    }

    private static String nowIso() {
        return Instant.now().toString();
    }

    public Gs1Scan scan(String raw) {
        return Gs1Parser.parse(raw);
    }

    public synchronized Map<String, Object> assembleUdi(String sessionKey, String symbol,
            boolean completePending, boolean cancel) {
        String key = sessionKey == null || sessionKey.trim().length() == 0 ? "default" : sessionKey.trim();
        UdiAssemblySession session = udiSessions.get(key);
        if (session == null) { session = new UdiAssemblySession(); udiSessions.put(key, session); }
        if (cancel) { session.cancel(); return udiMap(new UdiAssemblySession.Result("CANCELLED", "", "", "", new Gs1Scan())); }
        UdiAssemblySession.Result result = completePending ? session.completePrimaryOnly()
                : session.accept(symbol, System.currentTimeMillis());
        return udiMap(result);
    }

    private static Map<String, Object> udiMap(UdiAssemblySession.Result result) {
        Map<String, Object> value = new LinkedHashMap<String, Object>();
        value.put("status", result.status); value.put("firstSymbol", result.firstSymbol);
        value.put("secondSymbol", result.secondSymbol); value.put("combined", result.combined);
        value.put("gtin", result.parsed.gtin); value.put("lot", result.parsed.lot);
        value.put("expirationIso", result.parsed.expirationIso); value.put("serial", result.parsed.serial);
        value.put("requiresConfirmation", Boolean.valueOf(result.parsed.requiresConfirmation));
        value.put("note", result.parsed.note); return value;
    }

    public synchronized Map<String, Object> receive(String raw, int quantity, boolean force)
            throws IOException {
        requireConfigured();
        reload();
        requireCompleteTrail();
        if (quantity <= 0) throw new BadRequest("Quantity must be greater than zero.");
        if (raw == null || raw.trim().length() < config.scannerMinimumLength)
            throw new BadRequest("Barcode must be at least " + config.scannerMinimumLength
                    + " characters.");
        Gs1Scan parsed = Gs1Parser.parse(raw);
        if (!parsed.success) throw new BadRequest("No GTIN was found in the barcode.");
        CatalogProduct receivingProduct = projection.catalog().get(parsed.gtin);
        if (receivingProduct != null && !receivingProduct.active)
            throw new BadRequest("This catalog product is retired and cannot receive stock.");
        if (!force && receivingProduct == null) {
            Map<String, Object> response = new LinkedHashMap<String, Object>();
            response.put("needsRegistration", Boolean.TRUE);
            response.put("gtin", parsed.gtin);
            response.put("lot", parsed.lot);
            response.put("expirationIso", parsed.expirationIso);
            response.put("barcode", parsed.raw);
            response.put("suggestion", gudidSuggestion(parsed.gtin));
            return response;
        }
        boolean queued = appendEvent(SupplyEvents.stockReceived(identity(), nowIso(),
                parsed.gtin, parsed.lot, parsed.expirationIso, parsed.raw, quantity, parsed.serial));
        reload();
        Map<String, Object> response = ok("Received " + quantity + " of " + parsed.gtin + ".");
        delivery(response, queued);
        response.put("itemKey", parsed.itemKey());
        return response;
    }

    public synchronized Map<String, Object> previewReceive(String raw) throws IOException {
        requireConfigured();
        reload();
        requireCompleteTrail();
        if (raw == null || raw.trim().length() < config.scannerMinimumLength)
            throw new BadRequest("Barcode must be at least " + config.scannerMinimumLength
                    + " characters.");
        Gs1Scan parsed = Gs1Parser.parse(raw);
        if (!parsed.success) throw new BadRequest("No GTIN was found in the barcode.");

        Map<String, Object> response = new LinkedHashMap<String, Object>();
        response.put("gtin", parsed.gtin);
        response.put("lot", parsed.lot);
        response.put("expirationIso", parsed.expirationIso);
        response.put("serial", parsed.serial);
        response.put("barcode", parsed.raw);
        CatalogProduct product = projection.catalog().get(parsed.gtin);
        if (product != null && !product.active)
            throw new BadRequest("This catalog product is retired and cannot receive stock.");
        response.put("registered", Boolean.valueOf(product != null));
        if (product != null) {
            Map<String, Object> catalog = new LinkedHashMap<String, Object>();
            catalog.put("name", product.name);
            catalog.put("manufacturer", product.manufacturer);
            catalog.put("category", product.category);
            catalog.put("source", product.source);
            response.put("catalog", catalog);
        }
        response.put("gudid", gudidSuggestion(parsed.gtin));
        return response;
    }

    public synchronized Map<String, Object> itemHistory(String gtin, String lot,
            String expirationIso) throws IOException {
        requireConfigured();
        String itemKey = ItemKey.of(gtin, lot, expirationIso);
        List<Object> history = new ArrayList<Object>();
        int balance = 0;
        for (SupplyEvent event : events) {
            if (!itemKey.equals(event.payload(SupplyEvents.K_ITEM_KEY))) continue;
            String quantity = event.payload(SupplyEvents.K_QUANTITY);
            String change = "";
            if (SupplyEvents.STOCK_RECEIVED.equals(event.eventType)) {
                int amount = parseInt(quantity, 0);
                balance += amount;
                change = "+" + amount;
            } else if (SupplyEvents.STOCK_PICKED.equals(event.eventType)) {
                int amount = parseInt(quantity, 0);
                balance -= amount;
                change = "-" + amount;
            } else if (SupplyEvents.STOCK_ADJUSTED.equals(event.eventType)) {
                balance = parseInt(quantity, balance);
                change = "Set to " + balance;
            }
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("eventType", event.eventType);
            row.put("occurredUtc", event.occurredUtc);
            String account = event.actorWindowsAccount.length() == 0 ? event.actor : event.actorWindowsAccount;
            row.put("actor", account);
            UserOnboardingLedger.State eventUser = userLedger == null ? null : userLedger.state(account);
            String captured = event.actorDisplayName;
            row.put("actorDisplayName", captured.length() > 0 ? captured
                    : eventUser == null ? "" : eventUser.displayName);
            row.put("identityCaptured", Boolean.valueOf(captured.length() > 0));
            row.put("eventId", event.eventId);
            row.put("change", change);
            row.put("balance", Integer.valueOf(balance));
            row.put("reason", event.payload(SupplyEvents.K_REASON));
            row.put("barcode", event.payload(SupplyEvents.K_BARCODE));
            row.put("serial", event.payload(SupplyEvents.K_SERIAL));
            row.put("disposition", event.payload(SupplyEvents.K_DISPOSITION));
            row.put("supersedesEventId", event.payload(SupplyEvents.K_SUPERSEDES_EVENT_ID));
            history.add(row);
        }
        Map<String, Object> response = new LinkedHashMap<String, Object>();
        response.put("itemKey", itemKey);
        response.put("events", history);
        return response;
    }

    public synchronized Map<String, Object> pick(String gtin, String lot,
            String expirationIso, int quantity) throws IOException {
        return pick(gtin, lot, expirationIso, quantity, "USED");
    }

    public synchronized Map<String, Object> pick(String gtin, String lot,
            String expirationIso, int quantity, String reason) throws IOException {
        requireConfigured();
        reload();
        requireCompleteTrail();
        if (quantity <= 0) throw new BadRequest("Quantity must be greater than zero.");
        StockLine line = findStock(gtin, lot, expirationIso);
        if (line == null || !line.active) throw new BadRequest("This lot is not currently in stock.");
        if (quantity > line.quantity)
            throw new BadRequest("You entered " + quantity + ", but only " + line.quantity + " are in stock.");
        boolean queued = appendEvent(SupplyEvents.stockPicked(identity(), nowIso(), gtin, lot, expirationIso,
                quantity, quantity == line.quantity, removalReason(reason)));
        reload();
        return ok("Removed " + quantity + " from stock.", queued);
    }

    private static String removalReason(String value) {
        try {
            return RemovalReason.parse(value).name();
        } catch (IllegalArgumentException ex) {
            throw new BadRequest(ex.getMessage());
        }
    }

    @Override public void close() { localDatabase.close(); }

    private void requireCompleteTrail() {
        if (!errors.isEmpty() || (store != null && store.pendingCount() > 0))
            throw new BadRequest("This change cannot be saved yet because earlier inventory changes are still being saved. Try again shortly or ask for help.");
    }

    private StockLine findStock(String gtin, String lot, String expirationIso) {
        String key = ItemKey.of(gtin, lot, expirationIso);
        for (StockLine line : projection.stock()) if (key.equals(line.itemKey)) return line;
        return null;
    }

    public synchronized Map<String, Object> adjust(String gtin, String lot,
            String expirationIso, int absoluteQuantity) throws IOException {
        requireConfigured();
        reload();
        requireCompleteTrail();
        if (absoluteQuantity < 0) throw new BadRequest("Quantity cannot be negative.");
        StockLine line = findStock(gtin, lot, expirationIso);
        if (line == null || !line.active) throw new BadRequest("This lot is not currently in stock.");
        boolean queued = appendEvent(SupplyEvents.stockAdjusted(
                identity(), nowIso(), gtin, lot, expirationIso, absoluteQuantity));
        reload();
        return ok("Quantity set to " + absoluteQuantity + ".", queued);
    }

    public synchronized Map<String, Object> archive(String gtin, String lot,
            String expirationIso, String reason) throws IOException {
        requireConfigured();
        reload();
        requireCompleteTrail();
        StockLine line = findStock(gtin, lot, expirationIso);
        if (line == null || !line.active) throw new BadRequest("This lot is not currently in stock.");
        if (reason == null || reason.trim().length() == 0)
            throw new BadRequest("A reason is required.");
        boolean queued = appendEvent(SupplyEvents.stockArchived(
                identity(), nowIso(), gtin, lot, expirationIso, reason.trim()));
        reload();
        return ok("Lot moved out of current inventory.", queued);
    }

    public synchronized Map<String, Object> restore(String gtin, String lot,
            String expirationIso, String reason) throws IOException {
        requireConfigured();
        reload();
        requireCompleteTrail();
        StockLine line = findStock(gtin, lot, expirationIso);
        if (line == null) throw new BadRequest("We could not find that lot.");
        if (line.active) throw new BadRequest("This lot is already in current inventory.");
        boolean queued = appendEvent(SupplyEvents.stockRestored(identity(), nowIso(), gtin, lot,
                expirationIso, reason == null ? "" : reason.trim()));
        reload();
        return ok("Lot returned to current inventory.", queued);
    }

    public synchronized Map<String, Object> archiveExpired(Instant today) throws IOException {
        requireConfigured();
        reload();
        requireCompleteTrail();
        int count = 0;
        boolean queued = false;
        String date = today.toString().substring(0, 10);
        List<StockLine> candidates = new ArrayList<StockLine>(projection.stock());
        try {
            for (StockLine line : candidates) {
                if (line.active && line.expirationIso.length() > 0 && line.expirationIso.compareTo(date) < 0) {
                    queued |= appendEvent(SupplyEvents.stockArchived(identity(), nowIso(), line.gtin, line.lot,
                            line.expirationIso, "Bulk archive: expired inventory"));
                    count++;
                }
            }
        } finally {
            // Reflect every durable prefix even when a later event cannot be accepted locally.
            reload();
        }
        return ok("Moved " + count + " expired lots out of current inventory.", queued);
    }

    public synchronized Map<String, Object> retireProduct(String gtin, String reason) throws IOException {
        requireConfigured();
        reload();
        requireCompleteTrail();
        CatalogProduct product = projection.catalog().get(gtin);
        if (product == null) throw new BadRequest("Catalog product was not found.");
        if (!product.active) throw new BadRequest("Catalog product is already retired.");
        if (reason == null || reason.trim().length() == 0) throw new BadRequest("A reason is required.");
        boolean queued = appendEvent(SupplyEvents.productRetired(identity(), nowIso(), gtin, reason.trim()));
        reload();
        return ok("Product retired.", queued);
    }

    public synchronized Map<String, Object> registerProduct(String gtin, String name,
            String manufacturer, String category, double unitPrice, int par, String notes,
            String source) throws IOException {
        requireConfigured();
        reload();
        requireCompleteTrail();
        if (gtin == null || gtin.trim().length() == 0) throw new BadRequest("GTIN is required.");
        if (name == null || name.trim().length() == 0)
            throw new BadRequest("Product name is required.");
        String normalizedSource = source == null ? "MANUAL" : source.trim().toUpperCase();
        GudidResult verified = null;
        if ("GUDID".equals(normalizedSource)) {
            if (gudid == null || !config.gudidEnabled) throw new BadRequest("The FDA device lookup must be turned on to use FDA information.");
            verified = gudid.lookup(gtin.trim());
            if (verified.lookupFailed || !verified.found)
                throw new BadRequest("The FDA information could not be confirmed. Try the lookup again, or enter the product information yourself.");
            boolean edited = !same(name, verified.suggestedName()) || !same(manufacturer, verified.companyName)
                    || !same(category, verified.suggestedCategory());
            if (edited) normalizedSource = "GUDID_WITH_OPERATOR_EDITS";
        }
        if (!("MANUAL".equals(normalizedSource) || "GUDID".equals(normalizedSource)
                || "GUDID_WITH_OPERATOR_EDITS".equals(normalizedSource) || "IMPORTED".equals(normalizedSource)))
            throw new BadRequest("Product source is invalid.");
        boolean update = projection.catalog().containsKey(gtin);
        if (update && !projection.catalog().get(gtin).active)
            throw new BadRequest("This product is no longer active. Restore it before making changes.");
        SupplyEvent event = update
                ? SupplyEvents.productUpdated(identity(), nowIso(), gtin, name, manufacturer,
                        category, unitPrice, par, notes, normalizedSource)
                : SupplyEvents.productRegistered(identity(), nowIso(), gtin, name, manufacturer,
                        category, unitPrice, par, notes, normalizedSource);
        if (verified != null) {
            event.payload.put(SupplyEvents.K_LOOKUP_UTC, nowIso());
            event.payload.put(SupplyEvents.K_GUDID_SUGGESTION, gudidJson(verified));
            List<String> edited = new ArrayList<String>();
            if (!same(name, verified.suggestedName())) edited.add("name");
            if (!same(manufacturer, verified.companyName)) edited.add("manufacturer");
            if (!same(category, verified.suggestedCategory())) edited.add("category");
            event.payload.put(SupplyEvents.K_EDITED_FIELDS, String.join(",", edited));
        }
        boolean queued = appendEvent(event);
        reload();
        return ok(update ? "Product updated." : "Product registered.", queued);
    }

    public synchronized Map<String, Object> autoRegisterFromGudid(String gtin) throws IOException {
        requireConfigured(); reload(); requireCompleteTrail();
        String clean = gtin == null ? "" : gtin.trim();
        if (!clean.matches("[0-9]{14}")) return outcome("NEEDS_REVIEW", "A valid 14-digit GTIN is required.");
        CatalogProduct existing = projection.catalog().get(clean);
        if (existing != null) return outcome("ALREADY_REGISTERED", "Product is already registered.");
        if (!config.gudidAutoRegistration) return outcome("NEEDS_REVIEW", "Automatic FDA device registration is turned off.");
        if (gudid == null || !config.gudidEnabled) return outcome("LOOKUP_UNAVAILABLE", "FDA device lookup is turned off.");
        GudidResult result = gudid.lookup(clean);
        if (result.lookupFailed) return outcome("LOOKUP_UNAVAILABLE", result.error);
        if (!result.found) return outcome("NEEDS_REVIEW", "No matching device was found in the FDA database.");
        SupplyEvent event = SupplyEvents.productRegistered(identity(), nowIso(), clean,
                result.suggestedName().length() == 0 ? "GTIN " + clean : result.suggestedName(),
                result.companyName, result.suggestedCategory(), 0.0, -1, "", "GUDID");
        event.payload.put(SupplyEvents.K_LOOKUP_UTC, nowIso());
        event.payload.put(SupplyEvents.K_GUDID_SUGGESTION, gudidJson(result));
        appendEvent(event); reload();
        Map<String, Object> response = outcome("AUTO_REGISTERED", "Product added using information from the FDA device database.");
        response.put("qualityFollowUp", Boolean.valueOf(projection.catalog().get(clean).qualityFollowUp));
        return response;
    }

    public synchronized Map<String, Object> changeDisposition(String gtin, String lot,
            String expirationIso, String disposition, String reason) throws IOException {
        requireConfigured(); reload(); requireCompleteTrail();
        StockLine line = findStock(gtin, lot, expirationIso);
        if (line == null) throw new BadRequest("We could not find that lot.");
        String normalized = disposition == null ? "" : disposition.trim().toUpperCase();
        if (!("AVAILABLE".equals(normalized) || "QUARANTINED".equals(normalized)
                || "RECALLED".equals(normalized) || "EXPIRED".equals(normalized)
                || "DAMAGED".equals(normalized) || "PENDING_REVIEW".equals(normalized)
                || "ISSUED_CONSUMED".equals(normalized) || "ARCHIVED".equals(normalized)
                || "DESTROYED".equals(normalized) || "WASTED".equals(normalized)))
            throw new BadRequest("Choose what happened to this lot.");
        if (reason == null || reason.trim().length() == 0) throw new BadRequest("A reason is required.");
        boolean queued = appendEvent(SupplyEvents.dispositionChanged(identity(), nowIso(), gtin, lot,
                expirationIso, normalized, reason.trim()));
        reload(); return ok("Disposition changed to " + normalized.replace('_', ' ') + ".", queued);
    }

    public synchronized Map<String, Object> correct(String gtin, String lot, String expirationIso,
            int quantity, String eventId, String reason) throws IOException {
        requireConfigured(); reload(); requireCompleteTrail();
        if (quantity < 0) throw new BadRequest("Quantity cannot be negative.");
        if (findStock(gtin, lot, expirationIso) == null) throw new BadRequest("We could not find that lot.");
        SupplyEvent original = null;
        for (SupplyEvent candidate : events) if (candidate.eventId.equals(eventId)) original = candidate;
        if (original == null) throw new BadRequest("We could not find the change you want to correct.");
        if (!ItemKey.of(gtin, lot, expirationIso).equals(original.payload(SupplyEvents.K_ITEM_KEY)))
            throw new BadRequest("That change belongs to a different lot.");
        if (reason == null || reason.trim().length() == 0) throw new BadRequest("A correction reason is required.");
        boolean queued = appendEvent(SupplyEvents.corrected(identity(), nowIso(), gtin, lot,
                expirationIso, quantity, eventId, reason.trim()));
        reload(); return ok("Correction saved. The original entry is kept for the inventory record.", queued);
    }

    public synchronized Map<String, Object> updateSharedHistorySettings(int retentionDays,
            int entriesPerLot) throws IOException {
        requireConfigured(); reload(); requireCompleteTrail();
        if (retentionDays < 1 || retentionDays > 3650) throw new BadRequest("Retention must be 1 to 3650 days.");
        if (entriesPerLot < 1 || entriesPerLot > 50) throw new BadRequest("History entries per lot must be 1 to 50.");
        boolean queued = appendEvent(SupplyEvents.sharedConfigUpdated(identity(), nowIso(), retentionDays, entriesPerLot));
        reload(); return ok("Shared history policy saved.", queued);
    }

    public synchronized Map<String, Object> republishProjection() {
        requireConfigured(); reload();
        if (!errors.isEmpty()) throw new BadRequest("The inventory files cannot be refreshed because some saved changes could not be read. Ask for help.");
        return ok("Inventory files refreshed.");
    }

    private Map<String, Object> gudidSuggestion(String gtin) {
        if (gudid == null || !config.gudidEnabled) return new LinkedHashMap<String, Object>();
        GudidResult result = gudid.lookup(gtin);
        Map<String, Object> value = new LinkedHashMap<String, Object>();
        value.put("found", Boolean.valueOf(result.found));
        value.put("lookupFailed", Boolean.valueOf(result.lookupFailed));
        value.put("error", result.error);
        value.put("name", result.suggestedName());
        value.put("manufacturer", result.companyName);
        value.put("category", result.suggestedCategory());
        value.put("brandName", result.brandName);
        value.put("companyName", result.companyName);
        value.put("deviceDescription", result.deviceDescription);
        value.put("versionModelNumber", result.versionModelNumber);
        value.put("catalogNumber", result.catalogNumber);
        value.put("gmdnTerms", new java.util.ArrayList<String>(result.gmdnTerms));
        return value;
    }

    public Map<String, Object> lookupGudid(String gtin) {
        Map<String, Object> response = new LinkedHashMap<String, Object>();
        if (gudid == null || !config.gudidEnabled) {
            response.put("enabled", Boolean.FALSE);
            return response;
        }
        GudidResult result = gudid.lookup(gtin);
        response.put("enabled", Boolean.TRUE);
        response.put("found", Boolean.valueOf(result.found));
        response.put("lookupFailed", Boolean.valueOf(result.lookupFailed));
        response.put("error", result.error);
        response.put("name", result.suggestedName());
        response.put("manufacturer", result.companyName);
        response.put("category", result.suggestedCategory());
        response.put("brandName", result.brandName);
        response.put("companyName", result.companyName);
        response.put("deviceDescription", result.deviceDescription);
        response.put("versionModelNumber", result.versionModelNumber);
        response.put("catalogNumber", result.catalogNumber);
        response.put("gmdnTerms", new java.util.ArrayList<String>(result.gmdnTerms));
        return response;
    }

    public synchronized Map<String, Object> sessionSummary() {
        Map<String, Object> response = new LinkedHashMap<String, Object>();
        int received = 0, issued = 0, adjustments = 0;
        List<Object> receipts = new ArrayList<Object>();
        for (SupplyEvent event : events) {
            if (!config.activeSessionId.equals(event.sessionId)) continue;
            int quantity = parseInt(event.payload(SupplyEvents.K_QUANTITY), 0);
            if (SupplyEvents.STOCK_RECEIVED.equals(event.eventType)) received += quantity;
            if (SupplyEvents.STOCK_PICKED.equals(event.eventType)) issued += quantity;
            if (SupplyEvents.STOCK_ADJUSTED.equals(event.eventType)
                    || SupplyEvents.STOCK_CORRECTED.equals(event.eventType)) adjustments++;
            Map<String, Object> receipt = new LinkedHashMap<String, Object>();
            receipt.put("eventId", event.eventId); receipt.put("eventType", event.eventType);
            receipt.put("occurredUtc", event.occurredUtc);
            receipt.put("gtin", event.payload(SupplyEvents.K_GTIN));
            receipt.put("lot", event.payload(SupplyEvents.K_LOT));
            receipt.put("expirationIso", event.payload(SupplyEvents.K_EXPIRATION));
            receipt.put("quantity", Integer.valueOf(quantity)); receipts.add(receipt);
        }
        response.put("receivedUnits", Integer.valueOf(received));
        response.put("issuedUnits", Integer.valueOf(issued));
        response.put("adjustments", Integer.valueOf(adjustments));
        response.put("pendingWrites", Integer.valueOf(store == null ? 0 : store.pendingCount()));
        response.put("auditErrors", Integer.valueOf(errors.size()));
        response.put("receipts", receipts);
        return response;
    }

    private Map<String, Object> integrationMap() {
        Map<String, Object> value = new LinkedHashMap<String, Object>();
        value.put("configured", Boolean.valueOf(store != null));
        value.put("status", "NOT_CONFIGURED");
        if (store == null) return value;
        Path root = store.getSharedRoot();
        value.put("activePath", root.resolve(InventoryLedgerWriter.RELATIVE_PATH).toString());
        value.put("inactivePath", root.resolve(InventoryLedgerWriter.INACTIVE_RELATIVE_PATH).toString());
        value.put("historyPath", root.resolve(InventoryLedgerWriter.HISTORY_RELATIVE_PATH).toString());
        value.put("productsPath", root.resolve(AnalyticsExportWriter.PRODUCTS).toString());
        value.put("lotsPath", root.resolve(AnalyticsExportWriter.LOTS).toString());
        value.put("activityPath", root.resolve(AnalyticsExportWriter.ACTIVITY).toString());
        value.put("snapshotPath", root.resolve(AnalyticsExportWriter.SNAPSHOT).toString());
        value.put("reorderPath", root.resolve(AnalyticsExportWriter.REORDER).toString());
        value.put("forecastPath", root.resolve(AnalyticsExportWriter.FORECAST).toString());
        value.put("backtestPath", root.resolve(AnalyticsExportWriter.BACKTEST).toString());
        value.put("commandInboxPath", root.resolve(PowerAppsInterop.INBOX).toString());
        value.put("receiptPath", root.resolve(PowerAppsInterop.ROOT).resolve("receipts").toString());
        value.put("commandsAccepted", Integer.valueOf(interoperability.accepted));
        value.put("commandsRejected", Integer.valueOf(interoperability.rejected));
        if (publication != null) {
            value.put("activeRows", Integer.valueOf(publication.activeRows));
            value.put("inactiveRows", Integer.valueOf(publication.inactiveRows));
            value.put("historyRows", Integer.valueOf(publication.historyRows));
            if (publication.analytics != null) {
                value.put("productRows", Integer.valueOf(publication.analytics.products));
                value.put("lotRows", Integer.valueOf(publication.analytics.lots));
                value.put("activityRows", Integer.valueOf(publication.analytics.activities));
                value.put("snapshotRows", Integer.valueOf(publication.analytics.snapshotRows));
                value.put("reorderRows", Integer.valueOf(publication.analytics.recommendations));
                value.put("forecastRows", Integer.valueOf(publication.analytics.forecasts));
                value.put("backtestRows", Integer.valueOf(publication.analytics.backtests));
            }
            value.put("checksum", publication.checksum);
            value.put("maximumEventUtc", publication.maximumEventUtc);
            value.put("status", "PUBLISHED_LOCALLY");
        }
        Path ack = root.resolve("exports").resolve("power-automate-acknowledgment.json");
        if (Files.isRegularFile(ack)) try {
            Map<String, Object> reported = Json.asMap(Json.parse(new String(Files.readAllBytes(ack),
                    java.nio.charset.StandardCharsets.UTF_8)));
            value.put("acknowledgment", reported);
            String checksum = Json.str(reported, "projectionChecksum");
            value.put("status", publication != null && publication.checksum.equals(checksum)
                    ? "EXTERNALLY_REPORTED_SUCCESS" : "EXTERNAL_STATUS_STALE");
        } catch (Exception ex) { value.put("acknowledgmentError", "Acknowledgment could not be read."); }
        return value;
    }

    private static Map<String, Object> outcome(String outcome, String message) {
        Map<String, Object> response = new LinkedHashMap<String, Object>();
        response.put("ok", Boolean.valueOf("AUTO_REGISTERED".equals(outcome)
                || "ALREADY_REGISTERED".equals(outcome)));
        response.put("outcome", outcome); response.put("message", message == null ? "" : message);
        return response;
    }

    private static String gudidJson(GudidResult result) {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("name", result.suggestedName()); data.put("manufacturer", result.companyName);
        data.put("category", result.suggestedCategory()); data.put("brandName", result.brandName);
        data.put("versionModelNumber", result.versionModelNumber); data.put("catalogNumber", result.catalogNumber);
        return Json.write(data);
    }

    private static int bounded(String value, int fallback, int min, int max) {
        try { return Math.max(min, Math.min(max, Integer.parseInt(value))); }
        catch (Exception ex) { return fallback; }
    }

    private static boolean same(String left, String right) {
        return (left == null ? "" : left.trim()).equals(right == null ? "" : right.trim());
    }

    private static int parseInt(String value, int fallback) {
        try { return Integer.parseInt(value); }
        catch (NumberFormatException ex) { return fallback; }
    }

    private static Map<String, Object> ok(String message) {
        Map<String, Object> response = new LinkedHashMap<String, Object>();
        response.put("ok", Boolean.TRUE);
        response.put("message", message);
        return response;
    }

    private static Map<String, Object> ok(String message, boolean queued) {
        Map<String, Object> response = ok(message);
        delivery(response, queued);
        return response;
    }

    private static void delivery(Map<String, Object> response, boolean queued) {
        response.put("queued", Boolean.valueOf(queued));
        if (queued) response.put("message", response.get("message")
                + " It is saved on this computer and will update the shared folder when it is available.");
    }

    private boolean appendEvent(SupplyEvent event) throws IOException {
        Path result = store.append(event);
        return result.getFileName().toString().endsWith(".tmp");
    }
}
