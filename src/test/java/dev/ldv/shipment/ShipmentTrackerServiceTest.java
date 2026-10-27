package dev.ldv.shipment;

import dev.ldv.shipment.grpc.*;
import dev.ldv.shipment.grpcmeta.GrpcMetadata;
import io.grpc.Channel;
import io.grpc.Metadata;
import io.grpc.stub.MetadataUtils;
import io.quarkus.grpc.GrpcClient;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.annotation.PostConstruct;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
class ShipmentTrackerServiceTest {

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

    @Test
    void getShipmentReturnsPreviouslyCreatedShipment() {
        CreateShipmentRequest request = CreateShipmentRequest.newBuilder()
                .setShipmentId("SHP-001")
                .setDestination("Moscow")
                .build();

        Shipment createdShipment = stub.createShipment(request);

        GetShipmentRequest getShipmentRequest = GetShipmentRequest.newBuilder()
                .setShipmentId(request.getShipmentId())
                .build();

        Shipment getShipmentResponse = stub.getShipment(getShipmentRequest);

        assertEquals(createdShipment.getShipmentId(), getShipmentResponse.getShipmentId());
        assertEquals(createdShipment.getDestination(), getShipmentResponse.getDestination());
        assertEquals(createdShipment.getStatus(), getShipmentResponse.getStatus());
    }

    @Test
    void shouldSaveShipmentWithTrailingWhitespaces() {
        CreateShipmentRequest request = CreateShipmentRequest.newBuilder()
                .setShipmentId(" SHP-001 ")
                .setDestination(" Moscow ")
                .build();

        Shipment createdShipment = stub.createShipment(request);

        assertEquals(request.getShipmentId(), createdShipment.getShipmentId());
        assertEquals(request.getDestination(), createdShipment.getDestination());

        GetShipmentRequest getShipmentRequest = GetShipmentRequest.newBuilder()
                .setShipmentId(request.getShipmentId())
                .build();

        Shipment getShipmentResponse = stub.getShipment(getShipmentRequest);

        assertEquals(createdShipment.getShipmentId(), getShipmentResponse.getShipmentId());
        assertEquals(createdShipment.getDestination(), getShipmentResponse.getDestination());
        assertEquals(createdShipment.getStatus(), getShipmentResponse.getStatus());
    }
}
