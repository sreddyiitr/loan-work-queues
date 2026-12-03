package com.loanqueues.orchestrator.rules;

import com.loanqueues.orchestrator.rules.RuleResult.Outcome;
import com.loanqueues.orchestrator.rules.RuleResult.Step;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Evaluates rules in ascending order; the first match wins. No I/O, so live routing and simulation share it. */
public final class RuleEngine {

    private RuleEngine() {}

    public static RuleResult evaluate(List<RoutingRule> rules, ApplicationFacts facts, Instant now) {
        List<Step> trace = new ArrayList<>();
        for (RoutingRule rule : rules.stream()
                .sorted(Comparator.comparingInt(RoutingRule::evaluationOrder))
                .toList()) {
            Outcome outcome = outcome(rule, facts, now);
            trace.add(new Step(rule.id(), rule.name(), rule.evaluationOrder(), outcome));
            if (outcome == Outcome.MATCHED) {
                return new RuleResult(Optional.of(rule), List.copyOf(trace));
            }
        }
        return new RuleResult(Optional.empty(), List.copyOf(trace));
    }

    private static Outcome outcome(RoutingRule rule, ApplicationFacts facts, Instant now) {
        if (!rule.isEffective(now)) {
            return Outcome.NOT_EFFECTIVE;
        }
        return rule.predicate().test(facts) ? Outcome.MATCHED : Outcome.NOT_MATCHED;
    }
}
