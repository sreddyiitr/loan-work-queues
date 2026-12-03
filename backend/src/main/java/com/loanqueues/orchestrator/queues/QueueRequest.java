package com.loanqueues.orchestrator.queues;

import java.time.Instant;
import java.util.List;

/** A complete queue as sent by the client. Missing status means ACTIVE, missing skills none, missing relaxable false. */
public record QueueRequest(
        String name,
        String queueType,
        Integer priority,
        String status,
        Instant effectiveStartAt,
        Instant effectiveEndAt,
        Integer maxDepthThreshold,
        List<String> allowedAgentGeographies,
        List<String> requiredSkills,
        Boolean relaxable) {

    public QueueRequest {
        status = status == null ? "ACTIVE" : status;
        allowedAgentGeographies = allowedAgentGeographies == null ? List.of() : List.copyOf(allowedAgentGeographies);
        requiredSkills = requiredSkills == null ? List.of() : List.copyOf(requiredSkills);
        relaxable = relaxable != null && relaxable;
    }
}
