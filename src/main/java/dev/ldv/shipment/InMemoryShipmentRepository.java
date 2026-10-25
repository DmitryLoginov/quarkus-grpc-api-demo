package dev.ldv.shipment;

import dev.ldv.shipment.grpc.Shipment;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

@ApplicationScoped
public class InMemoryShipmentRepository implements ShipmentRepository {

    private final Map<String, Shipment> shipments = new ConcurrentHashMap<>();

    @Override
    public Shipment save(Shipment shipment) {
        return shipments.putIfAbsent(shipment.getShipmentId(), shipment);
    }

    @Override
    public Optional<Shipment> findById(String id) {
        return Optional.ofNullable(shipments.get(id));
    }

    @Override
    public Shipment update(String id, Function<Shipment, Shipment> updateFunction) {
        return shipments.computeIfPresent(
                id,
                (key, oldValue) -> updateFunction.apply(oldValue)
        );
    }

    @Override
    public void removeAll() {
        shipments.clear();
    }
}
