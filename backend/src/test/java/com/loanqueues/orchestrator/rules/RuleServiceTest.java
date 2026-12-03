package com.loanqueues.orchestrator.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class RuleServiceTest {

    private static final UUID ID = UUID.randomUUID();
    private static final UUID QUEUE = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-02T12:00:00Z");
    private static final JsonNode DEFINITION =
            JsonMapper.builder().build().readTree("{\"field\":\"state\",\"op\":\"EQ\",\"value\":\"TX\"}");
    private static final RuleRequest VALID = request("Rule", 25, QUEUE, null, null, DEFINITION);

    private final RuleRepository repository = mock();
    private final DatabaseRuleLoader loader = mock();
    private final RuleService service = new RuleService(repository, loader);

    @BeforeEach
    void setUp() {
        when(repository.highestProtectedOrder()).thenReturn(20);
        when(repository.queueExists(QUEUE)).thenReturn(true);
        when(repository.insert(any(), any())).thenReturn(ID);
        stored(false);
    }

    @Test
    void everyChangeRefreshesTheCacheAfterwards() {
        service.create(VALID, "sam");
        service.update(ID, VALID, "pat");
        service.delete(ID, "pat");

        InOrder order = inOrder(repository, loader);
        order.verify(repository).insert(VALID, "sam");
        order.verify(loader).refresh();
        order.verify(repository).update(ID, VALID, "pat");
        order.verify(loader).refresh();
        order.verify(repository).softDelete(ID, "pat");
        order.verify(loader).refresh();
    }

    @Test
    void protectedRulesCannotBeChanged() {
        stored(true);

        assertThatThrownBy(() -> service.update(ID, VALID, "pat")).hasMessageContaining("409");
        assertThatThrownBy(() -> service.delete(ID, "pat")).hasMessageContaining("409");
        verify(repository, never()).update(any(), any(), any());
        verify(repository, never()).softDelete(any(), any());
    }

    @Test
    void unknownRuleIsNotFound() {
        when(repository.find(ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.get(ID))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
    }

    @Test
    void takenOrderIsInvalid() {
        when(repository.insert(any(), any())).thenThrow(new DuplicateKeyException("order"));
        doThrow(new DuplicateKeyException("order")).when(repository).update(any(), any(), any());

        assertThatThrownBy(() -> service.create(VALID, "sam")).isInstanceOf(InvalidRuleException.class);
        assertThatThrownBy(() -> service.update(ID, VALID, "pat")).isInstanceOf(InvalidRuleException.class);
        verify(loader, never()).refresh();
    }

    @Test
    void userNameIsChecked() {
        assertThatThrownBy(() -> service.create(VALID, " ")).isInstanceOf(InvalidRuleException.class);
        assertThatThrownBy(() -> service.create(VALID, "x".repeat(101))).isInstanceOf(InvalidRuleException.class);
    }

    @Test
    void validDatesAndListAreAccepted() {
        assertThat(service.validate(request("Rule", 21, QUEUE, NOW, NOW.plusSeconds(1), DEFINITION))).isNotNull();
        assertThat(service.validate(request("Rule", 21, QUEUE, NOW, null, DEFINITION))).isNotNull();
        when(repository.findAll()).thenReturn(List.of());
        assertThat(service.list()).isEmpty();
    }

    @ParameterizedTest
    @MethodSource
    void rejectsInvalidRequests(RuleRequest request) {
        assertThatThrownBy(() -> service.create(request, "sam")).isInstanceOf(InvalidRuleException.class);
        verify(repository, never()).insert(any(), any());
    }

    static Stream<RuleRequest> rejectsInvalidRequests() {
        return Stream.of(
                request(null, 25, QUEUE, null, null, DEFINITION),
                request(" ", 25, QUEUE, null, null, DEFINITION),
                request("x".repeat(201), 25, QUEUE, null, null, DEFINITION),
                request("Rule", null, QUEUE, null, null, DEFINITION),
                request("Rule", 20, QUEUE, null, null, DEFINITION),
                request("Rule", 25, null, null, null, DEFINITION),
                request("Rule", 25, UUID.randomUUID(), null, null, DEFINITION),
                request("Rule", 25, QUEUE, NOW, NOW, DEFINITION),
                request("Rule", 25, QUEUE, null, null, null),
                request("Rule", 25, QUEUE, null, null, JsonMapper.builder().build().readTree("{}")));
    }

    private void stored(boolean isProtected) {
        when(repository.find(ID)).thenReturn(Optional.of(
                new RuleView(ID, "Rule", 25, QUEUE, "queue", true, isProtected, null, null, "sam", DEFINITION)));
    }

    private static RuleRequest request(
            String name, Integer order, UUID queue, Instant start, Instant end, JsonNode definition) {
        return new RuleRequest(name, order, queue, null, start, end, definition);
    }
}
