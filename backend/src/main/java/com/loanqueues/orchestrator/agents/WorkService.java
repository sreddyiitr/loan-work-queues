package com.loanqueues.orchestrator.agents;

import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class WorkService {

    private final AgentRepository agents;
    private final WorkRepository work;

    public WorkService(AgentRepository agents, WorkRepository work) {
        this.agents = agents;
        this.work = work;
    }

    /** The item the agent already holds, or else the best one available. */
    @Transactional
    public Optional<WorkItem> next(UUID agentId, String user) {
        Agent agent = agents.lock(agentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No agent " + agentId));
        if (!agent.agentCode().equals(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "X-User must be the agent's own code");
        }
        if (!agent.active()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Agent is inactive");
        }
        Optional<WorkItem> held = work.findHeld(agentId);
        if (held.isPresent()) {
            return held;
        }
        work.lockNextReady(agentId).ifPresent(id -> work.start(id, agentId, user));
        return work.findHeld(agentId);
    }
}
