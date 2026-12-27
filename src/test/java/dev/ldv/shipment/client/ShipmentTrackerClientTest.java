package dev.ldv.shipment.client;

import dev.ldv.shipment.ShipmentRepository;
import dev.ldv.shipment.grpc.Shipment;
import dev.ldv.shipment.grpc.ShipmentStatus;
import dev.ldv.shipment.grpcmeta.GrpcErrorCode;
import io.grpc.Status;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
class ShipmentTrackerClientTest {

    @Inject
    ShipmentTrackerClient shipmentTrackerClient;

    @Inject
    ShipmentRepository shipmentRepository;

    @BeforeEach
    void setup() {
        shipmentRepository.removeAll();
    }

    @Test
    void createShipmentRequest() {
        var correlationId = "corr-create-001";
        var shipmentId = "SHP-001";
        var destination = "Moscow";

        var success = assertInstanceOf(
                ShipmentClientResult.Success.class,
                shipmentTrackerClient.createShipment(correlationId, shipmentId, destination)
        );

        Shipment shipment = success.shipment();
        assertEquals(shipmentId, shipment.getShipmentId());
        assertEquals(destination, shipment.getDestination());
        assertEquals(ShipmentStatus.CREATED, shipment.getStatus());
    }

    @Test
    void getShipmentRequest() {
        var shipmentId = "SHP-001";

        var createSuccess = assertInstanceOf(
                ShipmentClientResult.Success.class,
                shipmentTrackerClient.createShipment("corr-create-001", shipmentId, "Moscow")
        );

        var getSuccess = assertInstanceOf(
                ShipmentClientResult.Success.class,
                shipmentTrackerClient.getShipment("corr-get-001", shipmentId)
        );

        assertEquals(createSuccess.shipment(), getSuccess.shipment());
    }

    @Test
    void updateShipmentRequest() {
        var shipmentId = "SHP-001";

        assertInstanceOf(
                ShipmentClientResult.Success.class,
                shipmentTrackerClient.createShipment("corr-create-001", shipmentId, "Moscow")
        );

        var inTransitSuccess = assertInstanceOf(
                ShipmentClientResult.Success.class,
                shipmentTrackerClient.updateShipmentStatus("corr-update-001", shipmentId, ShipmentStatus.IN_TRANSIT)
        );
        assertEquals(ShipmentStatus.IN_TRANSIT, inTransitSuccess.shipment().getStatus());

        var deliveredSuccess = assertInstanceOf(
                ShipmentClientResult.Success.class,
                shipmentTrackerClient.updateShipmentStatus("corr-update-002", shipmentId, ShipmentStatus.DELIVERED)
        );
        assertEquals(ShipmentStatus.DELIVERED, deliveredSuccess.shipment().getStatus());
    }

    @Test
    void getUnknownShipment() {
        var shipmentId = "unknown-shipment";

        var failure = assertInstanceOf(
                ShipmentClientResult.Failure.class,
                shipmentTrackerClient.getShipment("corr-get-001", shipmentId)
        );
        assertEquals(Status.Code.NOT_FOUND, failure.statusCode());
        assertEquals("Shipment %s not found".formatted(shipmentId), failure.description());
        assertEquals(GrpcErrorCode.SHIPMENT_NOT_FOUND.name(), failure.errorCode());
        assertDoesNotThrow(() -> UUID.fromString(failure.errorId()));
    }

    @Test
    void shipmentAlreadyExists() {
        var shipmentId = "SHP-001";
        var destination = "Moscow";

        assertInstanceOf(
                ShipmentClientResult.Success.class,
                shipmentTrackerClient.createShipment("corr-create-001", shipmentId, destination)
        );

        var failure = assertInstanceOf(
                ShipmentClientResult.Failure.class,
                shipmentTrackerClient.createShipment("corr-create-002", shipmentId, destination)
        );
        assertEquals(Status.Code.ALREADY_EXISTS, failure.statusCode());
        assertEquals("Shipment %s already exists".formatted(shipmentId), failure.description());
        assertEquals(GrpcErrorCode.SHIPMENT_ALREADY_EXISTS.name(), failure.errorCode());
        assertDoesNotThrow(() -> UUID.fromString(failure.errorId()));
    }

    @Test
    void invalidTransition() {
        var shipmentId = "SHP-001";

        assertInstanceOf(
                ShipmentClientResult.Success.class,
                shipmentTrackerClient.createShipment("corr-create-001", shipmentId, "Moscow")
        );

        var failure = assertInstanceOf(
                ShipmentClientResult.Failure.class,
                shipmentTrackerClient.updateShipmentStatus("corr-update-001",  shipmentId, ShipmentStatus.DELIVERED)
        );
        assertEquals(Status.Code.FAILED_PRECONDITION, failure.statusCode());
        assertEquals(
                "Cannot change shipment %s status from %s to %s".formatted(shipmentId,
                        ShipmentStatus.CREATED.name(), ShipmentStatus.DELIVERED.name()),
                failure.description()
        );
        assertEquals(GrpcErrorCode.INVALID_STATUS_TRANSITION.name(), failure.errorCode());
        assertDoesNotThrow(() -> UUID.fromString(failure.errorId()));
    }

    @Test
    void invalidCorrelationId() {
        var failure = assertInstanceOf(
                ShipmentClientResult.Failure.class,
                shipmentTrackerClient.createShipment(" ",  "SHP-001", "Moscow")
        );
        assertEquals(Status.Code.INVALID_ARGUMENT, failure.statusCode());
        assertEquals("x-correlation-id header is invalid", failure.description());
        assertEquals(GrpcErrorCode.INVALID_CORRELATION_ID.name(), failure.errorCode());
        assertDoesNotThrow(() -> UUID.fromString(failure.errorId()));
    }

    @Test
    void recoveryAfterFailure() {
        assertInstanceOf(
                ShipmentClientResult.Failure.class,
                shipmentTrackerClient.createShipment(" ",  "SHP-001", "Moscow")
        );

        assertInstanceOf(
                ShipmentClientResult.Success.class,
                shipmentTrackerClient.createShipment("corr-create-001",  "SHP-001", "Moscow")
        );
    }
}
