package dev.ldv.shipment;

import dev.ldv.shipment.error.ShipmentException;
import dev.ldv.shipment.grpc.Shipment;
import dev.ldv.shipment.grpc.ShipmentStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.UUID;

import static dev.ldv.shipment.ShipmentStateValidator.validateTransition;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ShipmentTransitionsTest {

    private Shipment getShipment(ShipmentStatus shipmentStatus) {
        return Shipment.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .setStatus(shipmentStatus)
                .build();
    }

    @ParameterizedTest
    @EnumSource(value = ShipmentStatus.class, names = {"UNRECOGNIZED"}, mode = EnumSource.Mode.EXCLUDE)
    void shouldRejectStatusRepeat(ShipmentStatus shipmentStatus) {
        assertThrows(ShipmentException.class, () -> validateTransition(getShipment(shipmentStatus), shipmentStatus));
    }

    @ParameterizedTest
    @EnumSource(value = ShipmentStatus.class, names = {"DELIVERED"}, mode = EnumSource.Mode.EXCLUDE)
    void shouldRejectTransitionForDeliveredShipment(ShipmentStatus shipmentStatus) {
        assertThrows(ShipmentException.class, () -> validateTransition(getShipment(ShipmentStatus.DELIVERED), shipmentStatus));
    }

    @ParameterizedTest
    @EnumSource(value = ShipmentStatus.class, names = {"IN_TRANSIT"}, mode = EnumSource.Mode.EXCLUDE)
    void shouldRejectInvalidTransitionForCreatedShipment(ShipmentStatus shipmentStatus) {
        assertThrows(ShipmentException.class, () -> validateTransition(getShipment(ShipmentStatus.CREATED), shipmentStatus));
    }

    @ParameterizedTest
    @EnumSource(value = ShipmentStatus.class, names = {"IN_TRANSIT"}, mode = EnumSource.Mode.INCLUDE)
    void shouldAcceptValidTransitionForCreatedShipment(ShipmentStatus shipmentStatus) {
        assertDoesNotThrow(() -> validateTransition(getShipment(ShipmentStatus.CREATED), shipmentStatus));
    }

    @ParameterizedTest
    @EnumSource(value = ShipmentStatus.class, names = {"DELIVERED"}, mode = EnumSource.Mode.EXCLUDE)
    void shouldRejectInvalidTransitionForShipmentInTransit(ShipmentStatus shipmentStatus) {
        assertThrows(ShipmentException.class, () -> validateTransition(getShipment(ShipmentStatus.IN_TRANSIT), shipmentStatus));
    }

    @ParameterizedTest
    @EnumSource(value = ShipmentStatus.class, names = {"DELIVERED"}, mode = EnumSource.Mode.INCLUDE)
    void shouldAcceptValidTransitionForShipmentInTransit(ShipmentStatus shipmentStatus) {
        assertDoesNotThrow(() -> validateTransition(getShipment(ShipmentStatus.IN_TRANSIT), shipmentStatus));
    }

    @ParameterizedTest
    @EnumSource(value = ShipmentStatus.class, names = {"SHIPMENT_STATUS_UNSPECIFIED", "UNRECOGNIZED"}, mode = EnumSource.Mode.INCLUDE)
    void shouldRejectUnspecifiedOrUnrecognizedStatus(ShipmentStatus shipmentStatus) {
        assertThrows(ShipmentException.class, () -> validateTransition(getShipment(ShipmentStatus.CREATED), shipmentStatus));
    }
}
