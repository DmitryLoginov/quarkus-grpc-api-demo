package dev.ldv.shipment;

import dev.ldv.shipment.error.ErrorCode;
import dev.ldv.shipment.error.ShipmentErrorMessages;
import dev.ldv.shipment.error.ShipmentException;
import dev.ldv.shipment.grpc.*;
import dev.ldv.shipment.grpcmeta.CorrelationIdServerInterceptor;
import dev.ldv.shipment.grpcmeta.GrpcCallExecutor;
import dev.ldv.shipment.grpcmeta.GrpcMetadata;
import io.grpc.stub.StreamObserver;
import io.quarkus.grpc.GrpcService;
import io.quarkus.grpc.RegisterInterceptor;
import io.quarkus.logging.Log;

import java.util.Optional;

@GrpcService
@RegisterInterceptor(CorrelationIdServerInterceptor.class)
public class ShipmentTrackerService extends ShipmentTrackerGrpc.ShipmentTrackerImplBase {

    private final ShipmentRepository shipmentRepository;
    private final GrpcCallExecutor grpcCallExecutor;

    public ShipmentTrackerService(ShipmentRepository shipmentRepository,
                                  GrpcCallExecutor grpcCallExecutor) {
        this.shipmentRepository = shipmentRepository;
        this.grpcCallExecutor = grpcCallExecutor;
    }

    @Override
    public void createShipment(CreateShipmentRequest request, StreamObserver<Shipment> responseObserver) {
        grpcCallExecutor.executeUnaryCall(
                responseObserver,
                () -> {
                    Log.infof("Received CreateShipmentRequest: %s", request);

                    String correlationId = GrpcMetadata.CORRELATION_ID_CONTEXT.get();
                    Log.infof("correlationId: %s", correlationId);

                    if (request.getShipmentId().trim().isEmpty()) {
                        throw new ShipmentException(ErrorCode.EMPTY_SHIPMENT_ID, ShipmentErrorMessages.EMPTY_SHIPMENT_ID);
                    }

                    if (request.getDestination().trim().isEmpty()) {
                        throw new ShipmentException(ErrorCode.EMPTY_DESTINATION, ShipmentErrorMessages.EMPTY_DESTINATION);
                    }

                    Shipment newShipment = Shipment.newBuilder()
                            .setShipmentId(request.getShipmentId())
                            .setDestination(request.getDestination())
                            .setStatus(ShipmentStatus.CREATED)
                            .build();

                    if (shipmentRepository.save(newShipment) != null) {
                        throw new ShipmentException(ErrorCode.SHIPMENT_ALREADY_EXISTS,
                                ShipmentErrorMessages.SHIPMENT_ALREADY_EXISTS.formatted(request.getShipmentId()));
                    }

                    return newShipment;
                }
        );
    }

    @Override
    public void getShipment(GetShipmentRequest request, StreamObserver<Shipment> responseObserver) {
        grpcCallExecutor.executeUnaryCall(
                responseObserver,
                () -> {
                    Log.infof("Received GetShipmentRequest: %s", request);

                    String correlationId = GrpcMetadata.CORRELATION_ID_CONTEXT.get();
                    Log.infof("correlationId: %s", correlationId);

                    if (request.getShipmentId().trim().isEmpty()) {
                        throw new ShipmentException(ErrorCode.EMPTY_SHIPMENT_ID, ShipmentErrorMessages.EMPTY_SHIPMENT_ID);
                    }

                    Optional<Shipment> shipment = shipmentRepository.findById(request.getShipmentId());

                    if (shipment.isEmpty()) {
                        throw new ShipmentException(ErrorCode.SHIPMENT_NOT_FOUND,
                                ShipmentErrorMessages.SHIPMENT_NOT_FOUND.formatted(request.getShipmentId()));
                    }

                    return shipment.get();
                }
        );
    }

    @Override
    public void updateShipmentStatus(UpdateShipmentStatusRequest request, StreamObserver<Shipment> responseObserver) {
        grpcCallExecutor.executeUnaryCall(
                responseObserver,
                () -> {
                    Log.infof("Received UpdateShipmentStatusRequest: %s", request);

                    String correlationId = GrpcMetadata.CORRELATION_ID_CONTEXT.get();
                    Log.infof("correlationId: %s", correlationId);

                    if (request.getNewStatus() == ShipmentStatus.SHIPMENT_STATUS_UNSPECIFIED
                            || request.getNewStatus() == ShipmentStatus.UNRECOGNIZED) {
                        throw new ShipmentException(ErrorCode.UNSPECIFIED_STATUS, ShipmentErrorMessages.NEW_STATUS_NOT_SPECIFIED);
                    }

                    if (request.getShipmentId().trim().isEmpty()) {
                        throw new ShipmentException(ErrorCode.EMPTY_SHIPMENT_ID, ShipmentErrorMessages.EMPTY_SHIPMENT_ID);
                    }

                    Shipment updatedShipment = shipmentRepository.update(request.getShipmentId(), persistentShipment -> {
                        Log.debugf("Validating transition...");
                        ShipmentStateValidator.validateTransition(persistentShipment, request.getNewStatus());

                        return Shipment.newBuilder()
                                .setShipmentId(persistentShipment.getShipmentId())
                                .setDestination(persistentShipment.getDestination())
                                .setStatus(request.getNewStatus())
                                .build();
                    });

                    if (updatedShipment == null) {
                        throw new ShipmentException(ErrorCode.SHIPMENT_NOT_FOUND,
                                ShipmentErrorMessages.SHIPMENT_NOT_FOUND.formatted(request.getShipmentId()));
                    }

                    Log.debugf("Updated shipment: %s", updatedShipment);

                    return updatedShipment;
                }
        );
    }
}
