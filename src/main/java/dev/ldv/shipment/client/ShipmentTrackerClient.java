package dev.ldv.shipment.client;

import dev.ldv.shipment.grpc.*;
import dev.ldv.shipment.grpcmeta.GrpcMetadata;
import io.grpc.Channel;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import io.quarkus.grpc.GrpcClient;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class ShipmentTrackerClient {

    private final ShipmentTrackerGrpc.ShipmentTrackerBlockingStub blockingStub;

    public ShipmentTrackerClient(@GrpcClient("shipment-tracker") Channel channel) {
        this.blockingStub = ShipmentTrackerGrpc.newBlockingStub(channel);
    }

    public ShipmentClientResult createShipment(String correlationId, String shipmentId, String destination) {
        var stub = blockingStub.withInterceptors(MetadataUtils.newAttachHeadersInterceptor(requestHeaders(correlationId)));

        var request = CreateShipmentRequest.newBuilder()
                .setShipmentId(shipmentId)
                .setDestination(destination)
                .build();

        try {
            return new ShipmentClientResult.Success(stub.createShipment(request));
        } catch (StatusRuntimeException sre) {
            return constructFailure(sre);
        }
    }

    public ShipmentClientResult getShipment(String correlationId, String shipmentId) {
        var stub = blockingStub.withInterceptors(MetadataUtils.newAttachHeadersInterceptor(requestHeaders(correlationId)));

        var request = GetShipmentRequest.newBuilder()
                .setShipmentId(shipmentId)
                .build();

        try {
            return new ShipmentClientResult.Success(stub.getShipment(request));
        } catch (StatusRuntimeException sre) {
            return constructFailure(sre);
        }
    }

    public ShipmentClientResult updateShipmentStatus(String correlationId,
                                                     String shipmentId,
                                                     ShipmentStatus newStatus) {
        var stub = blockingStub.withInterceptors(MetadataUtils.newAttachHeadersInterceptor(requestHeaders(correlationId)));

        var request = UpdateShipmentStatusRequest.newBuilder()
                .setShipmentId(shipmentId)
                .setNewStatus(newStatus)
                .build();

        try {
            return new ShipmentClientResult.Success(stub.updateShipmentStatus(request));
        } catch (StatusRuntimeException sre) {
            return constructFailure(sre);
        }
    }

    private Metadata requestHeaders(String correlationId) {
        Metadata metadata = new Metadata();
        metadata.put(GrpcMetadata.CORRELATION_ID_HEADER, correlationId);

        return metadata;
    }

    private ShipmentClientResult.Failure constructFailure(StatusRuntimeException sre) {
        Metadata trailers = sre.getTrailers();

        Status.Code statusCode = sre.getStatus().getCode();
        String description = sre.getStatus().getDescription();
        String errorCode = trailers == null ? null : trailers.get(GrpcMetadata.ERROR_CODE_TRAILER);
        String errorId = trailers == null ? null : trailers.get(GrpcMetadata.ERROR_ID_TRAILER);

        return new ShipmentClientResult.Failure(statusCode, description, errorCode, errorId);
    }
}
