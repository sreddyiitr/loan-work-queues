package com.loanqueues.orchestrator.simulation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.loanqueues.orchestrator.ingestion.ExternalApiClient;
import com.loanqueues.orchestrator.routing.QueueRepository;
import com.loanqueues.orchestrator.routing.RoutingService;
import com.loanqueues.orchestrator.routing.WorkQueue;
import com.loanqueues.orchestrator.rules.ApplicationFacts;
import com.loanqueues.orchestrator.rules.DatabaseRuleLoader;
import com.loanqueues.orchestrator.rules.Predicate;
import com.loanqueues.orchestrator.rules.PredicateParser;
import com.loanqueues.orchestrator.rules.RoutingRule;
import com.loanqueues.orchestrator.rules.RuleRequest;
import com.loanqueues.orchestrator.rules.RuleService;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

class SimulationServiceTest {

    private static final ApplicationFacts FACTS = new ApplicationFacts("TX", "FUNDING", List.of(), null, "US");
    private static final Predicate IS_TX =
            PredicateParser.parse("{\"field\":\"state\",\"op\":\"EQ\",\"value\":\"TX\"}");
    private static final WorkQueue SAVED = queue("SAVED");
    private static final WorkQueue DRAFT = queue("DRAFT");

    private final ExternalApiClient externalApi = mock();
    private final DatabaseRuleLoader loader = mock();
    private final QueueRepository queues = mock();
    private final RuleService rules = mock();
    private final SimulationService service =
            new SimulationService(externalApi, new RoutingService(loader, queues), loader, rules);

    @BeforeEach
    void setUp() {
        when(queues.get(SAVED.id())).thenReturn(SAVED);
        when(queues.get(DRAFT.id())).thenReturn(DRAFT);
        when(rules.validate(any())).thenReturn(IS_TX);
        when(loader.activeRules()).thenReturn(
                List.of(new RoutingRule(UUID.randomUUID(), "saved rule", 30, SAVED.id(), null, null, IS_TX)));
    }

    @Test
    void usesSavedRules() {
        assertThat(simulate(null).targetQueue()).isEqualTo("SAVED");
    }

    @Test
    void draftIsEvaluatedInOrderAndReplacesSameOrder() {
        assertThat(simulate(draft(25)).targetQueue()).isEqualTo("DRAFT");
        assertThat(simulate(draft(30)).targetQueue()).isEqualTo("DRAFT");
        assertThat(simulate(draft(35)).targetQueue()).isEqualTo("SAVED");
    }

    @Test
    void needsExactlyOneSource() {
        assertThatThrownBy(() -> service.simulate(new SimulationRequest("APP-1", FACTS, null)))
                .hasMessageContaining("400");
        assertThatThrownBy(() -> service.simulate(new SimulationRequest(null, null, null)))
                .hasMessageContaining("400");
    }

    @Test
    void externalFailureIsBadGateway() {
        when(externalApi.fetch("APP-1")).thenThrow(new ResourceAccessException("timeout"));
        assertThatThrownBy(() -> service.simulate(new SimulationRequest("APP-1", null, null)))
                .hasMessageContaining("502");
    }

    private SimulationResponse simulate(RuleRequest draft) {
        return service.simulate(new SimulationRequest(null, FACTS, draft));
    }

    private static RuleRequest draft(int order) {
        return new RuleRequest("draft rule", order, DRAFT.id(), null, null, null, null);
    }

    private static WorkQueue queue(String name) {
        return new WorkQueue(UUID.randomUUID(), name, true, Set.of(), Set.of());
    }
}
