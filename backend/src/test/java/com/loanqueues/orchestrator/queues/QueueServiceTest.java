package com.loanqueues.orchestrator.queues;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.loanqueues.orchestrator.agents.AgentRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;

class QueueServiceTest {

    private static final UUID ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-02T12:00:00Z");
    private static final QueueRequest VALID = request("Q", "STANDARD", 5, "ACTIVE", null, null, 10, "US_EAST", null, false);

    private final QueueAdminRepository repository = mock();
    private final AgentRepository agents = mock();
    private final QueueService service = new QueueService(repository, agents);

    @BeforeEach
    void setUp() {
        stored("Q", "STANDARD", false);
        when(repository.insert(any(), any())).thenReturn(ID);
    }

    @Test
    void validChangesAreStored() {
        when(repository.findAll()).thenReturn(List.of());
        assertThat(service.list()).isEmpty();
        assertThat(service.eligibleAgents(ID)).isEmpty();
        service.create(VALID, "sam");
        service.update(ID, request("Q", "STANDARD", 5, null, NOW, NOW.plusSeconds(1), 10, "US_EAST", "GAP_STIP", true), "pat");
        service.update(ID, request("Q", "STANDARD", 5, null, NOW, null, 10, "US_EAST", null, null), "pat");
        service.delete(ID, "kim");

        verify(repository).insert(VALID, "sam");
        verify(repository).delete(ID);
    }

    @Test
    void takenNameAndUsedQueueAreReported() {
        when(repository.insert(any(), any())).thenThrow(new DuplicateKeyException("name"));
        doThrow(new DuplicateKeyException("name")).when(repository).update(any(), any(), any());
        doThrow(new DataIntegrityViolationException("in use")).when(repository).delete(ID);

        assertThatThrownBy(() -> service.create(VALID, "sam")).hasMessageContaining("400");
        assertThatThrownBy(() -> service.update(ID, VALID, "sam")).hasMessageContaining("400");
        assertThatThrownBy(() -> service.delete(ID, "sam")).hasMessageContaining("409");
        when(repository.find(ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.get(ID)).hasMessageContaining("404");
    }

    @ParameterizedTest
    @MethodSource
    void rejectsInvalidInput(QueueRequest request) {
        assertThatThrownBy(() -> service.create(request, "sam")).hasMessageContaining("400");
        verify(repository, never()).insert(any(), any());
    }

    static Stream<QueueRequest> rejectsInvalidInput() {
        return Stream.of(
                request(null, "STANDARD", 5, null, null, null, 10, "US_EAST", null, null),
                request(" ", "STANDARD", 5, null, null, null, 10, "US_EAST", null, null),
                request("x".repeat(101), "STANDARD", 5, null, null, null, 10, "US_EAST", null, null),
                request("Q", null, 5, null, null, null, 10, "US_EAST", null, null),
                request("Q", "OTHER", 5, null, null, null, 10, "US_EAST", null, null),
                request("Q", "STANDARD", null, null, null, null, 10, "US_EAST", null, null),
                request("Q", "STANDARD", 0, null, null, null, 10, "US_EAST", null, null),
                request("Q", "STANDARD", 5, "EXPIRED", null, null, 10, "US_EAST", null, null),
                request("Q", "STANDARD", 5, null, NOW, NOW, 10, "US_EAST", null, null),
                request("Q", "STANDARD", 5, null, null, null, null, "US_EAST", null, null),
                request("Q", "STANDARD", 5, null, null, null, 0, "US_EAST", null, null),
                request("Q", "STANDARD", 5, null, null, null, 10, null, null, null),
                request("Q", "STANDARD", 5, null, null, null, 10, "MARS", null, null),
                request("Q", "STANDARD", 5, null, null, null, 10, "US_EAST", "JUGGLING", null));
    }

    @Test
    void guardrails() {
        conflict("Q", "STANDARD", false, request("Q", "STANDARD", 5, null, null, null, 10, "US_EAST", "OUTBOUND_CALL", true));
        conflict("Q", "STANDARD", true, request("New", "STANDARD", 5, null, null, null, 10, "US_EAST", null, null));
        conflict("Q", "STANDARD", true, request("Q", "FRAUD", 5, null, null, null, 10, "US_EAST", null, null));
        conflict("FRAUD_SPECIALIST_QUEUE", "FRAUD", true,
                request("FRAUD_SPECIALIST_QUEUE", "FRAUD", 5, null, null, null, 10, "US_EAST", "GAP_STIP", null));
        String exception = "DEFAULT_EXCEPTION_QUEUE";
        conflict(exception, "EXCEPTION", true, request(exception, "EXCEPTION", 5, "INACTIVE", null, null, 10, "US_EAST", null, null));
        conflict(exception, "EXCEPTION", true, request(exception, "EXCEPTION", 5, null, NOW, null, 10, "US_EAST", null, null));
        conflict(exception, "EXCEPTION", true, request(exception, "EXCEPTION", 5, null, null, NOW, 10, "US_EAST", null, null));
        assertThatThrownBy(() -> service.delete(ID, "sam")).hasMessageContaining("409");
        verify(repository, never()).update(any(), any(), any());

        service.update(ID, request(exception, "EXCEPTION", 5, null, null, null, 10, "US_EAST", null, null), "sam");
        stored("OUTBOUND_CALL_QUEUE", "SPECIALIST", true);
        service.update(ID, request("OUTBOUND_CALL_QUEUE", "SPECIALIST", 5, null, null, null, 10, "US_EAST", "OUTBOUND_CALL", null), "sam");
    }

    private void conflict(String name, String type, boolean system, QueueRequest request) {
        stored(name, type, system);
        assertThatThrownBy(() -> service.update(ID, request, "sam")).hasMessageContaining("409");
    }

    private void stored(String name, String type, boolean system) {
        when(repository.find(ID)).thenReturn(Optional.of(new QueueView(
                ID, name, type, 5, "ACTIVE", null, null, 10, List.of("US_EAST"), List.of(), false, system, "system")));
    }

    private static QueueRequest request(String name, String type, Integer priority, String status, Instant start,
            Instant end, Integer threshold, String geography, String skill, Boolean relaxable) {
        return new QueueRequest(name, type, priority, status, start, end, threshold,
                geography == null ? null : List.of(geography), skill == null ? null : List.of(skill), relaxable);
    }
}
