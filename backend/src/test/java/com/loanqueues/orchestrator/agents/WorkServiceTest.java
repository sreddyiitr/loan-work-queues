package com.loanqueues.orchestrator.agents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorkServiceTest {

    private static final UUID AGENT = UUID.randomUUID();
    private static final UUID ITEM = UUID.randomUUID();
    private static final WorkItem WORK = new WorkItem(ITEM, "APP-1", "queue", "TX", "FUNDING", List.of(), null, null);

    private final AgentRepository agents = mock();
    private final WorkRepository work = mock();
    private final WorkService service = new WorkService(agents, work);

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

    private void agent(boolean active) {
        when(agents.lock(AGENT))
                .thenReturn(Optional.of(new Agent(AGENT, "AG-1", "Test", "US_EAST", Set.of(), active)));
    }
}
