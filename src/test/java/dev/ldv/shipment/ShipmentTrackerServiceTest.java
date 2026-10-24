package dev.ldv.shipment;

import dev.ldv.shipment.grpc.CreateShipmentRequest;
import dev.ldv.shipment.grpc.Shipment;
import dev.ldv.shipment.grpc.ShipmentStatus;
import dev.ldv.shipment.grpc.ShipmentTrackerGrpc;
import io.grpc.Channel;
import io.quarkus.grpc.GrpcClient;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.annotation.PostConstruct;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
class ShipmentTrackerServiceTest {

    @Inject
    @GrpcClient("shipment-tracker")
    Channel channel;

    ShipmentTrackerGrpc.ShipmentTrackerBlockingStub stub;

    @PostConstruct
    public void postConstruct() {
        stub = ShipmentTrackerGrpc.newBlockingStub(channel);
    }

    @Test
    void createShipmentReturnsCreatedShipment() {
        CreateShipmentRequest request = CreateShipmentRequest.newBuilder()
                .setShipmentId("SHP-001")
                .setDestination("Moscow")
                .build();

        Shipment createdShipment = stub.createShipment(request);

        assertEquals(request.getShipmentId(), createdShipment.getShipmentId());
        assertEquals(request.getDestination(), createdShipment.getDestination());
        assertEquals(ShipmentStatus.CREATED, createdShipment.getStatus());
    }
}
