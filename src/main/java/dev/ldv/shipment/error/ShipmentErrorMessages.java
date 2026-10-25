package dev.ldv.shipment.error;

public final class ShipmentErrorMessages {

    private ShipmentErrorMessages() {
    }

    public static final String EMPTY_SHIPMENT_ID = "shipment_id must not be blank";

    public static final String EMPTY_DESTINATION = "destination must not be blank";

    public static final String SHIPMENT_ALREADY_EXISTS = "Shipment %s already exists";

    public static final String SHIPMENT_NOT_FOUND = "Shipment %s not found";

    public static final String NEW_STATUS_NOT_SPECIFIED = "new_status must be specified";

    public static final String INVALID_STATUS_TRANSITION = "Cannot change shipment %s status from %s to %s";
}
