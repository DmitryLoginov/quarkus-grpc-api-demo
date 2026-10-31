package dev.ldv.shipment.grpcmeta;

import io.grpc.Context;
import io.grpc.Metadata;

public final class GrpcMetadata {

    private GrpcMetadata() {
    }

    public static final Metadata.Key<String> CORRELATION_ID_HEADER =
            Metadata.Key.of("x-correlation-id", Metadata.ASCII_STRING_MARSHALLER);

    public static final Metadata.Key<String> ERROR_CODE_TRAILER =
            Metadata.Key.of("x-error-code", Metadata.ASCII_STRING_MARSHALLER);

    public static final Metadata.Key<String> ERROR_ID_TRAILER =
            Metadata.Key.of("x-error-id", Metadata.ASCII_STRING_MARSHALLER);

    public static final Context.Key<String> CORRELATION_ID_CONTEXT =
            Context.key("x-correlation-id");
}
