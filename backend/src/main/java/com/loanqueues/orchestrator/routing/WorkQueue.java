package com.loanqueues.orchestrator.routing;

import java.util.Set;
import java.util.UUID;

/** A queue as routing sees it. {@code available} means active and within its effective dates. */
public record WorkQueue(
        UUID id, String name, boolean available, Set<String> requiredSkills, Set<String> allowedGeographies) {

    private static final Set<String> RESTRICTED_SKILLS = Set.of("FRAUD_INVESTIGATION", "OUTBOUND_CALL");

    /** Fraud and outbound-call queues: their work must never reach an unqualified agent (constitution II). */
    public boolean isRestricted() {
        return requiredSkills.stream().anyMatch(RESTRICTED_SKILLS::contains);
    }

    /** Every agent who may work this queue may also work the other one. */
    public boolean isAtLeastAsStrictAs(WorkQueue other) {
        return requiredSkills.containsAll(other.requiredSkills)
                && other.allowedGeographies.containsAll(allowedGeographies);
    }

    public boolean accepts(Set<String> agentSkills, String agentGeography) {
        return agentSkills.containsAll(requiredSkills) && allowedGeographies.contains(agentGeography);
    }
}
