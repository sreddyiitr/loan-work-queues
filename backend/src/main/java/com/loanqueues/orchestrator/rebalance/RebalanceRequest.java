package com.loanqueues.orchestrator.rebalance;

import java.util.List;
import java.util.UUID;

/** Each strategy takes only some of the inputs, see {@link RebalanceService}. Missing dryRun means a real run. */
public record RebalanceRequest(
        Strategy strategy,
        UUID sourceQueueId,
        UUID targetQueueId,
        List<UUID> queueIds,
        Integer count,
        String state,
        String notes,
        Boolean dryRun) {

    public RebalanceRequest {
        dryRun = dryRun != null && dryRun;
    }
}
