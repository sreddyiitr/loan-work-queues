package com.loanqueues.orchestrator.rebalance;

import java.util.Set;
import java.util.UUID;

/** A complete policy as sent by the client. Missing active means true. */
public record PolicyRequest(
        UUID sourceQueueId,
        UUID fallbackQueueId,
        Set<String> allowedGeographies,
        Integer triggerDepthThreshold,
        Boolean active) {

    public PolicyRequest {
        allowedGeographies = allowedGeographies == null ? Set.of() : Set.copyOf(allowedGeographies);
        active = active == null || active;
    }
}
