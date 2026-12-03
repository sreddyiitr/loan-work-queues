package com.loanqueues.orchestrator.ingestion;

import com.loanqueues.orchestrator.routing.AssignmentService;
import com.loanqueues.orchestrator.routing.RoutingService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Brings one application up to date. All or nothing, and safe to repeat. */
@Service
public class IngestionService {

    private final ApplicationRepository applications;
    private final ExternalApiClient externalApi;
    private final RoutingService routing;
    private final AssignmentService assignments;

    public IngestionService(ApplicationRepository applications, ExternalApiClient externalApi,
            RoutingService routing, AssignmentService assignments) {
        this.applications = applications;
        this.externalApi = externalApi;
        this.routing = routing;
        this.assignments = assignments;
    }

    @Transactional
    public void process(String applicationId) {
        // Lock before fetching, or an older response could overwrite a newer one
        applications.lock(applicationId);
        ExternalApplication application = externalApi.fetch(applicationId);
        applications.upsert(application);
        assignments.apply(applicationId, routing.route(application.facts()));
    }
}
