package dev.ldv.shipment;

import dev.ldv.shipment.grpc.Shipment;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@ApplicationScoped
public class InMemoryShipmentRepository implements ShipmentRepository {

    private final Map<String, Shipment> shipments = new ConcurrentHashMap<>();

    @Override
    public Shipment save(Shipment shipment) {
        shipments.put(shipment.getShipmentId(), shipment);

        return shipment;
    }
}
