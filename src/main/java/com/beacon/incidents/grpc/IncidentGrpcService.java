package com.beacon.incidents.grpc;

import com.beacon.incidents.domain.TimelineEntry;
import com.beacon.incidents.domain.Postmortem;
import com.beacon.incidents.service.PostmortemPublishResult;
import com.beacon.incidents.service.ReportAlertResult;
import com.beacon.incidents.service.IncidentPage;
import com.beacon.incidents.service.IncidentService;
import com.beacon.incidents.service.RunbookExecutionPage;
import com.beacon.incidents.service.RunbookExecutionService;
import com.beacon.incidents.service.IncidentView;
import com.beacon.incidents.domain.RunbookExecution;
import com.beacon.incidents.v1.ApproveRunbookExecutionRequest;
import com.beacon.incidents.v1.ApproveRunbookExecutionResponse;
import com.beacon.incidents.v1.CompleteRunbookExecutionRequest;
import com.beacon.incidents.v1.CompleteRunbookExecutionResponse;
import com.beacon.incidents.v1.CreateRunbookExecutionRequest;
import com.beacon.incidents.v1.CreateRunbookExecutionResponse;
import com.beacon.incidents.v1.GetRunbookExecutionRequest;
import com.beacon.incidents.v1.GetRunbookExecutionResponse;
import com.beacon.incidents.v1.ListRunbookExecutionsRequest;
import com.beacon.incidents.v1.ListRunbookExecutionsResponse;
import com.beacon.incidents.v1.RejectRunbookExecutionRequest;
import com.beacon.incidents.v1.RejectRunbookExecutionResponse;
import com.beacon.incidents.v1.StartRunbookExecutionRequest;
import com.beacon.incidents.v1.StartRunbookExecutionResponse;
import com.beacon.incidents.v1.AddTimelineEntryRequest;
import com.beacon.incidents.v1.AddTimelineEntryResponse;
import com.beacon.incidents.v1.CreateIncidentRequest;
import com.beacon.incidents.v1.CreateIncidentResponse;
import com.beacon.incidents.v1.GetIncidentRequest;
import com.beacon.incidents.v1.GetIncidentResponse;
import com.beacon.incidents.v1.IncidentServiceGrpc;
import com.beacon.incidents.v1.ListIncidentsRequest;
import com.beacon.incidents.v1.ListIncidentsResponse;
import com.beacon.incidents.v1.ReportAlertRequest;
import com.beacon.incidents.v1.ReportAlertResponse;
import com.beacon.incidents.v1.UpdateStatusRequest;
import com.beacon.incidents.v1.UpdateStatusResponse;
import io.grpc.stub.StreamObserver;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class IncidentGrpcService extends IncidentServiceGrpc.IncidentServiceImplBase {

    private final IncidentService service;
    private final RunbookExecutionService runbooks;

    public IncidentGrpcService(IncidentService service, RunbookExecutionService runbooks) {
        this.service = service;
        this.runbooks = runbooks;
    }

    @Override
    public void createIncident(CreateIncidentRequest request, StreamObserver<CreateIncidentResponse> observer) {
        GrpcCalls.handle(observer, () -> {
            IncidentView view = service.create(
                    request.getTitle(),
                    request.getService(),
                    ProtoMapper.severityRequired(request.getSeverity()),
                    request.getActor());
            return CreateIncidentResponse.newBuilder()
                    .setIncident(ProtoMapper.incidentToProto(view.incident(), view.timeline()))
                    .build();
        });
    }

    @Override
    public void reportAlert(ReportAlertRequest request, StreamObserver<ReportAlertResponse> observer) {
        GrpcCalls.handle(observer, () -> {
            Instant receivedAt = request.hasReceivedAt()
                    ? ProtoMapper.toInstant(request.getReceivedAt())
                    : null;
            ReportAlertResult result = service.reportAlert(
                    request.getAlertId(),
                    request.getTitle(),
                    request.getService(),
                    ProtoMapper.severityRequired(request.getSeverity()),
                    receivedAt);
            return ReportAlertResponse.newBuilder()
                    .setIncidentId(result.incidentId().toString())
                    .setIncidentCreated(result.incidentCreated())
                    .build();
        });
    }

    @Override
    public void getIncident(GetIncidentRequest request, StreamObserver<GetIncidentResponse> observer) {
        GrpcCalls.handle(observer, () -> {
            IncidentView view = service.get(UUID.fromString(request.getId()));
            return GetIncidentResponse.newBuilder()
                    .setIncident(ProtoMapper.incidentToProto(view.incident(), view.timeline()))
                    .build();
        });
    }

    @Override
    public void listIncidents(ListIncidentsRequest request, StreamObserver<ListIncidentsResponse> observer) {
        GrpcCalls.handle(observer, () -> {
            int pageIndex = parsePageToken(request.getPageToken());
            String serviceFilter = request.getService().isBlank() ? null : request.getService();
            IncidentPage page = service.list(
                    ProtoMapper.statusOrNull(request.getStatus()),
                    ProtoMapper.severityOrNull(request.getSeverity()),
                    serviceFilter,
                    request.getPageSize(),
                    pageIndex);

            ListIncidentsResponse.Builder response = ListIncidentsResponse.newBuilder();
            // En el listado el timeline va vacío por eficiencia.
            page.items().forEach(i -> response.addIncidents(ProtoMapper.incidentToProto(i, List.of())));
            if (page.hasNext()) {
                response.setNextPageToken(String.valueOf(pageIndex + 1));
            }
            return response.build();
        });
    }

    @Override
    public void updateStatus(UpdateStatusRequest request, StreamObserver<UpdateStatusResponse> observer) {
        GrpcCalls.handle(observer, () -> {
            IncidentView view = service.updateStatus(
                    UUID.fromString(request.getId()),
                    ProtoMapper.statusRequired(request.getStatus()),
                    request.getActor());
            return UpdateStatusResponse.newBuilder()
                    .setIncident(ProtoMapper.incidentToProto(view.incident(), view.timeline()))
                    .build();
        });
    }

    @Override
    public void addTimelineEntry(AddTimelineEntryRequest request,
                                 StreamObserver<AddTimelineEntryResponse> observer) {
        GrpcCalls.handle(observer, () -> {
            TimelineEntry entry = service.addTimelineEntry(
                    UUID.fromString(request.getIncidentId()),
                    ProtoMapper.kindRequired(request.getKind()),
                    request.getMessage(),
                    request.getActor());
            return AddTimelineEntryResponse.newBuilder()
                    .setEntry(ProtoMapper.entryToProto(entry))
                    .build();
        });
    }

    @Override
    public void getPostmortem(com.beacon.incidents.v1.GetPostmortemRequest request,
                              StreamObserver<com.beacon.incidents.v1.GetPostmortemResponse> observer) {
        GrpcCalls.handle(observer, () -> com.beacon.incidents.v1.GetPostmortemResponse.newBuilder()
                .setPostmortem(ProtoMapper.postmortemToProto(
                        service.getPostmortem(UUID.fromString(request.getIncidentId()))))
                .build());
    }

    @Override
    public void savePostmortem(com.beacon.incidents.v1.SavePostmortemRequest request,
                               StreamObserver<com.beacon.incidents.v1.SavePostmortemResponse> observer) {
        GrpcCalls.handle(observer, () -> {
            Postmortem postmortem = service.savePostmortem(
                    UUID.fromString(request.getIncidentId()),
                    request.getContentMarkdown(),
                    ProtoMapper.postmortemOriginRequired(request.getOrigin()),
                    request.getActor());
            return com.beacon.incidents.v1.SavePostmortemResponse.newBuilder()
                    .setPostmortem(ProtoMapper.postmortemToProto(postmortem))
                    .build();
        });
    }

    @Override
    public void publishPostmortem(com.beacon.incidents.v1.PublishPostmortemRequest request,
                                  StreamObserver<com.beacon.incidents.v1.PublishPostmortemResponse> observer) {
        GrpcCalls.handle(observer, () -> {
            PostmortemPublishResult result = service.publishPostmortem(
                    UUID.fromString(request.getIncidentId()), request.getActor());
            return com.beacon.incidents.v1.PublishPostmortemResponse.newBuilder()
                    .setPostmortem(ProtoMapper.postmortemToProto(result.postmortem()))
                    .setIncidentStatus(ProtoMapper.statusToProto(result.incident().getStatus()))
                    .build();
        });
    }

    @Override
    public void updateSeverity(com.beacon.incidents.v1.UpdateSeverityRequest request,
                               StreamObserver<com.beacon.incidents.v1.UpdateSeverityResponse> observer) {
        GrpcCalls.handle(observer, () -> {
            IncidentView view = service.updateSeverity(
                    UUID.fromString(request.getId()),
                    ProtoMapper.severityRequired(request.getSeverity()),
                    request.getActor());
            return com.beacon.incidents.v1.UpdateSeverityResponse.newBuilder()
                    .setIncident(ProtoMapper.incidentToProto(view.incident(), view.timeline()))
                    .build();
        });
    }

    // ---------- Fase 5B: ejecuciones de runbooks ----------

    @Override
    public void createRunbookExecution(CreateRunbookExecutionRequest request,
                                       StreamObserver<CreateRunbookExecutionResponse> observer) {
        GrpcCalls.handle(observer, () -> {
            RunbookExecution execution = runbooks.create(
                    UUID.fromString(request.getIncidentId()),
                    request.getRunbookId(),
                    request.getParamsMap(),
                    ProtoMapper.runbookRiskRequired(request.getRisk()),
                    request.getRequestedBy());
            return CreateRunbookExecutionResponse.newBuilder()
                    .setExecution(ProtoMapper.runbookExecutionToProto(execution))
                    .build();
        });
    }

    @Override
    public void getRunbookExecution(GetRunbookExecutionRequest request,
                                    StreamObserver<GetRunbookExecutionResponse> observer) {
        GrpcCalls.handle(observer, () -> GetRunbookExecutionResponse.newBuilder()
                .setExecution(ProtoMapper.runbookExecutionToProto(
                        runbooks.get(UUID.fromString(request.getId()))))
                .build());
    }

    @Override
    public void listRunbookExecutions(ListRunbookExecutionsRequest request,
                                      StreamObserver<ListRunbookExecutionsResponse> observer) {
        GrpcCalls.handle(observer, () -> {
            int pageIndex = parsePageToken(request.getPageToken());
            UUID incidentId = request.getIncidentId().isBlank()
                    ? null : UUID.fromString(request.getIncidentId());
            RunbookExecutionPage page = runbooks.list(
                    incidentId,
                    ProtoMapper.runbookStatusOrNull(request.getStatus()),
                    request.getPageSize(),
                    pageIndex);
            ListRunbookExecutionsResponse.Builder response = ListRunbookExecutionsResponse.newBuilder();
            page.items().forEach(e -> response.addExecutions(ProtoMapper.runbookExecutionToProto(e)));
            if (page.hasNext()) {
                response.setNextPageToken(String.valueOf(pageIndex + 1));
            }
            return response.build();
        });
    }

    @Override
    public void approveRunbookExecution(ApproveRunbookExecutionRequest request,
                                        StreamObserver<ApproveRunbookExecutionResponse> observer) {
        GrpcCalls.handle(observer, () -> ApproveRunbookExecutionResponse.newBuilder()
                .setExecution(ProtoMapper.runbookExecutionToProto(
                        runbooks.approve(UUID.fromString(request.getId()), request.getApprovedBy())))
                .build());
    }

    @Override
    public void rejectRunbookExecution(RejectRunbookExecutionRequest request,
                                       StreamObserver<RejectRunbookExecutionResponse> observer) {
        GrpcCalls.handle(observer, () -> RejectRunbookExecutionResponse.newBuilder()
                .setExecution(ProtoMapper.runbookExecutionToProto(
                        runbooks.reject(UUID.fromString(request.getId()), request.getRejectedBy(),
                                request.getReason())))
                .build());
    }

    @Override
    public void startRunbookExecution(StartRunbookExecutionRequest request,
                                      StreamObserver<StartRunbookExecutionResponse> observer) {
        GrpcCalls.handle(observer, () -> StartRunbookExecutionResponse.newBuilder()
                .setExecution(ProtoMapper.runbookExecutionToProto(
                        runbooks.start(UUID.fromString(request.getId()), request.getActor())))
                .build());
    }

    @Override
    public void completeRunbookExecution(CompleteRunbookExecutionRequest request,
                                         StreamObserver<CompleteRunbookExecutionResponse> observer) {
        GrpcCalls.handle(observer, () -> CompleteRunbookExecutionResponse.newBuilder()
                .setExecution(ProtoMapper.runbookExecutionToProto(
                        runbooks.complete(UUID.fromString(request.getId()), request.getSuccess(),
                                request.getResultSummary(), request.getActor())))
                .build());
    }

    private static int parsePageToken(String token) {
        if (token == null || token.isBlank()) {
            return 0;
        }
        int index = Integer.parseInt(token); // NumberFormatException -> INVALID_ARGUMENT
        if (index < 0) {
            throw new IllegalArgumentException("invalid page_token");
        }
        return index;
    }
}
