package dev.ldv.shipment.grpcmeta;

import dev.ldv.shipment.error.ErrorCode;
import dev.ldv.shipment.error.ShipmentException;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.UUID;

@ApplicationScoped
public class GrpcErrorMapper {

    public StatusRuntimeException toStatusRuntimeException(Throwable throwable) {
        if (throwable instanceof ShipmentException shipmentException) {
            return mapShipmentException(shipmentException);
        } else {
            return mapUnknownException(throwable);
        }
    }

    public StatusRuntimeException getForInvalidOrMissingRequestHeaders(String description) {
        return Status.INVALID_ARGUMENT
                .withDescription(description)
                .asRuntimeException(prepareMetadata(GrpcErrorCode.INVALID_CORRELATION_ID.name()));
    }

    private StatusRuntimeException mapShipmentException(ShipmentException shipmentException) {
        if (shipmentException.getErrorCode() == null) {
            return mapUnknownException(shipmentException);
        } else {
            GrpcErrorCode grpcErrorCode = toGrpcErrorCode(shipmentException.getErrorCode());

            Status status = switch (shipmentException.getErrorCode()) {
                case EMPTY_SHIPMENT_ID,
                     EMPTY_DESTINATION,
                     UNSPECIFIED_STATUS -> Status.INVALID_ARGUMENT
                        .withDescription(shipmentException.getMessage());
                case SHIPMENT_NOT_FOUND -> Status.NOT_FOUND
                        .withDescription(shipmentException.getMessage());
                case SHIPMENT_ALREADY_EXISTS -> Status.ALREADY_EXISTS
                        .withDescription(shipmentException.getMessage());
                case INVALID_STATUS_TRANSITION -> Status.FAILED_PRECONDITION
                        .withDescription(shipmentException.getMessage());
            };

            Metadata trailers = prepareMetadata(grpcErrorCode.name());

            return status.asRuntimeException(trailers);
        }
    }

    private StatusRuntimeException mapUnknownException(Throwable throwable) {
        Metadata trailers = prepareMetadata(GrpcErrorCode.INTERNAL_ERROR.name());

        return Status.INTERNAL.withDescription("Internal server error").asRuntimeException(trailers);
    }

    private GrpcErrorCode toGrpcErrorCode(ErrorCode errorCode) {
        return switch (errorCode) {
            case EMPTY_SHIPMENT_ID -> GrpcErrorCode.INVALID_SHIPMENT_ID;
            case EMPTY_DESTINATION -> GrpcErrorCode.INVALID_DESTINATION;
            case UNSPECIFIED_STATUS -> GrpcErrorCode.INVALID_STATUS;
            case SHIPMENT_NOT_FOUND -> GrpcErrorCode.SHIPMENT_NOT_FOUND;
            case SHIPMENT_ALREADY_EXISTS -> GrpcErrorCode.SHIPMENT_ALREADY_EXISTS;
            case INVALID_STATUS_TRANSITION -> GrpcErrorCode.INVALID_STATUS_TRANSITION;
        };
    }

    private Metadata prepareMetadata(String errorCodeMessage) {
        Metadata trailers = new Metadata();
        trailers.put(GrpcMetadata.ERROR_CODE_TRAILER, errorCodeMessage);
        trailers.put(GrpcMetadata.ERROR_ID_TRAILER, UUID.randomUUID().toString());

        return trailers;
    }
}
