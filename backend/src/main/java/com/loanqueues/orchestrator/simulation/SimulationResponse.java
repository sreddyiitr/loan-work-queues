package com.loanqueues.orchestrator.simulation;

import com.loanqueues.orchestrator.rules.ApplicationFacts;
import com.loanqueues.orchestrator.rules.RuleResult.Step;
import java.util.List;

/**
 * @param matchedRule null if no rule matched
 * @param targetQueue null if the application would be closed
 */
public record SimulationResponse(ApplicationFacts facts, String matchedRule, String targetQueue, List<Step> trace) {}
