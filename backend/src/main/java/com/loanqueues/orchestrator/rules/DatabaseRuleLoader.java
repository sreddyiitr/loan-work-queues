package com.loanqueues.orchestrator.rules;

import jakarta.annotation.PostConstruct;
import java.util.List;
import org.springframework.stereotype.Component;

/** In-memory copy of the active rules. Call {@link #refresh()} after a rule change commits. */
@Component
public class DatabaseRuleLoader {

    private final RuleRepository repository;
    private volatile List<RoutingRule> rules = List.of();

    public DatabaseRuleLoader(RuleRepository repository) {
        this.repository = repository;
    }

    public List<RoutingRule> activeRules() {
        return rules;
    }

    /** Synchronized so that a slower, older read cannot replace a newer one. */
    @PostConstruct
    public synchronized void refresh() {
        rules = List.copyOf(repository.findActive());
    }
}
