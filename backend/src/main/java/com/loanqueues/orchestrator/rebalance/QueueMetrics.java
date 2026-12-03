package com.loanqueues.orchestrator.rebalance;

import java.util.Map;
import java.util.UUID;

/**
 * @param relaxed open items that were moved here by skill relaxation
 * @param spike more READY items than the threshold
 * @param eligibleBySkill eligible agents counted once under every skill they hold
 */
public record QueueMetrics(
        UUID queueId,
        String name,
        int priority,
        int ready,
        int inProgress,
        int completed,
        int relaxed,
        int maxDepthThreshold,
        boolean spike,
        int eligibleAgents,
        Map<String, Integer> eligibleByGeography,
        Map<String, Integer> eligibleBySkill) {}
