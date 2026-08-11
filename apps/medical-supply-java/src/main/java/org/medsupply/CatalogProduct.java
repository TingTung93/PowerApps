package org.medsupply;

public final class CatalogProduct {
    public String gtin = "";
    public String name = "";
    public String manufacturer = "";
    public String category = "";
    public String notes = "";
    public String source = "";
    public double unitPrice;
    public int par = -1;
    public String lookupUtc = "";
    public String gudidSuggestion = "";
    public String editedFields = "";
    public String approvedByWindowsAccount = "";
    public String definitionEventId = "";
    public boolean qualityFollowUp;
    public boolean active = true;

    public boolean hasPar() {
        return par >= 0;
    }
}
