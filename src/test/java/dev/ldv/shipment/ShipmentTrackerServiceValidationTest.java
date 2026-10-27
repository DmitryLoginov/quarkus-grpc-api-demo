package dev.ldv.shipment;

import dev.ldv.shipment.error.ShipmentErrorMessages;
import dev.ldv.shipment.grpc.*;
import dev.ldv.shipment.grpcmeta.GrpcMetadata;
import io.grpc.Channel;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import io.quarkus.grpc.GrpcClient;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.annotation.PostConstruct;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@QuarkusTest
class ShipmentTrackerServiceValidationTest {

    private static final String EMPTY_STRING = "";
    private static final String BLANK_STRING = " ";

    @Inject
    @GrpcClient("shipment-tracker")
    Channel channel;

    @Inject
    ShipmentRepository shipmentRepository;

    ShipmentTrackerGrpc.ShipmentTrackerBlockingStub stub;

    @PostConstruct
    public void postConstruct() {
        Metadata requestHeaders = new Metadata();
        AtomicReference<Metadata> responseHeaders = new AtomicReference<>();
        AtomicReference<Metadata> responseTrailers = new AtomicReference<>();

        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "valid-header"
        );

        stub = ShipmentTrackerGrpc.newBlockingStub(channel).withInterceptors(
                MetadataUtils.newAttachHeadersInterceptor(requestHeaders),
                MetadataUtils.newCaptureMetadataInterceptor(
                        responseHeaders,
                        responseTrailers
                )
        );
    }

    @BeforeEach
    void setUp() {
        shipmentRepository.removeAll();
    }

    @AfterEach
    void tearDown() {
        shipmentRepository.removeAll();
    }

    @ParameterizedTest
    @ValueSource(strings = {EMPTY_STRING, BLANK_STRING})
    void emptyOrBlankShipmentIdReturnsInvalidArgumentWhenCreateShipment(String shipmentId) {
        CreateShipmentRequest request = CreateShipmentRequest.newBuilder()
                .setShipmentId(shipmentId)
                .setDestination("destination")
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.createShipment(request)
        );

        assertEquals(Status.INVALID_ARGUMENT.getCode(), sre.getStatus().getCode());
        assertEquals(ShipmentErrorMessages.EMPTY_SHIPMENT_ID, sre.getStatus().getDescription());
    }

    @ParameterizedTest
    @ValueSource(strings = {EMPTY_STRING, BLANK_STRING})
    void blankDestinationReturnsInvalidArgumentWhenCreateShipment(String destination) {
        CreateShipmentRequest request = CreateShipmentRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination(destination)
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.createShipment(request)
        );

        assertEquals(Status.INVALID_ARGUMENT.getCode(), sre.getStatus().getCode());
        assertEquals(ShipmentErrorMessages.EMPTY_DESTINATION, sre.getStatus().getDescription());
    }

    @Test
    void unspecifiedStatusReturnsInvalidArgumentWhenUpdateShipment() {
        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .build();

        Shipment createdShipment = stub.createShipment(createShipmentRequest);

        UpdateShipmentStatusRequest updateShipmentStatusRequest = UpdateShipmentStatusRequest.newBuilder()
                .setShipmentId(createdShipment.getShipmentId())
                .setNewStatus(ShipmentStatus.SHIPMENT_STATUS_UNSPECIFIED)
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.updateShipmentStatus(updateShipmentStatusRequest)
        );

        assertEquals(Status.INVALID_ARGUMENT.getCode(), sre.getStatus().getCode());
        assertEquals(ShipmentErrorMessages.NEW_STATUS_NOT_SPECIFIED, sre.getStatus().getDescription());
    }

    @ParameterizedTest
    @ValueSource(strings = {EMPTY_STRING, BLANK_STRING})
    void emptyOrBlankShipmentIdReturnsInvalidArgumentWhenGetShipment(String shipmentId) {
        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .build();

        var ignored = stub.createShipment(createShipmentRequest);

        GetShipmentRequest getShipmentRequest = GetShipmentRequest.newBuilder()
                .setShipmentId(shipmentId)
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.getShipment(getShipmentRequest)
        );

        assertEquals(Status.INVALID_ARGUMENT.getCode(), sre.getStatus().getCode());
        assertEquals(
                ShipmentErrorMessages.EMPTY_SHIPMENT_ID,
                sre.getStatus().getDescription()
        );
    }

    @Test
    void unknownShipmentIdReturnsNotFoundWhenGetShipment() {
        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .build();

        var ignored = stub.createShipment(createShipmentRequest);

        GetShipmentRequest getShipmentRequest = GetShipmentRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.getShipment(getShipmentRequest)
        );

        assertEquals(Status.NOT_FOUND.getCode(), sre.getStatus().getCode());
        assertEquals(
                ShipmentErrorMessages.SHIPMENT_NOT_FOUND.formatted(getShipmentRequest.getShipmentId()),
                sre.getStatus().getDescription()
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {EMPTY_STRING, BLANK_STRING})
    void emptyOrBlankShipmentIdReturnsInvalidArgumentWhenUpdateShipment(String shipmentId) {
        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .build();

        var ignored = stub.createShipment(createShipmentRequest);

        UpdateShipmentStatusRequest updateShipmentStatusRequest = UpdateShipmentStatusRequest.newBuilder()
                .setShipmentId(shipmentId)
                .setNewStatus(ShipmentStatus.IN_TRANSIT)
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.updateShipmentStatus(updateShipmentStatusRequest)
        );

        assertEquals(Status.INVALID_ARGUMENT.getCode(), sre.getStatus().getCode());
        assertEquals(
                ShipmentErrorMessages.EMPTY_SHIPMENT_ID,
                sre.getStatus().getDescription()
        );
    }

    @Test
    void unknownShipmentIdReturnsNotFoundWhenUpdateShipment() {
        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .build();

        var ignored = stub.createShipment(createShipmentRequest);

        UpdateShipmentStatusRequest updateShipmentStatusRequest = UpdateShipmentStatusRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setNewStatus(ShipmentStatus.IN_TRANSIT)
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.updateShipmentStatus(updateShipmentStatusRequest)
        );

        assertEquals(Status.NOT_FOUND.getCode(), sre.getStatus().getCode());
        assertEquals(
                ShipmentErrorMessages.SHIPMENT_NOT_FOUND.formatted(updateShipmentStatusRequest.getShipmentId()),
                sre.getStatus().getDescription()
        );
    }

    @Test
    void shouldPrioritizeStatusValidationBeforeAccessingRepositoryWhenUpdateShipment() {
        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .build();

        var ignored = stub.createShipment(createShipmentRequest);

        UpdateShipmentStatusRequest updateShipmentStatusRequest = UpdateShipmentStatusRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setNewStatus(ShipmentStatus.SHIPMENT_STATUS_UNSPECIFIED)
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.updateShipmentStatus(updateShipmentStatusRequest)
        );

        assertEquals(Status.INVALID_ARGUMENT.getCode(), sre.getStatus().getCode());
        assertEquals(ShipmentErrorMessages.NEW_STATUS_NOT_SPECIFIED, sre.getStatus().getDescription());
    }

    @Test
    void duplicateShipmentIdReturnsAlreadyExistsWhenCreateShipment() {
        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .build();

        Shipment shipment = stub.createShipment(createShipmentRequest);

        CreateShipmentRequest requestWithTheSameId = CreateShipmentRequest.newBuilder()
                .setShipmentId(shipment.getShipmentId())
                .setDestination("destination")
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.createShipment(requestWithTheSameId)
        );

        assertEquals(Status.ALREADY_EXISTS.getCode(), sre.getStatus().getCode());
        assertEquals(
                ShipmentErrorMessages.SHIPMENT_ALREADY_EXISTS.formatted(shipment.getShipmentId()),
                sre.getStatus().getDescription()
        );
    }

    @Test
    void updateFromCreatedToDeliveredReturnsFailedPrecondition() {
        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .build();

        Shipment shipment = stub.createShipment(createShipmentRequest);

        UpdateShipmentStatusRequest updateShipmentStatusRequest = UpdateShipmentStatusRequest.newBuilder()
                .setShipmentId(shipment.getShipmentId())
                .setNewStatus(ShipmentStatus.DELIVERED)
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.updateShipmentStatus(updateShipmentStatusRequest)
        );

        assertEquals(Status.FAILED_PRECONDITION.getCode(), sre.getStatus().getCode());
        assertEquals(
                ShipmentErrorMessages.INVALID_STATUS_TRANSITION.formatted(shipment.getShipmentId(), ShipmentStatus.CREATED, ShipmentStatus.DELIVERED),
                sre.getStatus().getDescription()
        );

        GetShipmentRequest getShipmentRequest = GetShipmentRequest.newBuilder()
                .setShipmentId(shipment.getShipmentId())
                .build();

        Shipment getShipmentResponse = stub.getShipment(getShipmentRequest);

        assertEquals(ShipmentStatus.CREATED, getShipmentResponse.getStatus());
    }

    @Test
    void updateFromDeliveredToInTransitReturnsFailedPrecondition() {
        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .build();

        Shipment shipment = stub.createShipment(createShipmentRequest);

        UpdateShipmentStatusRequest createdToInTransitRequest = UpdateShipmentStatusRequest.newBuilder()
                .setShipmentId(shipment.getShipmentId())
                .setNewStatus(ShipmentStatus.IN_TRANSIT)
                .build();
        var ignored = stub.updateShipmentStatus(createdToInTransitRequest);

        UpdateShipmentStatusRequest inTransitToDeliveredRequest = UpdateShipmentStatusRequest.newBuilder()
                .setShipmentId(shipment.getShipmentId())
                .setNewStatus(ShipmentStatus.DELIVERED)
                .build();
        ignored = stub.updateShipmentStatus(inTransitToDeliveredRequest);

        UpdateShipmentStatusRequest invalidTransitionRequest = UpdateShipmentStatusRequest.newBuilder()
                .setShipmentId(shipment.getShipmentId())
                .setNewStatus(ShipmentStatus.IN_TRANSIT)
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.updateShipmentStatus(invalidTransitionRequest)
        );

        assertEquals(Status.FAILED_PRECONDITION.getCode(), sre.getStatus().getCode());
        assertEquals(
                ShipmentErrorMessages.INVALID_STATUS_TRANSITION.formatted(shipment.getShipmentId(), ShipmentStatus.DELIVERED, ShipmentStatus.IN_TRANSIT),
                sre.getStatus().getDescription()
        );

        GetShipmentRequest getShipmentRequest = GetShipmentRequest.newBuilder()
                .setShipmentId(shipment.getShipmentId())
                .build();

        Shipment getShipmentResponse = stub.getShipment(getShipmentRequest);

        assertEquals(ShipmentStatus.DELIVERED, getShipmentResponse.getStatus());
    }
}
