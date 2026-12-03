package com.loanqueues.orchestrator.rules;

import java.time.Instant;
import java.util.UUID;

/** queueId is null only for the rule that ends routing (FUNDED). */
public record RoutingRule(
        UUID id,
        String name,
        int evaluationOrder,
        UUID queueId,
        Instant effectiveStartAt,
        Instant effectiveEndAt,
        Predicate predicate) {

    /** Start is inclusive, end is exclusive; null means unbounded. */
    boolean isEffective(Instant now) {
        return (effectiveStartAt == null || !now.isBefore(effectiveStartAt))
                && (effectiveEndAt == null || now.isBefore(effectiveEndAt));
    }
}
