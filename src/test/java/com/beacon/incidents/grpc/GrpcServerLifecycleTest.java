package com.beacon.incidents.grpc;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.beacon.incidents.v1.GetIncidentRequest;
import com.beacon.incidents.v1.GetIncidentResponse;
import com.beacon.incidents.v1.IncidentServiceGrpc;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.stub.StreamObserver;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class GrpcServerLifecycleTest {

    @Test
    void stopWaitsForInFlightGrpcCall() throws Exception {
        CountDownLatch callStarted = new CountDownLatch(1);
        CountDownLatch finishCall = new CountDownLatch(1);
        IncidentGrpcService service = new IncidentGrpcService(null, null) {
            @Override
            public void getIncident(GetIncidentRequest request, StreamObserver<GetIncidentResponse> observer) {
                callStarted.countDown();
                try {
                    if (!finishCall.await(5, TimeUnit.SECONDS)) {
                        observer.onError(new IllegalStateException("test call timed out"));
                        return;
                    }
                    observer.onNext(GetIncidentResponse.newBuilder().build());
                    observer.onCompleted();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    observer.onError(e);
                }
            }
        };
        GrpcServerLifecycle lifecycle = new GrpcServerLifecycle(service, 0, Duration.ofSeconds(5));
        ExecutorService executor = Executors.newFixedThreadPool(2);
        ManagedChannel channel = null;

        try {
            lifecycle.start();
            channel = ManagedChannelBuilder.forAddress("localhost", lifecycle.getBoundPort())
                    .usePlaintext()
                    .build();
            ManagedChannel activeChannel = channel;
            Future<GetIncidentResponse> call = executor.submit(() ->
                    IncidentServiceGrpc.newBlockingStub(activeChannel)
                            .withDeadlineAfter(10, TimeUnit.SECONDS)
                            .getIncident(GetIncidentRequest.newBuilder().setId("test").build()));
            assertTrue(callStarted.await(5, TimeUnit.SECONDS));

            Future<?> shutdown = executor.submit(() -> lifecycle.stop());
            assertThrows(java.util.concurrent.TimeoutException.class,
                    () -> shutdown.get(150, TimeUnit.MILLISECONDS));
            assertFalse(shutdown.isDone());
            finishCall.countDown();

            assertTrue(call.get(5, TimeUnit.SECONDS).getIncident().getId().isEmpty());
            shutdown.get(5, TimeUnit.SECONDS);
            assertFalse(lifecycle.isRunning());
        } finally {
            finishCall.countDown();
            lifecycle.stop();
            if (channel != null) {
                channel.shutdownNow().awaitTermination(5, TimeUnit.SECONDS);
            }
            executor.shutdownNow();
        }
    }
}
