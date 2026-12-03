package com.loanqueues.orchestrator.routing;

import com.loanqueues.orchestrator.rules.ApplicationFacts;
import com.loanqueues.orchestrator.rules.DatabaseRuleLoader;
import com.loanqueues.orchestrator.rules.RoutingRule;
import com.loanqueues.orchestrator.rules.RuleEngine;
import com.loanqueues.orchestrator.rules.RuleResult;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Decides where an application belongs. Changes nothing. */
@Service
public class RoutingService {

    static final String FALLBACK_QUEUE = "DEFAULT_EXCEPTION_QUEUE";

    private final DatabaseRuleLoader ruleLoader;
    private final QueueRepository queues;

    public RoutingService(DatabaseRuleLoader ruleLoader, QueueRepository queues) {
        this.ruleLoader = ruleLoader;
        this.queues = queues;
    }

    public RoutingDecision route(ApplicationFacts facts) {
        return evaluate(ruleLoader.activeRules(), facts).decision();
    }

    /** Also used by simulation, which may pass rules that are not saved. */
    public RoutingOutcome evaluate(List<RoutingRule> rules, ApplicationFacts facts) {
        RuleResult result = RuleEngine.evaluate(rules, facts, Instant.now());
        return new RoutingOutcome(result.match().map(this::decide).orElseGet(this::fallback), result);
    }

    /**
     * Whether rebalanced work with unchanged data may stay where it is instead of going to {@code target}
     * (003 FR-15, FR-16). Work that a rule change made fraud or outbound-call work may not (003 FR-17).
     */
    public boolean mayStay(UUID currentQueueId, WorkQueue target) {
        WorkQueue current = queues.get(currentQueueId);
        return current.available() && (!target.isRestricted() || current.isAtLeastAsStrictAs(target));
    }

    private RoutingDecision decide(RoutingRule rule) {
        if (rule.queueId() == null) {
            return new RoutingDecision(null, rule.id());
        }
        WorkQueue queue = queues.get(rule.queueId());
        // Restricted work waits in its own closed queue: the fallback queue is open to uncertified agents (FR-17)
        return queue.available() || queue.isRestricted() ? new RoutingDecision(queue, rule.id()) : fallback();
    }

    private RoutingDecision fallback() {
        return new RoutingDecision(queues.getByName(FALLBACK_QUEUE), null);
    }
}
