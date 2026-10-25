package dev.ldv.shipment;

import dev.ldv.shipment.error.ShipmentErrorMessages;
import dev.ldv.shipment.error.ShipmentException;
import dev.ldv.shipment.grpc.Shipment;
import dev.ldv.shipment.grpc.ShipmentStatus;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class InMemoryShipmentRepositoryConcurrencyTest {

    @Test
    void shouldHandleConcurrentCreate() throws InterruptedException {
        InMemoryShipmentRepository shipmentRepository = new InMemoryShipmentRepository();

        Shipment shipment = Shipment.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .setStatus(ShipmentStatus.CREATED)
                .build();

        int concurrentTasks = 2;
        CountDownLatch taskReadyLatch = new CountDownLatch(concurrentTasks);
        CountDownLatch releaseLatch = new CountDownLatch(1);

        int awaitReadiness = 2;
        int awaitRelease = 2;
        int awaitTermination = 2;

        var supplier = new Supplier<Shipment>() {
            @Override
            public Shipment get() {
                try {
                    taskReadyLatch.countDown();
                    assertTrue(releaseLatch.await(awaitRelease, TimeUnit.SECONDS));
                    return shipmentRepository.save(shipment);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("supplier thread was interrupted", e);
                }
            }
        };

        ExecutorService executorService = Executors.newFixedThreadPool(2);

        try {
            List<CompletableFuture<Shipment>> futures = new ArrayList<>();
            int allOfTimeout = 2;

            for (int i = 0; i < concurrentTasks; i++) {
                futures.add(CompletableFuture.supplyAsync(supplier, executorService));
            }

            assertTrue(taskReadyLatch.await(awaitReadiness, TimeUnit.SECONDS));
            releaseLatch.countDown();

            CompletableFuture<Void> allOf = CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]));
            assertDoesNotThrow(() -> allOf.get(allOfTimeout, TimeUnit.SECONDS));

            var results = futures.stream()
                    .map(CompletableFuture::join)
                    .toList();

            assertTrue(results.contains(null));
            assertTrue(results.contains(shipment));

            Optional<Shipment> savedShipment = shipmentRepository.findById(shipment.getShipmentId());
            assertTrue(savedShipment.isPresent());
            assertEquals(shipment, savedShipment.get());
        } finally {
            releaseLatch.countDown();
            executorService.shutdown();

            try {
                if (!executorService.awaitTermination(awaitTermination, TimeUnit.SECONDS)) {
                    executorService.shutdownNow();
                    if (!executorService.awaitTermination(awaitTermination, TimeUnit.SECONDS)) {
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
    void shouldHandleConcurrentUpdate() throws InterruptedException {
        InMemoryShipmentRepository shipmentRepository = new InMemoryShipmentRepository();

        Shipment shipment = Shipment.newBuilder()
                .setShipmentId(UUID.randomUUID().toString())
                .setDestination("destination")
                .setStatus(ShipmentStatus.CREATED)
                .build();

        shipmentRepository.save(shipment);

        int concurrentTasks = 2;
        CountDownLatch taskReadyLatch = new CountDownLatch(concurrentTasks);
        CountDownLatch releaseLatch = new CountDownLatch(1);

        int awaitReadiness = 2;
        int awaitRelease = 2;
        int awaitTermination = 2;

        var supplier = new Supplier<Shipment>() {
            @Override
            public Shipment get() {
                try {
                    taskReadyLatch.countDown();
                    assertTrue(releaseLatch.await(awaitRelease, TimeUnit.SECONDS));
                    return shipmentRepository.update(shipment.getShipmentId(), persistentShipment -> {
                        ShipmentStateValidator.validateTransition(persistentShipment, ShipmentStatus.IN_TRANSIT);

                        return Shipment.newBuilder()
                                .setShipmentId(persistentShipment.getShipmentId())
                                .setDestination(persistentShipment.getDestination())
                                .setStatus(ShipmentStatus.IN_TRANSIT)
                                .build();
                    });
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("supplier thread was interrupted", e);
                }
            }
        };

        ExecutorService executorService = Executors.newFixedThreadPool(2);

        try {
            List<CompletableFuture<Shipment>> futures = new ArrayList<>();
            int allOfTimeout = 2;

            for (int i = 0; i < concurrentTasks; i++) {
                futures.add(CompletableFuture.supplyAsync(supplier, executorService));
            }

            assertTrue(taskReadyLatch.await(awaitReadiness, TimeUnit.SECONDS));
            releaseLatch.countDown();

            CompletableFuture<Void> allOf = CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]));
            assertThrows(ExecutionException.class, () -> allOf.get(allOfTimeout, TimeUnit.SECONDS));

            var map = futures.stream()
                    .collect(Collectors.partitioningBy(CompletableFuture::isCompletedExceptionally));

            assertEquals(1, map.get(true).size());
            assertEquals(1, map.get(false).size());

            var exceptionalFuture = map.get(true).getFirst();

            try {
                exceptionalFuture.get();
            } catch (ExecutionException executionException) {
                assertInstanceOf(ShipmentException.class, executionException.getCause());
                ShipmentException shipmentException = (ShipmentException) executionException.getCause();
                assertEquals(
                        ShipmentErrorMessages.INVALID_STATUS_TRANSITION.formatted(shipment.getShipmentId(), ShipmentStatus.IN_TRANSIT, ShipmentStatus.IN_TRANSIT),
                        shipmentException.getMessage()
                );
            }

            var successfulFuture = map.get(false).getFirst();

            try {
                Shipment updatedShipment = successfulFuture.get();
                assertEquals(shipment.getShipmentId(), updatedShipment.getShipmentId());
                assertEquals(shipment.getDestination(), updatedShipment.getDestination());
                assertEquals(ShipmentStatus.IN_TRANSIT, updatedShipment.getStatus());
            } catch (ExecutionException e) {
                fail("failed: " + e.getCause().getMessage());
            }

            Optional<Shipment> finalShipmentState = shipmentRepository.findById(shipment.getShipmentId());
            assertTrue(finalShipmentState.isPresent());
            assertEquals(ShipmentStatus.IN_TRANSIT, finalShipmentState.get().getStatus());
        } finally {
            releaseLatch.countDown();
            executorService.shutdown();

            try {
                if (!executorService.awaitTermination(awaitTermination, TimeUnit.SECONDS)) {
                    executorService.shutdownNow();
                    if (!executorService.awaitTermination(awaitTermination, TimeUnit.SECONDS)) {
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
