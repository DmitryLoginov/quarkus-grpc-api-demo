package dev.ldv.shipment;

import dev.ldv.shipment.grpc.Shipment;

public interface ShipmentRepository {

    Shipment save(Shipment shipment);
}
