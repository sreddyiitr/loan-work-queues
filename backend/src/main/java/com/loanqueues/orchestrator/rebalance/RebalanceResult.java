package com.loanqueues.orchestrator.rebalance;

import com.loanqueues.orchestrator.rebalance.RebalancePlanner.Move;
import java.util.List;
import java.util.UUID;

/**
 * @param runId the run in the audit log; null for a dry run, which is not logged
 * @param moves what was actually moved, which is less than planned if items were locked by others
 */
public record RebalanceResult(UUID runId, boolean dryRun, int movedCount, List<Move> moves, List<Depth> depths) {

    /** READY items of a queue before and after the run. */
    public record Depth(UUID queueId, String queueName, int before, int after) {}
}
