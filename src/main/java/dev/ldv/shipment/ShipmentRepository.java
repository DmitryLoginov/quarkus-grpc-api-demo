package dev.ldv.shipment;

import dev.ldv.shipment.grpc.Shipment;

import java.util.Optional;
import java.util.function.Function;

public interface ShipmentRepository {

    Shipment save(Shipment shipment);

    Optional<Shipment> findById(String id);

    Shipment update(String id, Function<Shipment, Shipment> updateFunction);

    void removeAll();
}
