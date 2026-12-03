package com.loanqueues.orchestrator.ingestion;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.loanqueues.orchestrator.routing.AssignmentService;
import com.loanqueues.orchestrator.routing.RoutingDecision;
import com.loanqueues.orchestrator.routing.RoutingService;
import com.loanqueues.orchestrator.rules.ApplicationFacts;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class IngestionServiceTest {

    private final ApplicationRepository applications = mock();
    private final ExternalApiClient externalApi = mock();
    private final RoutingService routing = mock();
    private final AssignmentService assignments = mock();

    @Test
    void locksBeforeFetchingThenStoresAndAssigns() {
        ApplicationFacts facts = new ApplicationFacts("TX", "FUNDED", List.of(), null, "US");
        ExternalApplication application = new ExternalApplication("APP-1", facts, "{}");
        RoutingDecision decision = new RoutingDecision(null, null);
        when(externalApi.fetch("APP-1")).thenReturn(application);
        when(routing.route(facts)).thenReturn(decision);

        new IngestionService(applications, externalApi, routing, assignments).process("APP-1");

        InOrder order = inOrder(applications, externalApi, assignments);
        order.verify(applications).lock("APP-1");
        order.verify(externalApi).fetch("APP-1");
        order.verify(applications).upsert(application);
        order.verify(assignments).apply("APP-1", decision);
    }
}
