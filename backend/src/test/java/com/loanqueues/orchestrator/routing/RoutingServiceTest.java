package com.loanqueues.orchestrator.routing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.loanqueues.orchestrator.rules.ApplicationFacts;
import com.loanqueues.orchestrator.rules.DatabaseRuleLoader;
import com.loanqueues.orchestrator.rules.PredicateParser;
import com.loanqueues.orchestrator.rules.RoutingRule;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RoutingServiceTest {

    private static final WorkQueue FALLBACK = queue(true);

    private final DatabaseRuleLoader loader = mock();
    private final QueueRepository queues = mock();
    private final RoutingService service = new RoutingService(loader, queues);

    @BeforeEach
    void setUp() {
        when(queues.getByName("DEFAULT_EXCEPTION_QUEUE")).thenReturn(FALLBACK);
    }

    @Test
    void usesMatchedQueue() {
        WorkQueue queue = queue(true, "GAP_STIP");
        RoutingRule rule = ruleFor(queue);

        assertThat(route("FUNDING")).isEqualTo(new RoutingDecision(queue, rule.id()));
    }

    @Test
    void noMatchFallsBackWithoutRule() {
        ruleFor(queue(true));

        assertThat(route("SOMETHING_ELSE")).isEqualTo(new RoutingDecision(FALLBACK, null));
    }

    @Test
    void ruleWithoutQueueClosesApplication() {
        ruleFor(null);

        assertThat(route("FUNDING").closesApplication()).isTrue();
    }

    @Test
    void unavailableQueueFallsBack() {
        ruleFor(queue(false, "GAP_STIP"));

        assertThat(route("FUNDING")).isEqualTo(new RoutingDecision(FALLBACK, null));
    }

    @Test
    void restrictedWorkWaitsInItsUnavailableQueue() {
        for (String skill : List.of("FRAUD_INVESTIGATION", "OUTBOUND_CALL")) {
            WorkQueue queue = queue(false, skill);
            ruleFor(queue);

            assertThat(route("FUNDING").queue()).isEqualTo(queue);
        }
    }

    @Test
    void rebalancedWorkMayStayOnlyInAnOpenQueueThatProtectsIt() {
        WorkQueue target = queue(true, "GAP_STIP");
        WorkQueue fraud = queue(true, "FRAUD_INVESTIGATION");
        assertThat(mayStay(queue(true), target)).isTrue();
        assertThat(mayStay(queue(false), target)).isFalse();
        assertThat(mayStay(queue(true), fraud)).isFalse();
        assertThat(mayStay(queue(true, "FRAUD_INVESTIGATION", "GAP_STIP"), fraud)).isTrue();
        assertThat(mayStay(new WorkQueue(UUID.randomUUID(), "wide", true, Set.of("FRAUD_INVESTIGATION"),
                Set.of("US_EAST", "APAC_OPS")), fraud)).isFalse();
    }

    private boolean mayStay(WorkQueue current, WorkQueue target) {
        when(queues.get(current.id())).thenReturn(current);
        return service.mayStay(current.id(), target);
    }

    private RoutingDecision route(String status) {
        return service.route(new ApplicationFacts("TX", status, List.of(), null, "US"));
    }

    private RoutingRule ruleFor(WorkQueue queue) {
        RoutingRule rule = new RoutingRule(UUID.randomUUID(), "rule", 10, queue == null ? null : queue.id(), null, null,
                PredicateParser.parse("{\"field\":\"appStatus\",\"op\":\"EQ\",\"value\":\"FUNDING\"}"));
        when(loader.activeRules()).thenReturn(List.of(rule));
        if (queue != null) {
            when(queues.get(queue.id())).thenReturn(queue);
        }
        return rule;
    }

    private static WorkQueue queue(boolean available, String... skills) {
        return new WorkQueue(UUID.randomUUID(), "queue", available, Set.of(skills), Set.of("US_EAST"));
    }
}
