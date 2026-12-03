package com.loanqueues.orchestrator.rebalance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.loanqueues.orchestrator.rebalance.RebalancePlanner.Move;
import com.loanqueues.orchestrator.rebalance.RebalanceResult.Depth;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

class RebalanceServiceTest {

    private static final Set<String> US = Set.of("US_EAST");
    private static final RebalanceQueue INCOME = new RebalanceQueue(
            UUID.randomUUID(), "INCOME", "SPECIALIST", true, 50, Set.of("PROOF_OF_INCOME"), US, true);
    private static final RebalanceQueue INCOME_2 = new RebalanceQueue(
            UUID.randomUUID(), "INCOME_2", "SPECIALIST", true, 5, Set.of("PROOF_OF_INCOME"), US, true);
    private static final RebalanceQueue GENERAL = new RebalanceQueue(
            UUID.randomUUID(), "GENERAL", "GENERALIST", true, 100, Set.of("STIPULATIONS_GENERALIST"), US, false);

    private final RebalanceRepository repository = mock();
    private final PolicyRepository policies = mock();
    private final PlatformTransactionManager transactions = mock();
    private final SimpleTransactionStatus status = new SimpleTransactionStatus();
    private final RebalanceService service = new RebalanceService(repository, policies, transactions);

    @BeforeEach
    void setUp() {
        when(transactions.getTransaction(any())).thenReturn(status);
        when(repository.move(any(), any(), anyInt(), any(), eq(false), any())).thenAnswer(call -> call.getArgument(2));
        when(repository.move(any(), any(), anyInt(), any(), eq(true), any())).thenAnswer(call -> call.getArgument(2));
    }

    @Test
    void relaxationMovesExcessOverTheTriggerAndLogsIt() {
        queues(INCOME, GENERAL);
        policy();
        when(repository.depths(any())).thenReturn(Map.of(INCOME.id(), 60));

        RebalanceResult result = service.run(relax(false), "sam");

        assertThat(result.movedCount()).isEqualTo(20);
        assertThat(result.depths()).containsExactlyInAnyOrder(
                new Depth(INCOME.id(), "INCOME", 60, 40), new Depth(GENERAL.id(), "GENERAL", 0, 20));
        verify(repository).move(INCOME.id(), GENERAL.id(), 20, null, true, "sam");
        verify(repository).log(result.runId(), INCOME.id(), GENERAL.id(), Strategy.SKILL_RELAXATION, 20, "sam", "why");
        assertThat(status.isRollbackOnly()).isFalse();
        InOrder order = inOrder(repository);
        order.verify(repository).lockRun();
        order.verify(repository).lockQueues(any());
        order.verify(repository).depths(any());
    }

    @Test
    void dryRunRollsBackAndHasNoRunId() {
        queues(INCOME, GENERAL);
        policy();
        when(repository.depths(any())).thenReturn(Map.of(INCOME.id(), 60));

        RebalanceResult result = service.run(relax(true), "sam");

        assertThat(result.movedCount()).isEqualTo(20);
        assertThat(result.dryRun()).isTrue();
        assertThat(result.runId()).isNull();
        assertThat(status.isRollbackOnly()).isTrue();
    }

    @Test
    void relaxationNeedsAnActivePolicy() {
        queues(INCOME);
        when(policies.lockActive(INCOME.id())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.run(relax(false), "sam")).hasMessageContaining("409");
        queues();
        assertThatThrownBy(() -> service.run(relax(false), "sam")).hasMessageContaining("404");
    }

    @Test
    void spilloverStopsAtTheTargetThreshold() {
        queues(INCOME, INCOME_2);
        when(repository.depths(any())).thenReturn(Map.of(INCOME.id(), 60, INCOME_2.id(), 2));
        assertThat(service.run(transfer(Strategy.OVERFLOW_SPILLOVER, null, null), "sam").movedCount()).isEqualTo(3);
    }

    @Test
    void manualTransferReportsWhatReallyMoved() {
        queues(INCOME, INCOME_2);
        when(repository.depths(any())).thenReturn(Map.of(INCOME.id(), 60));
        when(repository.move(INCOME.id(), INCOME_2.id(), 10, "TX", false, "sam")).thenReturn(7);

        RebalanceResult result = service.run(transfer(Strategy.MANUAL_TRANSFER, 10, "TX"), "sam");

        assertThat(result.moves()).containsExactly(new Move(INCOME.id(), INCOME_2.id(), 7));
        assertThat(result.depths()).contains(new Depth(INCOME.id(), "INCOME", 60, 53));
    }

    @Test
    void leastLoadedEvensOutAndLogsEmptyRuns() {
        queues(INCOME, INCOME_2);
        when(repository.depths(any())).thenReturn(Map.of(INCOME.id(), 10));
        assertThat(service.run(even(INCOME.id(), INCOME_2.id()), "sam").movedCount()).isEqualTo(5);

        when(repository.depths(any())).thenReturn(Map.of());
        RebalanceResult empty = service.run(even(INCOME.id(), INCOME_2.id()), "sam");
        assertThat(empty.moves()).isEmpty();
        verify(repository).log(eq(empty.runId()), isNull(), isNull(), eq(Strategy.LEAST_LOADED), eq(0), eq("sam"), any());
    }

    @Test
    void unsafeMoveChangesNothing() {
        queues(INCOME, GENERAL);
        assertThatThrownBy(() -> service.run(new RebalanceRequest(Strategy.MANUAL_TRANSFER, INCOME.id(), GENERAL.id(),
                null, 1, null, null, null), "sam")).hasMessageContaining("409");
        verify(repository, never()).move(any(), any(), anyInt(), any(), eq(false), any());
    }

    @Test
    void invalidInputIsRejected() {
        UUID a = INCOME.id();
        UUID b = GENERAL.id();
        for (RebalanceRequest invalid : List.of(
                new RebalanceRequest(null, a, b, null, null, null, null, null),
                new RebalanceRequest(Strategy.SKILL_RELAXATION, null, null, null, null, null, null, null),
                new RebalanceRequest(Strategy.SKILL_RELAXATION, a, b, null, null, null, null, null),
                new RebalanceRequest(Strategy.OVERFLOW_SPILLOVER, a, b, null, 5, null, null, null),
                new RebalanceRequest(Strategy.OVERFLOW_SPILLOVER, a, b, null, null, "TX", null, null),
                new RebalanceRequest(Strategy.MANUAL_TRANSFER, a, b, null, null, null, null, null),
                new RebalanceRequest(Strategy.MANUAL_TRANSFER, a, b, null, 0, null, null, null),
                new RebalanceRequest(Strategy.MANUAL_TRANSFER, a, b, null, 1, "Texas", null, null),
                new RebalanceRequest(Strategy.MANUAL_TRANSFER, a, b, null, 1, null, "x".repeat(501), null),
                even(a),
                even(a, a))) {
            assertThatThrownBy(() -> service.run(invalid, "sam")).as(invalid.toString()).hasMessageContaining("400");
        }
        assertThatThrownBy(() -> service.run(relax(false), " ")).hasMessageContaining("400");
        verifyNoInteractions(repository);
    }

    private void queues(RebalanceQueue... queues) {
        when(repository.lockQueues(any())).thenReturn(Arrays.asList(queues));
    }

    private void policy() {
        when(policies.lockActive(INCOME.id())).thenReturn(Optional.of(
                new RelaxationPolicy(UUID.randomUUID(), INCOME.id(), GENERAL.id(), US, 40, true)));
    }

    private static RebalanceRequest relax(boolean dryRun) {
        return new RebalanceRequest(Strategy.SKILL_RELAXATION, INCOME.id(), null, null, null, null, "why", dryRun);
    }

    private static RebalanceRequest transfer(Strategy strategy, Integer count, String state) {
        return new RebalanceRequest(strategy, INCOME.id(), INCOME_2.id(), null, count, state, null, null);
    }

    private static RebalanceRequest even(UUID... ids) {
        return new RebalanceRequest(Strategy.LEAST_LOADED, null, null, List.of(ids), null, null, null, null);
    }
}
