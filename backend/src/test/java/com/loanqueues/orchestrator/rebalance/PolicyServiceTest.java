package com.loanqueues.orchestrator.rebalance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

class PolicyServiceTest {

    private static final Set<String> US = Set.of("US_EAST");
    private static final UUID ID = UUID.randomUUID();
    private static final RebalanceQueue SOURCE = new RebalanceQueue(
            UUID.randomUUID(), "INCOME", "SPECIALIST", true, 50, Set.of("PROOF_OF_INCOME"), US, true);
    private static final RebalanceQueue FALLBACK = new RebalanceQueue(
            UUID.randomUUID(), "GENERAL", "GENERALIST", true, 100, Set.of("STIPULATIONS_GENERALIST"), US, false);

    private final PolicyRepository policies = mock();
    private final RebalanceRepository rebalances = mock();
    private final PolicyService service = new PolicyService(policies, rebalances);

    @BeforeEach
    void setUp() {
        when(rebalances.lockQueues(any())).thenReturn(List.of(SOURCE, FALLBACK));
    }

    @Test
    void savesSafePolicies() {
        RelaxationPolicy created = service.create(request(SOURCE, FALLBACK, null), "sam");
        assertThat(created.active()).isTrue();
        verify(policies).insert(created, "sam");

        when(policies.update(any(), any())).thenReturn(1, 0);
        assertThat(service.update(ID, request(SOURCE, FALLBACK, true), "sam").id()).isEqualTo(ID);
        assertThatThrownBy(() -> service.update(ID, request(SOURCE, FALLBACK, true), "sam")).hasMessageContaining("404");
    }

    @Test
    void unsafePolicyCanOnlyBeInactive() {
        assertThatThrownBy(() -> service.create(request(FALLBACK, SOURCE, true), "sam")).hasMessageContaining("409");
        RelaxationPolicy inactive = service.create(request(FALLBACK, SOURCE, false), "sam");
        verify(policies).insert(inactive, "sam");
    }

    @Test
    void secondActivePolicyIsAConflict() {
        doThrow(new DuplicateKeyException("")).when(policies).insert(any(), any());
        when(policies.update(any(), any())).thenThrow(new DuplicateKeyException(""));
        assertThatThrownBy(() -> service.create(request(SOURCE, FALLBACK, true), "sam")).hasMessageContaining("409");
        assertThatThrownBy(() -> service.update(ID, request(SOURCE, FALLBACK, true), "sam")).hasMessageContaining("409");
    }

    @Test
    void invalidInputIsRejected() {
        UUID a = SOURCE.id();
        UUID b = FALLBACK.id();
        for (PolicyRequest invalid : List.of(
                new PolicyRequest(null, b, US, 1, true),
                new PolicyRequest(a, null, US, 1, true),
                new PolicyRequest(a, b, null, 1, true),
                new PolicyRequest(a, b, Set.of("MARS"), 1, true),
                new PolicyRequest(a, b, US, null, true),
                new PolicyRequest(a, b, US, 0, true),
                new PolicyRequest(a, a, US, 1, true))) {
            assertThatThrownBy(() -> service.create(invalid, "sam")).as(invalid.toString()).hasMessageContaining("400");
        }
        assertThatThrownBy(() -> service.create(request(SOURCE, FALLBACK, true), " ")).hasMessageContaining("400");
        verifyNoInteractions(policies, rebalances);

        when(rebalances.lockQueues(any())).thenReturn(List.of(SOURCE));
        assertThatThrownBy(() -> service.create(request(SOURCE, FALLBACK, true), "sam")).hasMessageContaining("404");
    }

    private static PolicyRequest request(RebalanceQueue source, RebalanceQueue fallback, Boolean active) {
        return new PolicyRequest(source.id(), fallback.id(), US, 40, active);
    }
}
