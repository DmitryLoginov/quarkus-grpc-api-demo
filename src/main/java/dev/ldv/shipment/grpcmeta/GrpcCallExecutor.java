package dev.ldv.shipment.grpcmeta;

import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.function.Supplier;

@ApplicationScoped
public class GrpcCallExecutor {

    private final GrpcErrorMapper grpcErrorMapper;

    public GrpcCallExecutor(GrpcErrorMapper grpcErrorMapper) {
        this.grpcErrorMapper = grpcErrorMapper;
    }

    public <T> void executeUnaryCall(StreamObserver<T> streamObserver, Supplier<T> supplier) {
        T result;

        try {
            result = supplier.get();
        } catch (Throwable throwable) {
            StatusRuntimeException sre = grpcErrorMapper.toStatusRuntimeException(throwable);
            streamObserver.onError(sre);
            return;
        }

        streamObserver.onNext(result);
        streamObserver.onCompleted();
    }
}
