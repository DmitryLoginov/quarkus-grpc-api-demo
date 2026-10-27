package dev.ldv.shipment;

import dev.ldv.shipment.grpc.*;
import dev.ldv.shipment.grpcmeta.GrpcMetadata;
import io.grpc.Channel;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import io.quarkus.grpc.GrpcClient;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@QuarkusTest
class CorrelationIdServerInterceptorTest {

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
    void shouldCreateShipmentWithHeaders() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

        CreateShipmentRequest request = CreateShipmentRequest.newBuilder()
                .setShipmentId("SHP-001")
                .setDestination("Moscow")
                .build();

        var ignored = stub.createShipment(request);

        assertEquals(
                "corr-create-001",
                responseHeaders.get().get(GrpcMetadata.CORRELATION_ID_HEADER)
        );
    }

    @Test
    void shouldGetShipmentWithHeaders() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId("SHP-001")
                .setDestination("Moscow")
                .build();

        var ignored = stub.createShipment(createShipmentRequest);

        GetShipmentRequest getShipmentRequest = GetShipmentRequest.newBuilder()
                .setShipmentId("SHP-001")
                .build();

        // TODO: один key может иметь несколько значений, get() возвращает последнее. Лучше - пересоздавать Metadata для каждого вызова
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-get-001"
        );

        ignored = stub.getShipment(getShipmentRequest);

        assertEquals(
                "corr-get-001",
                responseHeaders.get().get(GrpcMetadata.CORRELATION_ID_HEADER)
        );
    }

    @Test
    void shouldUpdateShipmentWithHeaders() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId("SHP-001")
                .setDestination("Moscow")
                .build();

        var ignored = stub.createShipment(createShipmentRequest);

        UpdateShipmentStatusRequest updateShipmentStatusRequest = UpdateShipmentStatusRequest.newBuilder()
                .setShipmentId("SHP-001")
                .setNewStatus(ShipmentStatus.IN_TRANSIT)
                .build();

        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-update-001"
        );

        ignored = stub.updateShipmentStatus(updateShipmentStatusRequest);

        assertEquals(
                "corr-update-001",
                responseHeaders.get().get(GrpcMetadata.CORRELATION_ID_HEADER)
        );
    }

    @Test
    void missingHeaderReturnsInvalidArgument() {
        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId("SHP-001")
                .setDestination("Moscow")
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.createShipment(createShipmentRequest)
        );

        assertEquals(Status.INVALID_ARGUMENT.getCode(), sre.getStatus().getCode());
        assertEquals("x-correlation-id header is required",  sre.getStatus().getDescription());

        // shipment не был добавлен
        GetShipmentRequest getShipmentRequest = GetShipmentRequest.newBuilder()
                .setShipmentId("SHP-001")
                .build();

        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-get-001"
        );

        StatusRuntimeException notFound = assertThrows(
                StatusRuntimeException.class,
                () -> stub.getShipment(getShipmentRequest)
        );

        assertEquals(Status.NOT_FOUND.getCode(), notFound.getStatus().getCode());
    }

    private static final String longString = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    @ParameterizedTest
    @ValueSource(strings = {"", " ", " corr-create-001", longString})
    void invalidHeaderReturnsInvalidArgument(String headerValue) {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                headerValue
        );

        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId("SHP-001")
                .setDestination("Moscow")
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.createShipment(createShipmentRequest)
        );

        assertEquals(Status.INVALID_ARGUMENT.getCode(), sre.getStatus().getCode());
        assertEquals("x-correlation-id header is invalid",  sre.getStatus().getDescription());

        // shipment не был добавлен
        GetShipmentRequest getShipmentRequest = GetShipmentRequest.newBuilder()
                .setShipmentId("SHP-001")
                .build();

        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-get-001"
        );

        StatusRuntimeException notFound = assertThrows(
                StatusRuntimeException.class,
                () -> stub.getShipment(getShipmentRequest)
        );

        assertEquals(Status.NOT_FOUND.getCode(), notFound.getStatus().getCode());
    }

    @Test
    void eachRequestHasItsOwnHeader() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

        CreateShipmentRequest firstRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId("SHP-001")
                .setDestination("Moscow")
                .build();

        var ignored = stub.createShipment(firstRequest);

        assertEquals(
                "corr-create-001",
                responseHeaders.get().get(GrpcMetadata.CORRELATION_ID_HEADER)
        );

        CreateShipmentRequest secondRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId("SHP-002")
                .setDestination("Moscow")
                .build();

        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-002"
        );

        ignored = stub.createShipment(secondRequest);

        assertEquals(
                "corr-create-002",
                responseHeaders.get().get(GrpcMetadata.CORRELATION_ID_HEADER)
        );
    }

    @Test
    void verifyNoTrailers() {
        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

        CreateShipmentRequest request = CreateShipmentRequest.newBuilder()
                .setShipmentId("SHP-001")
                .setDestination("Moscow")
                .build();

        var ignored = stub.createShipment(request);

        assertEquals(0, responseTrailers.get().keys().size());
    }
}
