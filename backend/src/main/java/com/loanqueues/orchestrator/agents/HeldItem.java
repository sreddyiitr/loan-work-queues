package com.loanqueues.orchestrator.agents;

import java.util.UUID;

/**
 * An item in progress.
 *
 * @param dataChanged the application's data changed since the agent pulled it
 * @param rebalanced a rebalance moved it to this queue, and the application's data has not changed since
 */
public record HeldItem(UUID queueId, boolean dataChanged, boolean rebalanced) {}
