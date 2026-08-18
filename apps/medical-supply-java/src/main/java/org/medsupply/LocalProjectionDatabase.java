package org.medsupply;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.Collections;

/** Disposable workstation-local SQLite projection. Shared events remain authoritative. */
public final class LocalProjectionDatabase {
    public static final int SCHEMA_VERSION = 3;
    private final Path database;
    private boolean healthChecked;

    private enum Health { HEALTHY, CORRUPT, UNAVAILABLE }

    public LocalProjectionDatabase(Path localRoot) {
        this(localRoot, "default-user");
    }

    public LocalProjectionDatabase(Path localRoot, String windowsAccount) {
        String userKey = InventoryLedgerWriter.sha256(
                windowsAccount.toLowerCase(java.util.Locale.ROOT)
                        .getBytes(StandardCharsets.UTF_8)).substring(0, 24);
        this.database = localRoot.resolve("database").resolve("users")
                .resolve(userKey).resolve("medical-supply.db");
    }

    public Path path() { return database; }

    public void synchronize(List<SupplyEvent> events, Projection projection) throws IOException {
        synchronize(events, projection, new ReorderAdvisor.Params(90, 7, 7, 28));
    }

    public void synchronize(List<SupplyEvent> events, Projection projection,
            ReorderAdvisor.Params params) throws IOException {
        try {
            Files.createDirectories(database.getParent());
            Class.forName("org.sqlite.JDBC");
            if (Files.isRegularFile(database) && !healthChecked) {
                Health health = health();
                if (health == Health.CORRUPT) recoverCorruptDatabase();
                if (health == Health.UNAVAILABLE)
                    throw new IOException("The local inventory cache is temporarily unavailable.");
                healthChecked = true;
            }
            try {
                synchronizeOnce(events, projection, params);
            } catch (IncompatibleSchema ex) {
                recoverCorruptDatabase();
                synchronizeOnce(events, projection, params);
            } catch (SQLException ex) {
                if (!definitiveCorruption(ex)) throw ex;
                recoverCorruptDatabase();
                synchronizeOnce(events, projection, params);
            }
        } catch (IOException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IOException("Local inventory search will rebuild automatically", ex);
        }
    }

    private void synchronizeOnce(List<SupplyEvent> events, Projection projection,
            ReorderAdvisor.Params params) throws Exception {
            try (Connection connection = DriverManager.getConnection(
                    "jdbc:sqlite:" + database.toAbsolutePath())) {
                configure(connection);
                migrate(connection);
                String fingerprint = fingerprint(events);
                String projectionKey = projectionKey(fingerprint, params);
                if (projectionKey.equals(metadataValue(connection, "projection_key"))) return;
                connection.setAutoCommit(false);
                try {
                    clearEvents(connection);
                    importEvents(connection, events);
                    replaceProducts(connection, projection.catalog());
                    replaceLots(connection, projection.stock());
                    replaceForecasts(connection, projection, events, params);
                    metadata(connection, "last_synchronized_utc", java.time.Instant.now().toString());
                    metadata(connection, "source_event_count", Integer.toString(events.size()));
                    metadata(connection, "source_fingerprint", fingerprint);
                    metadata(connection, "projection_key", projectionKey);
                    connection.commit();
                } catch (Exception ex) {
                    connection.rollback();
                    throw ex;
                } finally { connection.setAutoCommit(true); }
            }
    }

    private Health health() {
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + database.toAbsolutePath())) {
            try (Statement setup = connection.createStatement()) {
                setup.execute("PRAGMA busy_timeout=5000");
            }
            try (Statement statement = connection.createStatement();
                    ResultSet row = statement.executeQuery("PRAGMA quick_check")) {
                return row.next() && "ok".equalsIgnoreCase(row.getString(1))
                        ? Health.HEALTHY : Health.CORRUPT;
            }
        } catch (SQLException ex) {
            if (definitiveCorruption(ex)) return Health.CORRUPT;
            return Health.UNAVAILABLE;
        }
    }

    private static boolean definitiveCorruption(Throwable error) {
        String message = error.getMessage() == null ? "" : error.getMessage().toLowerCase();
        return message.contains("malformed") || message.contains("not a database")
                || message.contains("corrupt") || message.contains("sqlitenotadb");
    }

    private void recoverCorruptDatabase() throws IOException {
        String suffix = ".unreadable-" + System.currentTimeMillis();
        moveIfPresent(database, database.resolveSibling(database.getFileName() + suffix));
        moveIfPresent(database.resolveSibling(database.getFileName() + "-wal"),
                database.resolveSibling(database.getFileName() + "-wal" + suffix));
        moveIfPresent(database.resolveSibling(database.getFileName() + "-shm"),
                database.resolveSibling(database.getFileName() + "-shm" + suffix));
    }

    private static void moveIfPresent(Path source, Path target) throws IOException {
        if (Files.exists(source)) Files.move(source, target);
    }

    public int eventCount() throws IOException {
        try {
            Class.forName("org.sqlite.JDBC");
            try (Connection connection = DriverManager.getConnection(
                    "jdbc:sqlite:" + database.toAbsolutePath());
                    Statement statement = connection.createStatement();
                    ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM inventory_events")) {
                return rows.next() ? rows.getInt(1) : 0;
            }
        } catch (Exception ex) { throw new IOException(ex); }
    }

    boolean hasEvent(String eventId) throws IOException {
        try {
            Class.forName("org.sqlite.JDBC");
            try (Connection connection = DriverManager.getConnection(
                    "jdbc:sqlite:" + database.toAbsolutePath());
                    PreparedStatement statement = connection.prepareStatement(
                            "SELECT COUNT(*) FROM inventory_events WHERE event_id=?")) {
                statement.setString(1, eventId);
                try (ResultSet rows = statement.executeQuery()) {
                    return rows.next() && rows.getInt(1) == 1;
                }
            }
        } catch (Exception ex) {
            throw new IOException(ex);
        }
    }

    String cachedProjectionKey() throws IOException {
        try (Connection connection = DriverManager.getConnection(
                "jdbc:sqlite:" + database.toAbsolutePath())) {
            return metadataValue(connection, "projection_key");
        } catch (SQLException ex) {
            throw new IOException(ex);
        }
    }

    private static void configure(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("PRAGMA synchronous=NORMAL");
            statement.execute("PRAGMA foreign_keys=ON");
            statement.execute("PRAGMA busy_timeout=5000");
        }
    }

    private static void migrate(Connection connection) throws SQLException, IncompatibleSchema {
        int version = userVersion(connection);
        if (version > SCHEMA_VERSION) throw new IncompatibleSchema();
        if (version == 0) createSchemaV1(connection);
        if (version <= 1) createForecastSchema(connection);
        if (version <= 2) createBacktestSchema(connection);
        if (!schemaV1Present(connection)) throw new IncompatibleSchema();
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA user_version=" + SCHEMA_VERSION);
        }
        metadata(connection, "schema_version", Integer.toString(SCHEMA_VERSION));
    }

    private static void createSchemaV1(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS projection_metadata ("
                    + "key TEXT PRIMARY KEY, value TEXT NOT NULL)");
            statement.execute("CREATE TABLE IF NOT EXISTS inventory_events ("
                    + "event_id TEXT PRIMARY KEY, occurred_utc TEXT NOT NULL, recorded_utc TEXT NOT NULL,"
                    + "event_type TEXT NOT NULL, gtin TEXT, item_key TEXT, lot TEXT, expiration_date TEXT,"
                    + "quantity INTEGER, activity_class TEXT NOT NULL, operator_name TEXT,"
                    + "windows_account TEXT, transaction_id TEXT, payload_json TEXT NOT NULL)");
            statement.execute("CREATE INDEX IF NOT EXISTS ix_events_gtin_time "
                    + "ON inventory_events(gtin, occurred_utc)");
            statement.execute("CREATE INDEX IF NOT EXISTS ix_events_item_time "
                    + "ON inventory_events(item_key, occurred_utc)");
            statement.execute("CREATE INDEX IF NOT EXISTS ix_events_class_time "
                    + "ON inventory_events(activity_class, occurred_utc)");
            statement.execute("CREATE TABLE IF NOT EXISTS products ("
                    + "gtin TEXT PRIMARY KEY, product_key TEXT NOT NULL, name TEXT, manufacturer TEXT,"
                    + "category TEXT, source TEXT, unit_price REAL, par_level INTEGER, active INTEGER)");
            statement.execute("CREATE TABLE IF NOT EXISTS lots ("
                    + "item_key TEXT PRIMARY KEY, inventory_key TEXT NOT NULL, gtin TEXT NOT NULL, lot TEXT,"
                    + "expiration_date TEXT, quantity INTEGER NOT NULL, active INTEGER NOT NULL,"
                    + "disposition TEXT, last_activity_utc TEXT)");
            statement.execute("CREATE INDEX IF NOT EXISTS ix_lots_gtin_active "
                    + "ON lots(gtin, active)");
        }
    }

    private static void createForecastSchema(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS forecast_recommendations ("
                    + "gtin TEXT PRIMARY KEY, model TEXT NOT NULL, model_version TEXT NOT NULL,"
                    + "policy_version TEXT NOT NULL, expected_demand REAL NOT NULL, lower_demand REAL NOT NULL,"
                    + "upper_demand REAL NOT NULL, backtest_error REAL NOT NULL, forecast_bias REAL NOT NULL,"
                    + "fallback_used INTEGER NOT NULL, fallback_reason TEXT, source_fingerprint TEXT NOT NULL)");
        }
    }

    private static void createBacktestSchema(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS forecast_backtests ("
                    + "gtin TEXT NOT NULL, candidate_model TEXT NOT NULL, training_cutoff TEXT NOT NULL,"
                    + "training_days INTEGER NOT NULL, horizon_days INTEGER NOT NULL,"
                    + "predicted_demand REAL NOT NULL, actual_demand REAL NOT NULL,"
                    + "absolute_error REAL NOT NULL, forecast_bias REAL NOT NULL)");
            statement.execute("CREATE INDEX IF NOT EXISTS ix_backtests_gtin_cutoff "
                    + "ON forecast_backtests(gtin, training_cutoff)");
        }
    }

    private static int userVersion(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery("PRAGMA user_version")) {
            return row.next() ? row.getInt(1) : 0;
        }
    }

    private static boolean schemaV1Present(Connection connection) throws SQLException {
        return hasColumns(connection, "inventory_events", new String[] {"event_id", "occurred_utc",
                "recorded_utc", "event_type", "gtin", "item_key", "lot", "expiration_date",
                "quantity", "activity_class", "operator_name", "windows_account",
                "transaction_id", "payload_json"})
                && hasColumns(connection, "products", new String[] {"gtin", "product_key", "name",
                        "manufacturer", "category", "source", "unit_price", "par_level", "active"})
                && hasColumns(connection, "lots", new String[] {"item_key", "inventory_key", "gtin",
                        "lot", "expiration_date", "quantity", "active", "disposition",
                        "last_activity_utc"})
                && hasColumns(connection, "projection_metadata", new String[] {"key", "value"})
                && hasColumns(connection, "forecast_recommendations", new String[] {"gtin", "model",
                        "model_version", "policy_version", "expected_demand", "lower_demand",
                        "upper_demand", "backtest_error", "forecast_bias", "fallback_used",
                        "fallback_reason", "source_fingerprint"})
                && hasColumns(connection, "forecast_backtests", new String[] {"gtin",
                        "candidate_model", "training_cutoff", "training_days", "horizon_days",
                        "predicted_demand", "actual_demand", "absolute_error", "forecast_bias"});
                
    }

    private static boolean hasColumns(Connection connection, String table,
            String[] expected) throws SQLException {
        java.util.Set<String> found = new java.util.HashSet<String>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (rows.next()) found.add(rows.getString("name").toLowerCase(java.util.Locale.ROOT));
        }
        for (String column : expected) if (!found.contains(column)) return false;
        return true;
    }

    private static String metadataValue(Connection connection, String key) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT value FROM projection_metadata WHERE key=?")) {
            statement.setString(1, key);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? row.getString(1) : "";
            }
        }
    }

    private static String fingerprint(List<SupplyEvent> events) {
        List<String> serialized = new ArrayList<String>();
        for (SupplyEvent event : events) serialized.add(SupplyEventJson.write(event));
        Collections.sort(serialized);
        StringBuilder value = new StringBuilder();
        for (String event : serialized) value.append(event);
        return InventoryLedgerWriter.sha256(value.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String projectionKey(String source, ReorderAdvisor.Params params) {
        String value = source + '|' + params.windowDays + '|' + params.leadDays + '|'
                + params.safetyDays + '|' + params.coverageDays + '|'
                + AdaptiveForecastEngine.PACKAGE_VERSION + '|'
                + AdaptiveForecastEngine.POLICY_VERSION;
        return InventoryLedgerWriter.sha256(value.getBytes(StandardCharsets.UTF_8));
    }

    private static void clearEvents(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM inventory_events");
        }
    }

    private static void importEvents(Connection connection, List<SupplyEvent> events)
            throws SQLException {
        String sql = "INSERT OR IGNORE INTO inventory_events "
                + "(event_id,occurred_utc,recorded_utc,event_type,gtin,item_key,lot,expiration_date,"
                + "quantity,activity_class,operator_name,windows_account,transaction_id,payload_json) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (SupplyEvent event : events) {
                statement.setString(1, event.eventId);
                statement.setString(2, event.occurredUtc);
                statement.setString(3, event.recordedUtc);
                statement.setString(4, event.eventType);
                statement.setString(5, event.payload(SupplyEvents.K_GTIN));
                statement.setString(6, event.payload(SupplyEvents.K_ITEM_KEY));
                statement.setString(7, event.payload(SupplyEvents.K_LOT));
                statement.setString(8, event.payload(SupplyEvents.K_EXPIRATION));
                statement.setInt(9, integer(event.payload(SupplyEvents.K_QUANTITY)));
                statement.setString(10, ActivityClassifier.classify(event).name());
                statement.setString(11, event.actorDisplayName);
                statement.setString(12, event.actorWindowsAccount.length() == 0
                        ? event.actor : event.actorWindowsAccount);
                statement.setString(13, event.sessionId);
                statement.setString(14, Json.write(event.payload));
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private static void replaceProducts(Connection connection,
            Map<String, CatalogProduct> products) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM products");
        }
        String sql = "INSERT INTO products (gtin,product_key,name,manufacturer,category,source,"
                + "unit_price,par_level,active) VALUES (?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (CatalogProduct product : products.values()) {
                statement.setString(1, product.gtin);
                statement.setString(2, InventoryLedgerWriter.externalKey(product.gtin));
                statement.setString(3, product.name);
                statement.setString(4, product.manufacturer);
                statement.setString(5, product.category);
                statement.setString(6, product.source);
                statement.setDouble(7, product.unitPrice);
                statement.setInt(8, product.par);
                statement.setInt(9, product.active ? 1 : 0);
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private static void replaceLots(Connection connection, List<StockLine> lots)
            throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM lots");
        }
        String sql = "INSERT INTO lots (item_key,inventory_key,gtin,lot,expiration_date,quantity,"
                + "active,disposition,last_activity_utc) VALUES (?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (StockLine lot : lots) {
                statement.setString(1, lot.itemKey);
                statement.setString(2, InventoryLedgerWriter.externalKey(lot.itemKey));
                statement.setString(3, lot.gtin);
                statement.setString(4, lot.lot);
                statement.setString(5, lot.expirationIso);
                statement.setInt(6, lot.quantity);
                statement.setInt(7, lot.active ? 1 : 0);
                statement.setString(8, lot.disposition);
                statement.setString(9, lot.lastEventUtc);
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private static void replaceForecasts(Connection connection, Projection projection,
            List<SupplyEvent> events, ReorderAdvisor.Params params) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM forecast_recommendations");
            statement.executeUpdate("DELETE FROM forecast_backtests");
        }
        List<DemandForecast> forecasts = DemandForecastService.compute(projection.catalog(),
                projection.stock(), events, java.time.Instant.now(), params);
        String sql = "INSERT INTO forecast_recommendations (gtin,model,model_version,policy_version,"
                + "expected_demand,lower_demand,upper_demand,backtest_error,forecast_bias,fallback_used,"
                + "fallback_reason,source_fingerprint) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)";
        String source = fingerprint(events);
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (DemandForecast forecast : forecasts) {
                statement.setString(1, forecast.gtin);
                statement.setString(2, forecast.forecastModel);
                statement.setString(3, forecast.modelVersion);
                statement.setString(4, forecast.policyVersion);
                statement.setDouble(5, forecast.expectedDemand);
                statement.setDouble(6, forecast.lowerDemandEstimate);
                statement.setDouble(7, forecast.upperDemandEstimate);
                statement.setDouble(8, forecast.backtestError);
                statement.setDouble(9, forecast.forecastBias);
                statement.setInt(10, forecast.fallbackUsed ? 1 : 0);
                statement.setString(11, forecast.fallbackReason);
                statement.setString(12, source);
                statement.addBatch();
            }
            statement.executeBatch();
        }
        String backtestSql = "INSERT INTO forecast_backtests (gtin,candidate_model,training_cutoff,"
                + "training_days,horizon_days,predicted_demand,actual_demand,absolute_error,forecast_bias) "
                + "VALUES (?,?,?,?,?,?,?,?,?)";
        try (PreparedStatement statement = connection.prepareStatement(backtestSql)) {
            for (DemandForecast forecast : forecasts) {
                for (AdaptiveForecastEngine.BacktestResult fold : forecast.backtests) {
                    statement.setString(1, forecast.gtin);
                    statement.setString(2, fold.model);
                    statement.setString(3, fold.trainingCutoff);
                    statement.setInt(4, fold.trainingDays);
                    statement.setInt(5, fold.horizonDays);
                    statement.setDouble(6, fold.predictedDemand);
                    statement.setDouble(7, fold.actualDemand);
                    statement.setDouble(8, fold.absoluteError);
                    statement.setDouble(9, fold.bias);
                    statement.addBatch();
                }
            }
            statement.executeBatch();
        }
    }

    private static void metadata(Connection connection, String key, String value)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT OR REPLACE INTO projection_metadata(key,value) VALUES (?,?)")) {
            statement.setString(1, key);
            statement.setString(2, value);
            statement.executeUpdate();
        }
    }

    private static int integer(String value) {
        try { return Integer.parseInt(value); } catch (RuntimeException ex) { return 0; }
    }

    private static final class IncompatibleSchema extends Exception {
        private static final long serialVersionUID = 1L;
    }
}
