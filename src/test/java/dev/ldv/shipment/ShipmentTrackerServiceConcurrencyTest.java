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

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
class ShipmentTrackerServiceConcurrencyTest {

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
    void shouldHandleConcurrentCreate() {
        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .build();

        ExecutorService executorService = Executors.newFixedThreadPool(2);
        int awaitTerminationSeconds = 2;

        try {
            List<CompletableFuture<Shipment>> futures = new ArrayList<>();
            int allOfTimeoutSeconds = 5;

            for (int i = 0; i < 2; i++) {
                futures.add(CompletableFuture.supplyAsync(
                                () -> stub.createShipment(createShipmentRequest),
                                executorService
                        )
                );
            }

            CompletableFuture<Void> allOf = CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]));
            assertThrows(ExecutionException.class, () -> allOf.get(allOfTimeoutSeconds, TimeUnit.SECONDS));

            var map = futures.stream()
                    .collect(Collectors.partitioningBy(CompletableFuture::isCompletedExceptionally));

            assertEquals(1, map.get(true).size());
            assertEquals(1, map.get(false).size());

            var exceptionalFuture = map.get(true).getFirst();

            try {
                exceptionalFuture.get();
            } catch (ExecutionException executionException) {
                assertInstanceOf(StatusRuntimeException.class, executionException.getCause());
                StatusRuntimeException sre = (StatusRuntimeException) executionException.getCause();
                assertEquals(Status.ALREADY_EXISTS.getCode(), sre.getStatus().getCode());
                assertEquals(
                        ShipmentErrorMessages.SHIPMENT_ALREADY_EXISTS.formatted(createShipmentRequest.getShipmentId()),
                        sre.getStatus().getDescription()
                );
            } catch (InterruptedException interruptedException) {
                Thread.currentThread().interrupt();
                fail("interrupted");
            }

            var successfulFuture = map.get(false).getFirst();

            try {
                Shipment shipment = successfulFuture.get();
                assertEquals(createShipmentRequest.getShipmentId(), shipment.getShipmentId());
                assertEquals(createShipmentRequest.getDestination(), shipment.getDestination());
                assertEquals(ShipmentStatus.CREATED, shipment.getStatus());
            } catch (ExecutionException e) {
                fail("failed: " + e.getCause().getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                fail("interrupted");
            }
        } finally {
            executorService.shutdown();

            try {
                if (!executorService.awaitTermination(awaitTerminationSeconds, TimeUnit.SECONDS)) {
                    executorService.shutdownNow();
                    if (!executorService.awaitTermination(awaitTerminationSeconds, TimeUnit.SECONDS)) {
                        fail("Executor did not terminate");
                    }
                }
            } catch (InterruptedException ignored) {
                executorService.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
    }

    @Test
    void shouldHandleConcurrentUpdate() {
        CreateShipmentRequest createShipmentRequest = CreateShipmentRequest.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .build();

        Shipment shipment = stub.createShipment(createShipmentRequest);

        UpdateShipmentStatusRequest updateShipmentStatusRequest = UpdateShipmentStatusRequest.newBuilder()
                .setShipmentId(shipment.getShipmentId())
                .setNewStatus(ShipmentStatus.IN_TRANSIT)
                .build();

        ExecutorService executorService = Executors.newFixedThreadPool(2);
        int awaitTerminationSeconds = 2;

        try {
            List<CompletableFuture<Shipment>> futures = new ArrayList<>();
            int allOfTimeoutSeconds = 5;

            for (int i = 0; i < 2; i++) {
                futures.add(CompletableFuture.supplyAsync(
                                () -> stub.updateShipmentStatus(updateShipmentStatusRequest),
                                executorService
                        )
                );
            }

            CompletableFuture<Void> allOf = CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]));
            assertThrows(ExecutionException.class, () -> allOf.get(allOfTimeoutSeconds, TimeUnit.SECONDS));

            var map = futures.stream()
                    .collect(Collectors.partitioningBy(CompletableFuture::isCompletedExceptionally));

            assertEquals(1, map.get(true).size());
            assertEquals(1, map.get(false).size());

            var exceptionalFuture = map.get(true).getFirst();

            try {
                exceptionalFuture.get();
            } catch (ExecutionException executionException) {
                assertInstanceOf(StatusRuntimeException.class, executionException.getCause());
                StatusRuntimeException sre = (StatusRuntimeException) executionException.getCause();
                assertEquals(Status.FAILED_PRECONDITION.getCode(), sre.getStatus().getCode());
                assertEquals(
                        ShipmentErrorMessages.INVALID_STATUS_TRANSITION.formatted(shipment.getShipmentId(), ShipmentStatus.IN_TRANSIT, ShipmentStatus.IN_TRANSIT),
                        sre.getStatus().getDescription()
                );
            } catch (InterruptedException interruptedException) {
                Thread.currentThread().interrupt();
                fail("interrupted");
            }

            var successfulFuture = map.get(false).getFirst();

            try {
                Shipment updatedShipment = successfulFuture.get();
                assertEquals(createShipmentRequest.getShipmentId(), updatedShipment.getShipmentId());
                assertEquals(createShipmentRequest.getDestination(), updatedShipment.getDestination());
                assertEquals(ShipmentStatus.IN_TRANSIT, updatedShipment.getStatus());
            } catch (ExecutionException e) {
                fail("failed: " + e.getCause().getMessage());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                fail("interrupted");
            }

            GetShipmentRequest getShipmentRequest = GetShipmentRequest.newBuilder()
                    .setShipmentId(shipment.getShipmentId())
                    .build();

            Shipment getShipmentResponse = stub.getShipment(getShipmentRequest);

            assertEquals(ShipmentStatus.IN_TRANSIT, getShipmentResponse.getStatus());
        } finally {
            executorService.shutdown();

            try {
                if (!executorService.awaitTermination(awaitTerminationSeconds, TimeUnit.SECONDS)) {
                    executorService.shutdownNow();
                    if (!executorService.awaitTermination(awaitTerminationSeconds, TimeUnit.SECONDS)) {
                        fail("Executor did not terminate");
                    }
                }
            } catch (InterruptedException ignored) {
                executorService.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
    }
}
