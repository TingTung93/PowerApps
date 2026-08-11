package org.commercialtracking;

public final class PackageState {
    public String trackingNumber = "";
    public String carrier = "";
    public String location = "";
    public String recipient = "";
    public String status = "";
    public String lastEventUtc = "";
    public String lastDevice = "";
    public int revision;
    public String lastEventId = "";
    public String manifestId = "";
    public String receivedUtc = "";
    public String labelFormat = "";
    public String consigneeName = "";
    public String consigneeCompany = "";
    public String consigneeAddress = "";
    public String consigneePostalCode = "";
    public String consignorName = "";
    public String consignorCompany = "";
    public String consignorAddress = "";
    public String consignorPostalCode = "";
    public String shippingService = "";
    public String routingCode = "";

    public PackageState copy() {
        PackageState p = new PackageState();
        p.trackingNumber = trackingNumber;
        p.carrier = carrier;
        p.location = location;
        p.recipient = recipient;
        p.status = status;
        p.lastEventUtc = lastEventUtc;
        p.lastDevice = lastDevice;
        p.revision = revision;
        p.lastEventId = lastEventId;
        p.manifestId = manifestId;
        p.receivedUtc = receivedUtc;
        p.labelFormat = labelFormat;
        p.consigneeName = consigneeName;
        p.consigneeCompany = consigneeCompany;
        p.consigneeAddress = consigneeAddress;
        p.consigneePostalCode = consigneePostalCode;
        p.consignorName = consignorName;
        p.consignorCompany = consignorCompany;
        p.consignorAddress = consignorAddress;
        p.consignorPostalCode = consignorPostalCode;
        p.shippingService = shippingService;
        p.routingCode = routingCode;
        return p;
    }
}
