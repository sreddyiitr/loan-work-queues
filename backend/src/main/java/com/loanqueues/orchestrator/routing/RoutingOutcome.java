package com.loanqueues.orchestrator.routing;

import com.loanqueues.orchestrator.rules.RuleResult;

/** The decision plus how the rules led to it. */
public record RoutingOutcome(RoutingDecision decision, RuleResult ruleResult) {}
