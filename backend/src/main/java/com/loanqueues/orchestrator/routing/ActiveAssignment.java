package com.loanqueues.orchestrator.routing;

import java.util.Set;
import java.util.UUID;

/** The one open assignment of an application. A READY assignment has no agent, so agentSkills is empty. */
public record ActiveAssignment(UUID id, UUID queueId, UUID ruleId, boolean inProgress, Set<String> agentSkills) {}
