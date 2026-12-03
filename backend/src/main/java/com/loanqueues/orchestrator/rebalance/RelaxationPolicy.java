package com.loanqueues.orchestrator.rebalance;

import java.util.Set;
import java.util.UUID;

public record RelaxationPolicy(
        UUID id,
        UUID sourceQueueId,
        UUID fallbackQueueId,
        Set<String> allowedGeographies,
        int triggerDepthThreshold,
        boolean active) {}
