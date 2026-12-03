package com.loanqueues.orchestrator.rebalance;

import java.time.Instant;
import java.util.UUID;

/** Queue names are null only for a LEAST_LOADED run that moved nothing. */
public record RebalanceLogEntry(
        UUID id,
        UUID runId,
        String strategy,
        String sourceQueue,
        String targetQueue,
        int movedCount,
        String triggeredBy,
        String notes,
        Instant createdAt) {}
