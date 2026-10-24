package dev.ldv.shipment;

import dev.ldv.shipment.grpc.CreateShipmentRequest;
import dev.ldv.shipment.grpc.Shipment;
import dev.ldv.shipment.grpc.ShipmentStatus;
import dev.ldv.shipment.grpc.ShipmentTrackerGrpc;
import io.grpc.stub.StreamObserver;
import io.quarkus.grpc.GrpcService;
import io.quarkus.logging.Log;

@GrpcService
public class ShipmentTrackerService extends ShipmentTrackerGrpc.ShipmentTrackerImplBase {

    private final ShipmentRepository shipmentRepository;

    public ShipmentTrackerService(ShipmentRepository shipmentRepository) {
        this.shipmentRepository = shipmentRepository;
    }

    @Override
    public void createShipment(CreateShipmentRequest request, StreamObserver<Shipment> responseObserver) {
        Log.infof("Received CreateShipmentRequest: %s", request);

        Shipment newShipment = Shipment.newBuilder()
                .setShipmentId(request.getShipmentId())
                .setDestination(request.getDestination())
                .setStatus(ShipmentStatus.CREATED)
                .build();

        shipmentRepository.save(newShipment);
        responseObserver.onNext(newShipment);
        responseObserver.onCompleted();
    }
}
