package com.loanqueues.orchestrator.rebalance;

import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Refuses unsafe moves with 409, so that no strategy can bypass skills or geography (constitution II). */
public final class RebalanceGuard {

    static final String GENERALIST_SKILL = "STIPULATIONS_GENERALIST";
    private static final Set<String> NEVER_RELAXED = Set.of("FRAUD_INVESTIGATION", "OUTBOUND_CALL");

    private RebalanceGuard() {}

    /** OVERFLOW_SPILLOVER and MANUAL_TRANSFER (FR-9 to FR-11). */
    public static void checkTransfer(RebalanceQueue source, RebalanceQueue target) {
        checkAnyMove(source, target);
        guard(target.requiredSkills().containsAll(source.requiredSkills()),
                target.name() + " must require every skill that " + source.name() + " requires");
    }

    /** SKILL_RELAXATION (FR-9, FR-10, FR-13). Also used when a policy is saved. */
    public static void checkRelaxation(RebalanceQueue source, RebalanceQueue target, RelaxationPolicy policy) {
        checkAnyMove(source, target);
        guard(source.relaxable() && source.requiredSkills().stream().noneMatch(NEVER_RELAXED::contains),
                source.name() + " cannot be relaxed");
        guard(target.queueType().equals("GENERALIST") && target.requiredSkills().contains(GENERALIST_SKILL),
                target.name() + " is not a generalist queue");
        guard(policy.allowedGeographies().containsAll(target.allowedGeographies()),
                target.name() + " allows geographies outside the policy");
    }

    /** LEAST_LOADED (FR-9, FR-12). Equal skills and geographies also satisfy FR-10 and FR-11. */
    public static void checkInterchangeable(List<RebalanceQueue> queues) {
        RebalanceQueue first = queues.getFirst();
        for (RebalanceQueue queue : queues) {
            guard(queue.available(), queue.name() + " is not available");
            guard(queue.queueType().equals(first.queueType())
                            && queue.requiredSkills().equals(first.requiredSkills())
                            && queue.allowedGeographies().equals(first.allowedGeographies()),
                    queue.name() + " and " + first.name() + " differ in type, skills or geographies");
        }
    }

    private static void checkAnyMove(RebalanceQueue source, RebalanceQueue target) {
        guard(!source.id().equals(target.id()), "Source and target are the same queue");
        guard(target.available(), target.name() + " is not available");
        guard(source.allowedGeographies().containsAll(target.allowedGeographies()),
                target.name() + " allows geographies that " + source.name() + " does not");
    }

    private static void guard(boolean condition, String message) {
        if (!condition) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, message);
        }
    }
}
