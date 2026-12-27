package dev.ldv.shipment.client;

import dev.ldv.shipment.grpc.Shipment;
import io.grpc.Status;

public sealed interface ShipmentClientResult {

    record Success(Shipment shipment) implements ShipmentClientResult { }

    record Failure(Status.Code statusCode,
                   String description,
                   String errorCode,
                   String errorId) implements ShipmentClientResult { }
}
