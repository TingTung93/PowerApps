package org.medsupply;

public final class SupplyEvents {
    private SupplyEvents() {}

    public static final String PRODUCT_REGISTERED = "PRODUCT_REGISTERED";
    public static final String PRODUCT_UPDATED = "PRODUCT_UPDATED";
    public static final String PRODUCT_RETIRED = "PRODUCT_RETIRED";
    public static final String STOCK_RECEIVED = "STOCK_RECEIVED";
    public static final String STOCK_PICKED = "STOCK_PICKED";
    public static final String STOCK_ADJUSTED = "STOCK_ADJUSTED";
    public static final String STOCK_ARCHIVED = "STOCK_ARCHIVED";
    public static final String STOCK_VOIDED = "STOCK_VOIDED";
    public static final String STOCK_RESTORED = "STOCK_RESTORED";
    public static final String DISTRO_UPDATED = "DISTRO_UPDATED";
    public static final String STOCK_DISPOSITION_CHANGED = "STOCK_DISPOSITION_CHANGED";
    public static final String STOCK_CORRECTED = "STOCK_CORRECTED";
    public static final String SHARED_CONFIG_UPDATED = "SHARED_CONFIG_UPDATED";
    public static final String K_MEMBERS = "members";

    public static final String K_GTIN = "gtin";
    public static final String K_LOT = "lot";
    public static final String K_EXPIRATION = "expiration";
    public static final String K_BARCODE = "barcode";
    public static final String K_ITEM_KEY = "itemKey";
    public static final String K_QUANTITY = "quantity";
    public static final String K_NAME = "name";
    public static final String K_MANUFACTURER = "manufacturer";
    public static final String K_CATEGORY = "category";
    public static final String K_UNIT_PRICE = "unitPrice";
    public static final String K_PAR = "par";
    public static final String K_NOTES = "notes";
    public static final String K_SOURCE = "source";
    public static final String K_REASON = "reason";
    public static final String K_AUTO_ARCHIVE = "autoArchive";
    public static final String K_SERIAL = "serial";
    public static final String K_DISPOSITION = "disposition";
    public static final String K_SUPERSEDES_EVENT_ID = "supersedesEventId";
    public static final String K_HISTORY_RETENTION_DAYS = "historyRetentionDays";
    public static final String K_HISTORY_ENTRIES_PER_LOT = "historyEntriesPerLot";
    public static final String K_LOOKUP_UTC = "lookupUtc";
    public static final String K_GUDID_SUGGESTION = "gudidSuggestion";
    public static final String K_EDITED_FIELDS = "editedFields";

    public static final class Identity {
        public final String deviceId;
        public final String actor;
        public final String sessionId;
        public final String displayName;
        public final String registrationRecordId;

        public Identity(String deviceId, String actor, String sessionId) {
            this(deviceId, actor, sessionId, "", "");
        }

        public Identity(String deviceId, String actor, String sessionId, String displayName,
                String registrationRecordId) {
            this.deviceId = deviceId;
            this.actor = actor;
            this.sessionId = sessionId;
            this.displayName = displayName;
            this.registrationRecordId = registrationRecordId;
        }
    }

    public static SupplyEvent productRegistered(Identity id, String nowIso, String gtin, String name,
            String manufacturer, String category, double unitPrice, int par, String notes, String source) {
        return product(PRODUCT_REGISTERED, id, nowIso, gtin, name, manufacturer, category,
                unitPrice, par, notes, source);
    }

    public static SupplyEvent productUpdated(Identity id, String nowIso, String gtin, String name,
            String manufacturer, String category, double unitPrice, int par, String notes, String source) {
        return product(PRODUCT_UPDATED, id, nowIso, gtin, name, manufacturer, category, unitPrice, par, notes, source);
    }

    private static SupplyEvent product(String type, Identity id, String nowIso, String gtin, String name,
            String manufacturer, String category, double unitPrice, int par, String notes, String source) {
        SupplyEvent e = base(type, id, nowIso);
        e.payload.put(K_GTIN, nz(gtin));
        e.payload.put(K_NAME, nz(name));
        e.payload.put(K_MANUFACTURER, nz(manufacturer));
        e.payload.put(K_CATEGORY, nz(category));
        e.payload.put(K_UNIT_PRICE, trimNumber(unitPrice));
        e.payload.put(K_PAR, Integer.toString(par));
        e.payload.put(K_NOTES, nz(notes));
        e.payload.put(K_SOURCE, nz(source));
        return e;
    }

    public static SupplyEvent stockReceived(Identity id, String nowIso, String gtin, String lot,
            String expirationIso, String barcode, int quantity) {
        return stockReceived(id, nowIso, gtin, lot, expirationIso, barcode, quantity, "");
    }

    public static SupplyEvent stockReceived(Identity id, String nowIso, String gtin, String lot,
            String expirationIso, String barcode, int quantity, String serial) {
        SupplyEvent e = stock(STOCK_RECEIVED, id, nowIso, gtin, lot, expirationIso);
        e.payload.put(K_BARCODE, nz(barcode));
        e.payload.put(K_QUANTITY, Integer.toString(quantity));
        e.payload.put(K_SERIAL, nz(serial));
        return e;
    }

    public static SupplyEvent dispositionChanged(Identity id, String nowIso, String gtin, String lot,
            String expirationIso, String disposition, String reason) {
        SupplyEvent e = stock(STOCK_DISPOSITION_CHANGED, id, nowIso, gtin, lot, expirationIso);
        e.payload.put(K_DISPOSITION, nz(disposition));
        e.payload.put(K_REASON, nz(reason));
        return e;
    }

    public static SupplyEvent corrected(Identity id, String nowIso, String gtin, String lot,
            String expirationIso, int absoluteQuantity, String supersedes, String reason) {
        SupplyEvent e = stock(STOCK_CORRECTED, id, nowIso, gtin, lot, expirationIso);
        e.payload.put(K_QUANTITY, Integer.toString(absoluteQuantity));
        e.payload.put(K_SUPERSEDES_EVENT_ID, nz(supersedes));
        e.payload.put(K_REASON, nz(reason));
        return e;
    }

    public static SupplyEvent sharedConfigUpdated(Identity id, String nowIso, int retentionDays,
            int entriesPerLot) {
        SupplyEvent e = base(SHARED_CONFIG_UPDATED, id, nowIso);
        e.payload.put(K_HISTORY_RETENTION_DAYS, Integer.toString(retentionDays));
        e.payload.put(K_HISTORY_ENTRIES_PER_LOT, Integer.toString(entriesPerLot));
        return e;
    }

    public static SupplyEvent stockPicked(Identity id, String nowIso, String gtin, String lot,
            String expirationIso, int quantity) {
        return stockPicked(id, nowIso, gtin, lot, expirationIso, quantity, false);
    }

    public static SupplyEvent stockPicked(Identity id, String nowIso, String gtin, String lot,
            String expirationIso, int quantity, boolean autoArchive) {
        return stockPicked(id, nowIso, gtin, lot, expirationIso, quantity, autoArchive, "USED");
    }

    public static SupplyEvent stockPicked(Identity id, String nowIso, String gtin, String lot,
            String expirationIso, int quantity, boolean autoArchive, String reason) {
        SupplyEvent e = stock(STOCK_PICKED, id, nowIso, gtin, lot, expirationIso);
        e.payload.put(K_QUANTITY, Integer.toString(quantity));
        e.payload.put(K_REASON, nz(reason).length() == 0 ? "USED" : nz(reason));
        if (autoArchive) e.payload.put(K_AUTO_ARCHIVE, "true");
        return e;
    }

    public static SupplyEvent stockAdjusted(Identity id, String nowIso, String gtin, String lot,
            String expirationIso, int absoluteQuantity) {
        SupplyEvent e = stock(STOCK_ADJUSTED, id, nowIso, gtin, lot, expirationIso);
        e.payload.put(K_QUANTITY, Integer.toString(absoluteQuantity));
        return e;
    }

    public static SupplyEvent stockArchived(Identity id, String nowIso, String gtin, String lot,
            String expirationIso, String reason) {
        SupplyEvent e = stock(STOCK_ARCHIVED, id, nowIso, gtin, lot, expirationIso);
        e.payload.put(K_REASON, nz(reason));
        return e;
    }

    public static SupplyEvent stockVoided(Identity id, String nowIso, String gtin, String lot,
            String expirationIso, String reason) {
        SupplyEvent e = stock(STOCK_VOIDED, id, nowIso, gtin, lot, expirationIso);
        e.payload.put(K_REASON, nz(reason));
        return e;
    }

    public static SupplyEvent stockRestored(Identity id, String nowIso, String gtin, String lot,
            String expirationIso, String reason) {
        SupplyEvent e = stock(STOCK_RESTORED, id, nowIso, gtin, lot, expirationIso);
        e.payload.put(K_REASON, nz(reason));
        return e;
    }

    public static SupplyEvent productRetired(Identity id, String nowIso, String gtin, String reason) {
        SupplyEvent e = base(PRODUCT_RETIRED, id, nowIso);
        e.payload.put(K_GTIN, nz(gtin));
        e.payload.put(K_REASON, nz(reason));
        return e;
    }

    public static SupplyEvent distroUpdated(Identity id, String nowIso, String members) {
        SupplyEvent e = base(DISTRO_UPDATED, id, nowIso);
        e.payload.put(K_MEMBERS, nz(members));
        return e;
    }

    private static SupplyEvent stock(String type, Identity id, String nowIso, String gtin, String lot,
            String expirationIso) {
        SupplyEvent e = base(type, id, nowIso);
        e.payload.put(K_GTIN, nz(gtin));
        e.payload.put(K_LOT, nz(lot));
        e.payload.put(K_EXPIRATION, nz(expirationIso));
        e.payload.put(K_ITEM_KEY, ItemKey.of(gtin, lot, expirationIso));
        return e;
    }

    private static SupplyEvent base(String type, Identity id, String nowIso) {
        SupplyEvent e = new SupplyEvent();
        e.eventType = type;
        e.deviceId = id.deviceId;
        e.actor = id.actor;
        e.actorWindowsAccount = id.actor;
        e.actorDisplayName = id.displayName;
        e.actorRegistrationRecordId = id.registrationRecordId;
        e.sessionId = id.sessionId;
        e.occurredUtc = nowIso;
        e.recordedUtc = nowIso;
        return e;
    }

    private static String nz(String value) {
        return value == null ? "" : value;
    }

    static String trimNumber(double value) {
        if (value == Math.rint(value) && !Double.isInfinite(value)) return Long.toString((long) value);
        return Double.toString(value);
    }
}
