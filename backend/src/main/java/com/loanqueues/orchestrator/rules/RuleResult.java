package com.loanqueues.orchestrator.rules;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The first matching rule, if any, and every rule looked at on the way. */
public record RuleResult(Optional<RoutingRule> match, List<Step> trace) {

    public enum Outcome {
        MATCHED, NOT_MATCHED, NOT_EFFECTIVE
    }

    public record Step(UUID ruleId, String ruleName, int evaluationOrder, Outcome outcome) {}
}
