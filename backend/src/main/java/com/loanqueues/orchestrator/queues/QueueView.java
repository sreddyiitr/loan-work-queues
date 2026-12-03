package com.loanqueues.orchestrator.queues;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A stored queue. Status is EXPIRED once the end date has passed. System queues were seeded and are protected. */
public record QueueView(
        UUID id,
        String name,
        String queueType,
        int priority,
        String status,
        Instant effectiveStartAt,
        Instant effectiveEndAt,
        int maxDepthThreshold,
        List<String> allowedAgentGeographies,
        List<String> requiredSkills,
        boolean relaxable,
        boolean system,
        String updatedBy) {}
