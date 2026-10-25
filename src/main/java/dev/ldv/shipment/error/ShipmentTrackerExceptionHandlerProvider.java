package dev.ldv.shipment.error;

import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.quarkus.grpc.ExceptionHandler;
import io.quarkus.grpc.ExceptionHandlerProvider;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;

@ApplicationScoped
public class ShipmentTrackerExceptionHandlerProvider implements ExceptionHandlerProvider {

    @Override
    public <ReqT, RespT> ExceptionHandler<ReqT, RespT> createHandler(ServerCall.Listener<ReqT> listener,
                                                                     ServerCall<ReqT, RespT> serverCall,
                                                                     Metadata metadata) {
        return new ShipmentTrackerExceptionHandler<>(listener, serverCall, metadata);
    }

    @Override
    public Throwable transform(Throwable t) {
        Log.warnf(t, "Error occurred while gRPC call");

        if (t instanceof ShipmentException shipmentException) {
            return switch (shipmentException.getErrorCode()) {
                case EMPTY_SHIPMENT_ID,
                     EMPTY_DESTINATION,
                     UNSPECIFIED_STATUS -> new StatusRuntimeException(Status.INVALID_ARGUMENT
                        .withDescription(shipmentException.getMessage()));
                case SHIPMENT_NOT_FOUND -> new StatusRuntimeException(Status.NOT_FOUND
                        .withDescription(shipmentException.getMessage()));
                case SHIPMENT_ALREADY_EXISTS -> new StatusRuntimeException(Status.ALREADY_EXISTS
                        .withDescription(shipmentException.getMessage()));
                case INVALID_STATUS_TRANSITION -> new StatusRuntimeException(Status.FAILED_PRECONDITION
                        .withDescription(shipmentException.getMessage()));
            };
        } else {
            return ExceptionHandlerProvider.toStatusException(t, true);
        }
    }

    private class ShipmentTrackerExceptionHandler<A, B> extends ExceptionHandler<A, B> {

        public ShipmentTrackerExceptionHandler(ServerCall.Listener<A> listener,
                                               ServerCall<A, B> call,
                                               Metadata metadata) {
            super(listener, call, metadata);
        }

        @Override
        protected void handleException(Throwable t, ServerCall<A, B> call, Metadata metadata) {
            Throwable transformed =
                    ShipmentTrackerExceptionHandlerProvider.this.transform(t);
            StatusRuntimeException sre =
                    (StatusRuntimeException) ExceptionHandlerProvider.toStatusException(transformed, true);
            Metadata trailers = sre.getTrailers() != null
                    ? sre.getTrailers()
                    : new Metadata();

            call.close(sre.getStatus(), trailers);
        }
    }
}
