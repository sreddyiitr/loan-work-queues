package com.loanqueues.orchestrator.routing;

import java.util.Set;
import java.util.UUID;

/**
 * The one open assignment of an application. READY work has no agent: no skills and a null geography.
 *
 * @param rebalanced a rebalance moved it here, and the application's data has not changed since
 */
public record ActiveAssignment(
        UUID id, UUID queueId, UUID ruleId, boolean inProgress, boolean rebalanced, Set<String> agentSkills,
        String agentGeography) {}
