package dev.ldv.shipment;

import dev.ldv.shipment.error.ErrorCode;
import dev.ldv.shipment.error.ShipmentErrorMessages;
import dev.ldv.shipment.error.ShipmentException;
import dev.ldv.shipment.grpc.Shipment;
import dev.ldv.shipment.grpc.ShipmentStatus;
import io.quarkus.logging.Log;

public final class ShipmentStateValidator {

    private ShipmentStateValidator() {}

    public static void validateTransition(Shipment shipment, ShipmentStatus newStatus) {
        ShipmentStatus oldStatus = shipment.getStatus();
        Log.debugf("Old status: %s", oldStatus);
        Log.debugf("New status: %s", newStatus);

        if (oldStatus == newStatus) {
            throw new ShipmentException(ErrorCode.INVALID_STATUS_TRANSITION,
                    ShipmentErrorMessages.INVALID_STATUS_TRANSITION.formatted(shipment.getShipmentId(), oldStatus, newStatus));
        }

        switch (oldStatus) {
            case CREATED: {
                if (newStatus != ShipmentStatus.IN_TRANSIT) {
                    throw new ShipmentException(ErrorCode.INVALID_STATUS_TRANSITION,
                            ShipmentErrorMessages.INVALID_STATUS_TRANSITION.formatted(shipment.getShipmentId(), oldStatus, newStatus));
                }
                break;
            }
            case IN_TRANSIT: {
                if (newStatus != ShipmentStatus.DELIVERED) {
                    throw new ShipmentException(ErrorCode.INVALID_STATUS_TRANSITION,
                            ShipmentErrorMessages.INVALID_STATUS_TRANSITION.formatted(shipment.getShipmentId(), oldStatus, newStatus));
                }
                break;
            }
            case DELIVERED: {
                throw new ShipmentException(ErrorCode.INVALID_STATUS_TRANSITION,
                        ShipmentErrorMessages.INVALID_STATUS_TRANSITION.formatted(shipment.getShipmentId(), oldStatus, newStatus));
            }
            default: {
                throw new IllegalArgumentException("Unknown shipment status: " + oldStatus);
            }
        }
    }
}
