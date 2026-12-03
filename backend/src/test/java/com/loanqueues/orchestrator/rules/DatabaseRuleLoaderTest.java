package com.loanqueues.orchestrator.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DatabaseRuleLoaderTest {

    @Test
    void servesCachedRulesUntilRefreshed() {
        RoutingRule rule = new RoutingRule(UUID.randomUUID(), "rule", 30, null, null, null,
                new Predicate.Condition(Field.STATE, Operator.EQ, "TX"));
        RuleRepository repository = mock();
        when(repository.findActive()).thenReturn(List.of(rule));
        DatabaseRuleLoader loader = new DatabaseRuleLoader(repository);

        assertThat(loader.activeRules()).isEmpty();
        loader.refresh();
        assertThat(loader.activeRules()).containsExactly(rule);
    }
}
