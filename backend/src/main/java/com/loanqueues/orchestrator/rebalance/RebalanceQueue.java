package com.loanqueues.orchestrator.rebalance;

import java.util.Set;
import java.util.UUID;

/** A queue as rebalancing sees it. {@code available} means active and within its effective dates. */
public record RebalanceQueue(
        UUID id,
        String name,
        String queueType,
        boolean available,
        int maxDepthThreshold,
        Set<String> requiredSkills,
        Set<String> allowedGeographies,
        boolean relaxable) {}
