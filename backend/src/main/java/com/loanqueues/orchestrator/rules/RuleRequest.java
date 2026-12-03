package com.loanqueues.orchestrator.rules;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** A complete rule as sent by the client. A missing {@code active} means true. */
public record RuleRequest(
        String name,
        Integer evaluationOrder,
        UUID queueId,
        Boolean active,
        Instant effectiveStartAt,
        Instant effectiveEndAt,
        JsonNode definition) {

    public RuleRequest {
        active = active == null || active;
    }
}
