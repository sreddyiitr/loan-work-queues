package com.loanqueues.orchestrator.agents;

import java.util.Set;
import java.util.UUID;

public record Agent(
        UUID id, String agentCode, String fullName, String geography, Set<String> certifiedSkills, boolean active) {}
