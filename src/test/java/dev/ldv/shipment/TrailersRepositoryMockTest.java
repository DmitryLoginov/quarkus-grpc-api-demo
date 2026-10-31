package dev.ldv.shipment;

import dev.ldv.shipment.grpc.CreateShipmentRequest;
import dev.ldv.shipment.grpc.ShipmentTrackerGrpc;
import dev.ldv.shipment.grpcmeta.GrpcErrorCode;
import dev.ldv.shipment.grpcmeta.GrpcMetadata;
import io.grpc.Channel;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import io.quarkus.grpc.GrpcClient;
import io.quarkus.test.InjectMock;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

@QuarkusTest
class TrailersRepositoryMockTest {

    @Inject
    @GrpcClient("shipment-tracker")
    Channel channel;

    @InjectMock
    ShipmentRepository shipmentRepository;

    ShipmentTrackerGrpc.ShipmentTrackerBlockingStub stub;
    Metadata requestHeaders;

    @BeforeEach
    void setUp() {
        requestHeaders = new Metadata();
        stub = ShipmentTrackerGrpc.newBlockingStub(channel).withInterceptors(
                MetadataUtils.newAttachHeadersInterceptor(requestHeaders),
                MetadataUtils.newCaptureMetadataInterceptor(
                        new AtomicReference<>(),
                        new AtomicReference<>()
                )
        );
    }

    @Test
    void shouldReturnInternalForUnexpectedRuntimeException() {
        Mockito
                .doThrow(new RuntimeException("database password: secret"))
                .when(shipmentRepository).save(Mockito.any());

        requestHeaders.put(
                GrpcMetadata.CORRELATION_ID_HEADER,
                "corr-create-001"
        );

        CreateShipmentRequest request = CreateShipmentRequest.newBuilder()
                .setShipmentId("id")
                .setDestination("destination")
                .build();

        StatusRuntimeException sre = assertThrows(
                StatusRuntimeException.class,
                () -> stub.createShipment(request)
        );

        assertEquals(Status.INTERNAL.getCode(), sre.getStatus().getCode());
        assertEquals("Internal server error", sre.getStatus().getDescription());
        assertFalse(sre.getMessage().contains("database password: secret"));

        Metadata trailers = sre.getTrailers();
        assertNotNull(trailers);

        String errorCode = trailers.get(GrpcMetadata.ERROR_CODE_TRAILER);
        String errorId = trailers.get(GrpcMetadata.ERROR_ID_TRAILER);
        assertNotNull(errorCode);
        assertNotNull(errorId);

        assertEquals(GrpcErrorCode.INTERNAL_ERROR.name(), errorCode);
        assertDoesNotThrow(
                () -> UUID.fromString(errorId)
        );
    }
}
