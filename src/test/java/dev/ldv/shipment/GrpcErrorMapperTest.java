package dev.ldv.shipment;

import dev.ldv.shipment.grpcmeta.GrpcErrorCode;
import dev.ldv.shipment.grpcmeta.GrpcErrorMapper;
import dev.ldv.shipment.grpcmeta.GrpcMetadata;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class GrpcErrorMapperTest {

    private static final GrpcErrorMapper grpcErrorMapper = new GrpcErrorMapper();

    @Test
    void shouldReturnInternalForUnexpectedRuntimeException() {
        RuntimeException runtimeException = new RuntimeException("database password: secret");

        StatusRuntimeException statusRuntimeException = grpcErrorMapper.toStatusRuntimeException(runtimeException);

        assertEquals(Status.INTERNAL.getCode(), statusRuntimeException.getStatus().getCode());
        assertEquals("Internal server error", statusRuntimeException.getStatus().getDescription());
        assertFalse(statusRuntimeException.getMessage().contains("database password: secret"));

        Metadata trailers = statusRuntimeException.getTrailers();
        assertNotNull(trailers);

        String errorCode = trailers.get(GrpcMetadata.ERROR_CODE_TRAILER);
        String errorId = trailers.get(GrpcMetadata.ERROR_ID_TRAILER);
        assertNotNull(errorCode);
        assertNotNull(errorId);

        assertEquals(GrpcErrorCode.INTERNAL_ERROR.name(), errorCode);

        assertDoesNotThrow(
                () -> UUID.fromString(errorId)
        );
    }
}
