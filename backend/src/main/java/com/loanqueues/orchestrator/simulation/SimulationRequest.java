package com.loanqueues.orchestrator.simulation;

import com.loanqueues.orchestrator.rules.ApplicationFacts;
import com.loanqueues.orchestrator.rules.RuleRequest;

/** Exactly one of applicationId and payload; rule is an optional unsaved rule to try out. */
public record SimulationRequest(String applicationId, ApplicationFacts payload, RuleRequest rule) {}
