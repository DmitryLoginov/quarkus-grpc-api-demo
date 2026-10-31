package dev.ldv.shipment;

import dev.ldv.shipment.grpc.*;
import dev.ldv.shipment.grpcmeta.GrpcErrorCode;
import dev.ldv.shipment.grpcmeta.GrpcMetadata;
import io.grpc.Channel;
import io.grpc.Metadata;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import io.quarkus.grpc.GrpcClient;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
class TrailersTest {

    @Inject
    @GrpcClient("shipment-tracker")
    Channel channel;

    @Inject
    ShipmentRepository shipmentRepository;

    ShipmentTrackerGrpc.ShipmentTrackerBlockingStub stub;
    Metadata requestHeaders;
    AtomicReference<Metadata> responseHeaders;
    AtomicReference<Metadata> responseTrailers;

    @BeforeEach
    void setUp() {
        shipmentRepository.removeAll();

        requestHeaders = new Metadata();
        responseHeaders = new AtomicReference<>();
        responseTrailers = new AtomicReference<>();
        stub = ShipmentTrackerGrpc.newBlockingStub(channel).withInterceptors(
                MetadataUtils.newAttachHeadersInterceptor(requestHeaders),
                MetadataUtils.newCaptureMetadataInterceptor(
                        responseHeaders,
                        responseTrailers
                )
        );
    }

    @AfterEach
    void tearDown() {
        shipmentRepository.removeAll();
    }

    @Test
    void successfulCreateDoesNotContainTrailers() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

        CreateShipmentRequest request = CreateShipmentRequest.newBuilder()
                .setShipmentId("SHP-001")
                .setDestination("Moscow")
                .build();

        var ignored = stub.createShipment(request);

        assertNotNull(responseHeaders.get().get(GrpcMetadata.CORRELATION_ID_HEADER));
        assertNull(responseTrailers.get().get(GrpcMetadata.ERROR_ID_TRAILER));
        assertNull(responseTrailers.get().get(GrpcMetadata.ERROR_CODE_TRAILER));
    }

    @Test
    void shouldReturnTrailersWhenShipmentIdIsEmptyOnCreate() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

        CreateShipmentRequest request = CreateShipmentRequest.newBuilder()
                .setShipmentId("")
                .setDestination("destination")
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.createShipment(request)
        );

        Metadata trailers = sre.getTrailers();
        assertTrailers(trailers, GrpcErrorCode.INVALID_SHIPMENT_ID);
    }

    @Test
    void shouldReturnTrailersWhenShipmentDestinationIsEmptyOnCreate() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

        CreateShipmentRequest request = CreateShipmentRequest.newBuilder()
                .setShipmentId("id")
                .setDestination("")
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.createShipment(request)
        );

        Metadata trailers = sre.getTrailers();
        assertTrailers(trailers, GrpcErrorCode.INVALID_DESTINATION);
    }

    @Test
    void shouldReturnTrailersWhenShipmentStatusUnspecifiedOnUpdate() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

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

        Metadata trailers = sre.getTrailers();
        assertTrailers(trailers, GrpcErrorCode.INVALID_STATUS);
    }

    @Test
    void shouldReturnTrailersWhenShipmentIdIsEmptyOnGet() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .build();

        var ignored = stub.createShipment(createShipmentRequest);

        GetShipmentRequest getShipmentRequest = GetShipmentRequest.newBuilder()
                .setShipmentId("")
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.getShipment(getShipmentRequest)
        );

        Metadata trailers = sre.getTrailers();
        assertTrailers(trailers, GrpcErrorCode.INVALID_SHIPMENT_ID);
    }

    @Test
    void shouldReturnTrailersWhenShipmentNotFoundOnGet() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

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

        Metadata trailers = sre.getTrailers();
        assertTrailers(trailers, GrpcErrorCode.SHIPMENT_NOT_FOUND);
    }

    @Test
    void shouldReturnTrailersWhenShipmentIdIsEmptyOnUpdate() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .build();

        var ignored = stub.createShipment(createShipmentRequest);

        UpdateShipmentStatusRequest updateShipmentStatusRequest = UpdateShipmentStatusRequest.newBuilder()
                .setShipmentId("")
                .setNewStatus(ShipmentStatus.IN_TRANSIT)
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.updateShipmentStatus(updateShipmentStatusRequest)
        );

        Metadata trailers = sre.getTrailers();
        assertTrailers(trailers, GrpcErrorCode.INVALID_SHIPMENT_ID);
    }

    @Test
    void shouldReturnTrailersWhenShipmentNotFoundOnUpdate() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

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

        Metadata trailers = sre.getTrailers();
        assertTrailers(trailers, GrpcErrorCode.SHIPMENT_NOT_FOUND);
    }

    @Test
    void shouldReturnTrailersOnShipmentDuplication() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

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

        Metadata trailers = sre.getTrailers();
        assertTrailers(trailers, GrpcErrorCode.SHIPMENT_ALREADY_EXISTS);
    }

    @Test
    void shouldReturnTrailersOnInvalidShipmentTransition() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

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

        Metadata trailers = sre.getTrailers();
        assertTrailers(trailers, GrpcErrorCode.INVALID_STATUS_TRANSITION);
    }

    @Test
    void shouldReturnTrailersWhenMissingCorrelationId() {
        CreateShipmentRequest request = CreateShipmentRequest.newBuilder()
                .setShipmentId("")
                .setDestination("destination")
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.createShipment(request)
        );

        Metadata trailers = sre.getTrailers();
        assertTrailers(trailers, GrpcErrorCode.INVALID_CORRELATION_ID);
    }

    @Test
    void shouldReturnTrailersOnInvalidCorrelationId() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                ""
        );

        CreateShipmentRequest request = CreateShipmentRequest.newBuilder()
                .setShipmentId("")
                .setDestination("destination")
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.createShipment(request)
        );

        Metadata trailers = sre.getTrailers();
        assertTrailers(trailers, GrpcErrorCode.INVALID_CORRELATION_ID);
    }

    @Test
    void twoSequentialRequestsGetDifferentErrorIds() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

        CreateShipmentRequest request = CreateShipmentRequest.newBuilder()
                .setShipmentId("")
                .setDestination("destination")
                .build();

        StatusRuntimeException sre1 = assertThrows(
                StatusRuntimeException.class,
                () -> stub.createShipment(request)
        );

        String errorId1 = sre1.getTrailers().get(GrpcMetadata.ERROR_ID_TRAILER);

        StatusRuntimeException sre2 = assertThrows(
                StatusRuntimeException.class,
                () -> stub.createShipment(request)
        );

        String errorId2 = sre2.getTrailers().get(GrpcMetadata.ERROR_ID_TRAILER);

        assertNotEquals(errorId1, errorId2);
    }

    @Test
    void successfulRequestAfterFailure() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

        CreateShipmentRequest.Builder requestBuilder = CreateShipmentRequest.newBuilder()
                .setShipmentId("")
                .setDestination("destination");

        StatusRuntimeException sre1 = assertThrows(
                StatusRuntimeException.class,
                () -> stub.createShipment(requestBuilder.build())
        );

        requestBuilder.setShipmentId("id");

        assertDoesNotThrow(
                () -> stub.createShipment(requestBuilder.build())
        );
    }

    void assertTrailers(Metadata metadata, GrpcErrorCode grpcErrorCode) {
        assertNotNull(metadata);

        String errorCode = metadata.get(GrpcMetadata.ERROR_CODE_TRAILER);
        String errorId = metadata.get(GrpcMetadata.ERROR_ID_TRAILER);
        assertNotNull(errorCode);
        assertNotNull(errorId);

        assertEquals(grpcErrorCode.name(), errorCode);
        assertDoesNotThrow(
                () -> UUID.fromString(errorId)
        );
    }
}
