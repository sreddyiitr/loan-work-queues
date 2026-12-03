package com.loanqueues.orchestrator.agents;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What an agent sees of the item they hold. Leaves out the raw payload, which names the applicant. */
public record WorkItem(
        UUID assignmentId,
        String applicationId,
        String queueName,
        String state,
        String appStatus,
        List<String> openTasks,
        BigDecimal loanAmount,
        Instant assignedAt) {}
