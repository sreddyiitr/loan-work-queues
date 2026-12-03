package com.loanqueues.orchestrator.rebalance;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class RebalanceGuardTest {

    private static final Set<String> US = Set.of("US_EAST", "US_WEST");
    private static final Set<String> ALL = Set.of("US_EAST", "US_WEST", "APAC_OPS");
    private static final RebalanceQueue INCOME = queue("SPECIALIST", true, Set.of("PROOF_OF_INCOME"), ALL, true);
    private static final RebalanceQueue GENERAL =
            queue("GENERALIST", true, Set.of("STIPULATIONS_GENERALIST"), ALL, false);

    @Test
    void transferNeedsAtLeastTheSameSkills() {
        ok(() -> RebalanceGuard.checkTransfer(INCOME,
                queue("SPECIALIST", true, Set.of("PROOF_OF_INCOME", "GAP_STIP"), US, false)));
        conflict(() -> RebalanceGuard.checkTransfer(INCOME, queue("SPECIALIST", true, Set.of("GAP_STIP"), ALL, false)));
        conflict(() -> RebalanceGuard.checkTransfer(INCOME, GENERAL));
        for (String skill : List.of("FRAUD_INVESTIGATION", "OUTBOUND_CALL")) {
            conflict(() -> RebalanceGuard.checkTransfer(
                    queue("STANDARD", true, Set.of(skill), US, false), queue("STANDARD", true, Set.of(), US, false)));
        }
    }

    @Test
    void everyMoveNeedsAnotherAvailableQueueWithoutNewGeographies() {
        conflict(() -> RebalanceGuard.checkTransfer(INCOME, INCOME));
        conflict(() -> RebalanceGuard.checkTransfer(INCOME,
                queue("SPECIALIST", false, Set.of("PROOF_OF_INCOME"), ALL, false)));
        conflict(() -> RebalanceGuard.checkTransfer(
                queue("SPECIALIST", true, Set.of(), US, false), queue("SPECIALIST", true, Set.of(), ALL, false)));
    }

    @Test
    void relaxationNeedsRelaxableSourceAndGeneralistTarget() {
        ok(() -> RebalanceGuard.checkRelaxation(INCOME, GENERAL, policy(ALL)));
        conflict(() -> RebalanceGuard.checkRelaxation(
                queue("SPECIALIST", true, Set.of("PROOF_OF_INCOME"), ALL, false), GENERAL, policy(ALL)));
        conflict(() -> RebalanceGuard.checkRelaxation(
                queue("SPECIALIST", true, Set.of("OUTBOUND_CALL"), ALL, true), GENERAL, policy(ALL)));
        conflict(() -> RebalanceGuard.checkRelaxation(
                queue("FRAUD", true, Set.of("FRAUD_INVESTIGATION"), ALL, true), GENERAL, policy(ALL)));
        conflict(() -> RebalanceGuard.checkRelaxation(INCOME,
                queue("SPECIALIST", true, Set.of("STIPULATIONS_GENERALIST"), ALL, false), policy(ALL)));
        conflict(() -> RebalanceGuard.checkRelaxation(INCOME,
                queue("GENERALIST", true, Set.of(), ALL, false), policy(ALL)));
        conflict(() -> RebalanceGuard.checkRelaxation(INCOME, GENERAL, policy(US)));
    }

    @Test
    void leastLoadedNeedsInterchangeableQueues() {
        RebalanceQueue base = queue("STANDARD", true, Set.of("GENERAL_OPS"), US, false);
        ok(() -> RebalanceGuard.checkInterchangeable(
                List.of(base, queue("STANDARD", true, Set.of("GENERAL_OPS"), US, false))));
        for (RebalanceQueue other : List.of(
                queue("STANDARD", false, Set.of("GENERAL_OPS"), US, false),
                queue("EXCEPTION", true, Set.of("GENERAL_OPS"), US, false),
                queue("STANDARD", true, Set.of(), US, false),
                queue("STANDARD", true, Set.of("GENERAL_OPS"), ALL, false))) {
            conflict(() -> RebalanceGuard.checkInterchangeable(List.of(base, other)));
        }
    }

    private static void ok(ThrowingCallable call) {
        assertThatCode(call).doesNotThrowAnyException();
    }

    private static void conflict(ThrowingCallable call) {
        assertThatThrownBy(call).hasMessageContaining("409");
    }

    private static RelaxationPolicy policy(Set<String> geographies) {
        return new RelaxationPolicy(UUID.randomUUID(), INCOME.id(), GENERAL.id(), geographies, 40, true);
    }

    private static RebalanceQueue queue(
            String type, boolean available, Set<String> skills, Set<String> geographies, boolean relaxable) {
        return new RebalanceQueue(UUID.randomUUID(), "queue", type, available, 10, skills, geographies, relaxable);
    }
}
