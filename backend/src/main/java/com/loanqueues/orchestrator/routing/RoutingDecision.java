package com.loanqueues.orchestrator.routing;

import java.util.UUID;

/** Where an application belongs. A null queue closes it; a null rule means the fallback queue was used. */
public record RoutingDecision(WorkQueue queue, UUID ruleId) {

    public boolean closesApplication() {
        return queue == null;
    }
}
