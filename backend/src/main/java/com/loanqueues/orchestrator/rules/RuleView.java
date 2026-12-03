package com.loanqueues.orchestrator.rules;

import java.time.Instant;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** A stored rule as returned by the API. */
public record RuleView(
        UUID id,
        String name,
        int evaluationOrder,
        UUID queueId,
        String queueName,
        boolean active,
        boolean isProtected,
        boolean isLocked,
        Instant effectiveStartAt,
        Instant effectiveEndAt,
        String updatedBy,
        JsonNode definition) {}
