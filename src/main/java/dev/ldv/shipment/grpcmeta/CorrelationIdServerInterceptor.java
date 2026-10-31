package dev.ldv.shipment.grpcmeta;

import io.grpc.*;
import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.regex.Pattern;

@ApplicationScoped
public class CorrelationIdServerInterceptor implements ServerInterceptor {

    private static final Pattern CORRELATION_ID_PATTERN =
            Pattern.compile("[A-Za-z0-9._-]+");

    private final GrpcErrorMapper grpcErrorMapper;

    public CorrelationIdServerInterceptor(GrpcErrorMapper grpcErrorMapper) {
        this.grpcErrorMapper = grpcErrorMapper;
    }

    @Override
    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(ServerCall<ReqT, RespT> call,
                                                                 Metadata headers,
                                                                 ServerCallHandler<ReqT, RespT> next) {
        String correlationId = headers.get(GrpcMetadata.CORRELATION_ID_HEADER);

        if (correlationId == null) {
            Log.warn("Correlation id header not found");
            return reject(call,
                    grpcErrorMapper.getForInvalidOrMissingRequestHeaders("x-correlation-id header is required"));
        }

        if (!isValid(correlationId)) {
            Log.warn("Correlation id header is invalid");
            return reject(call,
                    grpcErrorMapper.getForInvalidOrMissingRequestHeaders("x-correlation-id header is invalid"));
        }

        ServerCall<ReqT, RespT> responseHeaderCall =
                new ForwardingServerCall.SimpleForwardingServerCall<>(call) {
                    @Override
                    public void sendHeaders(Metadata responseHeaders) {
                        responseHeaders.put(GrpcMetadata.CORRELATION_ID_HEADER, correlationId);
                        super.sendHeaders(responseHeaders);
                    }
                };

        Context callContext = Context.current()
                .withValue(GrpcMetadata.CORRELATION_ID_CONTEXT, correlationId);

        return Contexts.interceptCall(
                callContext,
                responseHeaderCall,
                headers,
                next
        );
    }

    private boolean isValid(String value) {
        return !value.trim().isEmpty()
                && value.length() <= 64
                && CORRELATION_ID_PATTERN.matcher(value).matches();
    }

    private <ReqT, RespT> ServerCall.Listener<ReqT> reject(ServerCall<ReqT, RespT> call,
                                                           StatusRuntimeException statusRuntimeException) {
        call.close(
                statusRuntimeException.getStatus(),
                statusRuntimeException.getTrailers()
        );

        return new ServerCall.Listener<>() {
        };
    }
}
