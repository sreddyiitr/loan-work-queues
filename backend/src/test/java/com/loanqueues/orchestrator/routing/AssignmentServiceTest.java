package com.loanqueues.orchestrator.routing;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class AssignmentServiceTest {

    private static final String APP = "APP-1";
    private static final UUID ID = UUID.randomUUID();
    private static final UUID RULE = UUID.randomUUID();
    private static final UUID OLD_QUEUE = UUID.randomUUID();
    private static final RoutingDecision CLOSE = new RoutingDecision(null, RULE);

    private final AssignmentRepository repository = mock();
    private final RoutingService routing = mock();
    private final AssignmentService service = new AssignmentService(repository, routing);

    @AfterEach
    void nothingElseChanged() {
        verify(repository).lockActive(APP);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void createsAssignmentWhenNoneIsActive() {
        RoutingDecision decision = to(UUID.randomUUID());
        service.apply(APP, decision);
        verify(repository).isWorkFinished(APP);
        verify(repository).create(APP, decision.queue().id(), RULE);
    }

    @Test
    void finishedWorkIsNotCreatedAgain() {
        when(repository.isWorkFinished(APP)).thenReturn(true);
        service.apply(APP, to(UUID.randomUUID()));
        verify(repository).isWorkFinished(APP);
    }

    @Test
    void closingWithoutActiveAssignmentDoesNothing() {
        service.apply(APP, CLOSE);
    }

    @Test
    void closingCompletesReadyAssignment() {
        ready(RULE);
        service.apply(APP, CLOSE);
        verify(repository).complete(ID);
    }

    @Test
    void closingCompletesInProgressAssignment() {
        inProgress();
        service.apply(APP, CLOSE);
        verify(repository).complete(ID);
    }

    @Test
    void readyWorkMovesToNewQueue() {
        ready(RULE);
        RoutingDecision decision = to(UUID.randomUUID());
        service.apply(APP, decision);
        verify(repository).moveToReady(ID, decision.queue().id(), RULE);
    }

    @Test
    void duplicateEventChangesNothing() {
        ready(RULE);
        service.apply(APP, to(OLD_QUEUE));
    }

    @Test
    void sameQueueThroughAnotherRuleOnlyUpdatesRule() {
        ready(null);
        service.apply(APP, to(OLD_QUEUE));
        verify(repository).updateRule(ID, RULE);
    }

    @Test
    void inProgressWorkStaysWithAgentForUnrestrictedQueue() {
        inProgress();
        service.apply(APP, to(UUID.randomUUID(), "GAP_STIP"));
    }

    @Test
    void inProgressWorkLeavesAgentWithoutRestrictedSkill() {
        inProgress("PROOF_OF_INCOME", "OUTBOUND_CALL");
        RoutingDecision decision = to(UUID.randomUUID(), "FRAUD_INVESTIGATION");
        service.apply(APP, decision);
        verify(repository).moveToReady(ID, decision.queue().id(), RULE);
    }

    @Test
    void inProgressWorkStaysWithCertifiedAgent() {
        inProgress("OUTBOUND_CALL");
        service.apply(APP, to(UUID.randomUUID(), "OUTBOUND_CALL"));
    }

    @Test
    void inProgressWorkLeavesCertifiedAgentOutsideAllowedGeography() {
        inProgressIn("APAC_OPS", "FRAUD_INVESTIGATION");
        RoutingDecision decision = to(UUID.randomUUID(), "FRAUD_INVESTIGATION");
        service.apply(APP, decision);
        verify(repository).moveToReady(ID, decision.queue().id(), RULE);
    }

    @Test
    void rebalancedWorkStaysIfItMay() {
        rebalanced();
        RoutingDecision decision = to(UUID.randomUUID());
        when(routing.mayStay(OLD_QUEUE, decision.queue())).thenReturn(true);
        service.apply(APP, decision);
    }

    @Test
    void rebalancedWorkMovesIfItMayNotStay() {
        rebalanced();
        RoutingDecision decision = to(UUID.randomUUID());
        service.apply(APP, decision);
        verify(repository).moveToReady(ID, decision.queue().id(), RULE);
    }

    private void rebalanced() {
        when(repository.lockActive(APP))
                .thenReturn(Optional.of(new ActiveAssignment(ID, OLD_QUEUE, RULE, false, true, Set.of(), null)));
    }

    private void ready(UUID ruleId) {
        when(repository.lockActive(APP))
                .thenReturn(Optional.of(new ActiveAssignment(ID, OLD_QUEUE, ruleId, false, false, Set.of(), null)));
    }

    private void inProgress(String... agentSkills) {
        inProgressIn("US_EAST", agentSkills);
    }

    private void inProgressIn(String geography, String... agentSkills) {
        when(repository.lockActive(APP))
                .thenReturn(Optional.of(
                        new ActiveAssignment(ID, OLD_QUEUE, RULE, true, false, Set.of(agentSkills), geography)));
    }

    private static RoutingDecision to(UUID queueId, String... skills) {
        return new RoutingDecision(new WorkQueue(queueId, "queue", true, Set.of(skills), Set.of("US_EAST")), RULE);
    }
}
