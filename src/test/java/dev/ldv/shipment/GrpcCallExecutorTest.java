package dev.ldv.shipment;

import dev.ldv.shipment.grpcmeta.GrpcCallExecutor;
import dev.ldv.shipment.grpcmeta.GrpcErrorMapper;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertThrows;

@ExtendWith(MockitoExtension.class)
class GrpcCallExecutorTest {

    private final GrpcCallExecutor grpcCallExecutor = new GrpcCallExecutor(new GrpcErrorMapper());

    @Mock
    private StreamObserver<String> dummyStreamObserver;

    @AfterEach
    void tearDown() {
        Mockito.reset(dummyStreamObserver);
    }

    @Test
    void shouldExecuteOnErrorOnlyOnceForBusinessOperationException() {
        grpcCallExecutor.executeUnaryCall(
                dummyStreamObserver,
                () -> {
                    throw new RuntimeException("test");
                }
        );

        Mockito
                .verify(dummyStreamObserver, Mockito.times(1)).onError(Mockito.any());
        Mockito
                .verify(dummyStreamObserver, Mockito.times(0)).onNext(Mockito.any());
        Mockito
                .verify(dummyStreamObserver, Mockito.times(0)).onCompleted();
    }

    @Test
    void shouldExecuteOnNextAndOnCompletedForSuccessfulRequest() {
        grpcCallExecutor.executeUnaryCall(
                dummyStreamObserver,
                () -> "test"
        );

        Mockito
                .verify(dummyStreamObserver, Mockito.times(0)).onError(Mockito.any());

        InOrder inOrder = Mockito.inOrder(dummyStreamObserver);

        inOrder.verify(dummyStreamObserver, Mockito.times(1)).onNext(Mockito.any());
        inOrder.verify(dummyStreamObserver, Mockito.times(1)).onCompleted();
    }

    @Test
    void shouldNotTryToCompleteOrFailRequestIfObserverThrows() {
        Mockito
                .doThrow(RuntimeException.class)
                .when(dummyStreamObserver).onCompleted();

        assertThrows(
                RuntimeException.class,
                () -> grpcCallExecutor.executeUnaryCall(
                        dummyStreamObserver,
                        () -> "test"
                )
        );

        Mockito
                .verify(dummyStreamObserver, Mockito.times(1)).onCompleted();
        Mockito
                .verify(dummyStreamObserver, Mockito.times(0)).onError(Mockito.any());
    }
}
