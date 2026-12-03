package com.loanqueues.orchestrator.agents;

import java.util.UUID;

/** An item in progress, and whether its application's data changed since the agent pulled it. */
public record HeldItem(UUID queueId, boolean dataChanged) {}
