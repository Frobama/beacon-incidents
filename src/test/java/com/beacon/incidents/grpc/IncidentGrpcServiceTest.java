package com.beacon.incidents.grpc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.beacon.common.v1.Severity;
import com.beacon.incidents.service.AlertReport;
import com.beacon.incidents.service.IncidentService;
import com.beacon.incidents.v1.ReportAlertRequest;
import com.beacon.incidents.v1.ReportAlertResponse;
import io.grpc.stub.StreamObserver;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class IncidentGrpcServiceTest {

    static final class Captura<T> implements StreamObserver<T> {
        T value;
        Throwable error;

        @Override
        public void onNext(T v) {
            this.value = v;
        }

        @Override
        public void onError(Throwable t) {
            this.error = t;
        }

        @Override
        public void onCompleted() {
        }
    }

    @Test
    void reportAlertDevuelveIncidenteYCreado() {
        UUID incidentId = UUID.randomUUID();
        IncidentService service = mock(IncidentService.class);
        when(service.reportAlert("a-1", "Latencia", "checkout", com.beacon.incidents.domain.Severity.HIGH))
                .thenReturn(new AlertReport(incidentId, true));

        Captura<ReportAlertResponse> observer = new Captura<>();
        new IncidentGrpcService(service).reportAlert(
                ReportAlertRequest.newBuilder()
                        .setAlertId("a-1")
                        .setTitle("Latencia")
                        .setService("checkout")
                        .setSeverity(Severity.SEVERITY_HIGH)
                        .build(),
                observer);

        assertNotNull(observer.value, () -> "error: " + observer.error);
        assertEquals(incidentId.toString(), observer.value.getIncidentId());
        assertTrue(observer.value.getIncidentCreated());
    }

    @Test
    void reportAlertSinSeveridadDevuelveInvalidArgument() {
        IncidentService service = mock(IncidentService.class);
        Captura<ReportAlertResponse> observer = new Captura<>();

        new IncidentGrpcService(service).reportAlert(
                ReportAlertRequest.newBuilder().setAlertId("a-1").build(), observer);

        assertNotNull(observer.error);
        assertEquals(io.grpc.Status.Code.INVALID_ARGUMENT,
                io.grpc.Status.fromThrowable(observer.error).getCode());
    }
}
