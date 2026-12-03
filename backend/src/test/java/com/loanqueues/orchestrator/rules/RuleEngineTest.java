package com.loanqueues.orchestrator.rules;

import static org.assertj.core.api.Assertions.assertThat;

import com.loanqueues.orchestrator.rules.RuleResult.Outcome;
import com.loanqueues.orchestrator.rules.RuleResult.Step;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RuleEngineTest {

    private static final Instant NOW = Instant.parse("2026-12-02T12:00:00Z");
    private static final ApplicationFacts TX = new ApplicationFacts("TX", "APPROVED", List.of(), null, null);

    @Test
    void lowestOrderMatchWinsAndStopsEvaluation() {
        RuleResult result = RuleEngine.evaluate(
                List.of(rule(30, "TX", null, null), rule(20, "TX", null, null), rule(10, "CA", null, null)), TX, NOW);

        assertThat(result.match().orElseThrow().evaluationOrder()).isEqualTo(20);
        assertThat(result.trace()).extracting(Step::outcome).containsExactly(Outcome.NOT_MATCHED, Outcome.MATCHED);
    }

    @Test
    void noMatchGivesEmptyResult() {
        assertThat(RuleEngine.evaluate(List.of(rule(10, "CA", null, null)), TX, NOW).match()).isEmpty();
    }

    @Test
    void effectiveStartIsInclusiveAndEndIsExclusive() {
        assertThat(outcome(NOW, NOW.plusSeconds(1))).isEqualTo(Outcome.MATCHED);
        assertThat(outcome(NOW.plusSeconds(1), null)).isEqualTo(Outcome.NOT_EFFECTIVE);
        assertThat(outcome(null, NOW)).isEqualTo(Outcome.NOT_EFFECTIVE);
    }

    private static Outcome outcome(Instant start, Instant end) {
        return RuleEngine.evaluate(List.of(rule(10, "TX", start, end)), TX, NOW).trace().getFirst().outcome();
    }

    private static RoutingRule rule(int order, String state, Instant start, Instant end) {
        return new RoutingRule(UUID.randomUUID(), "rule " + order, order, UUID.randomUUID(), start, end,
                new Predicate.Condition(Field.STATE, Operator.EQ, state));
    }
}
