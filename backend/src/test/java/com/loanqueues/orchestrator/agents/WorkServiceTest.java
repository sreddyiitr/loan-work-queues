package com.loanqueues.orchestrator.agents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.loanqueues.orchestrator.ingestion.ApplicationRepository;
import com.loanqueues.orchestrator.routing.AssignmentRepository;
import com.loanqueues.orchestrator.routing.RoutingDecision;
import com.loanqueues.orchestrator.routing.RoutingService;
import com.loanqueues.orchestrator.routing.WorkQueue;
import com.loanqueues.orchestrator.rules.ApplicationFacts;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorkServiceTest {

    private static final UUID AGENT = UUID.randomUUID();
    private static final UUID ITEM = UUID.randomUUID();
    private static final UUID QUEUE = UUID.randomUUID();
    private static final UUID OTHER_QUEUE = UUID.randomUUID();
    private static final ApplicationFacts FACTS = new ApplicationFacts("TX", "FUNDING", List.of(), null, "US");
    private static final WorkItem WORK = new WorkItem(ITEM, "APP-1", "queue", "TX", "FUNDING", List.of(), null, null);

    private final AgentRepository agents = mock();
    private final WorkRepository work = mock();
    private final ApplicationRepository applications = mock();
    private final RoutingService routing = mock();
    private final AssignmentRepository assignments = mock();
    private final WorkService service = new WorkService(agents, work, applications, routing, assignments);

    @Test
    void startsNextItem() {
        agent(true);
        when(work.findHeld(AGENT)).thenReturn(Optional.empty(), Optional.of(WORK));
        when(work.lockNextReady(AGENT)).thenReturn(Optional.of(ITEM));

        assertThat(service.next(AGENT, "AG-1")).contains(WORK);
        verify(work).start(ITEM, AGENT, "AG-1");
    }

    @Test
    void returnsHeldItemInsteadOfAnother() {
        agent(true);
        when(work.findHeld(AGENT)).thenReturn(Optional.of(WORK));

        assertThat(service.next(AGENT, "AG-1")).contains(WORK);
        verify(work, never()).lockNextReady(any());
    }

    @Test
    void noWorkIsEmpty() {
        agent(true);
        when(work.findHeld(AGENT)).thenReturn(Optional.empty());
        when(work.lockNextReady(AGENT)).thenReturn(Optional.empty());

        assertThat(service.next(AGENT, "AG-1")).isEmpty();
    }

    @Test
    void rejectsUnknownOtherAndInactiveAgents() {
        when(agents.lock(AGENT)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.next(AGENT, "AG-1")).hasMessageContaining("404");
        agent(true);
        assertThatThrownBy(() -> service.next(AGENT, "AG-2")).hasMessageContaining("403");
        agent(false);
        assertThatThrownBy(() -> service.next(AGENT, "AG-1")).hasMessageContaining("409");
    }

    @Test
    void completingUnchangedItemOnlyFinishesIt() {
        holding(false);
        service.complete(AGENT, ITEM, "AG-1");
        verify(work).complete(ITEM, "AG-1");
        verifyNoInteractions(routing, assignments);
    }

    @Test
    void completingChangedItemCreatesWorkOnlyInAnotherQueue() {
        holding(true);
        when(routing.route(FACTS)).thenReturn(to(QUEUE), new RoutingDecision(null, null), to(OTHER_QUEUE));
        service.complete(AGENT, ITEM, "AG-1");
        service.complete(AGENT, ITEM, "AG-1");
        verifyNoInteractions(assignments);

        service.complete(AGENT, ITEM, "AG-1");
        verify(assignments).create("APP-1", OTHER_QUEUE, null);
    }

    @Test
    void releaseReroutesOrCloses() {
        holding(false);
        when(routing.route(FACTS)).thenReturn(to(QUEUE), new RoutingDecision(null, null));
        service.release(AGENT, ITEM, "AG-1", false);
        verify(work).release(ITEM, QUEUE, null, "AG-1");
        service.release(AGENT, ITEM, "pat", true);
        verify(work).complete(ITEM, "pat");
    }

    @Test
    void releaseKeepsRebalancedItemInItsQueueIfItMayStay() {
        holding(false);
        when(work.lockHeld(ITEM, AGENT)).thenReturn(Optional.of(new HeldItem(QUEUE, false, true)));
        RoutingDecision decision = to(OTHER_QUEUE);
        when(routing.route(FACTS)).thenReturn(decision);
        when(routing.mayStay(QUEUE, decision.queue())).thenReturn(true, false);
        service.release(AGENT, ITEM, "AG-1", false);
        verify(work).release(ITEM, QUEUE, null, "AG-1");
        service.release(AGENT, ITEM, "AG-1", false);
        verify(work).release(ITEM, OTHER_QUEUE, null, "AG-1");
    }

    @Test
    void finishingChecksIdentityAndHolder() {
        holding(false);
        assertThatThrownBy(() -> service.complete(AGENT, ITEM, "AG-2")).hasMessageContaining("403");
        assertThatThrownBy(() -> service.release(AGENT, ITEM, "AG-2", false)).hasMessageContaining("403");
        assertThatThrownBy(() -> service.release(AGENT, ITEM, " ", true)).hasMessageContaining("400");

        when(work.lockHeld(ITEM, AGENT)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.complete(AGENT, ITEM, "AG-1")).hasMessageContaining("409");
        when(work.findApplicationId(ITEM)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.release(AGENT, ITEM, "AG-1", false)).hasMessageContaining("409");
        when(agents.find(AGENT)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.complete(AGENT, ITEM, "AG-1")).hasMessageContaining("404");
        assertThatThrownBy(() -> service.release(AGENT, ITEM, "AG-1", false)).hasMessageContaining("404");
    }

    private void holding(boolean dataChanged) {
        when(agents.find(AGENT))
                .thenReturn(Optional.of(new Agent(AGENT, "AG-1", "Test", "US_EAST", Set.of(), true)));
        when(work.findApplicationId(ITEM)).thenReturn(Optional.of("APP-1"));
        when(work.lockHeld(ITEM, AGENT)).thenReturn(Optional.of(new HeldItem(QUEUE, dataChanged, false)));
        when(applications.findFacts("APP-1")).thenReturn(FACTS);
    }

    private static RoutingDecision to(UUID queueId) {
        return new RoutingDecision(new WorkQueue(queueId, "queue", true, Set.of(), Set.of()), null);
    }

    private void agent(boolean active) {
        when(agents.lock(AGENT))
                .thenReturn(Optional.of(new Agent(AGENT, "AG-1", "Test", "US_EAST", Set.of(), active)));
    }
}
