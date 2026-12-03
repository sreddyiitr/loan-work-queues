package com.loanqueues.orchestrator.routing;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** A queue as routing sees it. {@code available} means active and within its effective dates. */
public record WorkQueue(UUID id, String name, boolean available, Set<String> requiredSkills) {

    private static final Set<String> RESTRICTED_SKILLS = Set.of("FRAUD_INVESTIGATION", "OUTBOUND_CALL");

    /** Skills that must never be bypassed, whatever happens to the work (constitution II). */
    public Set<String> restrictedSkills() {
        return requiredSkills.stream().filter(RESTRICTED_SKILLS::contains).collect(Collectors.toUnmodifiableSet());
    }

    public boolean isRestricted() {
        return !restrictedSkills().isEmpty();
    }
}
