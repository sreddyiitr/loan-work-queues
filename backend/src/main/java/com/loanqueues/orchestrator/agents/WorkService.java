package com.loanqueues.orchestrator.agents;

import com.loanqueues.orchestrator.config.UserHeader;
import com.loanqueues.orchestrator.ingestion.ApplicationRepository;
import com.loanqueues.orchestrator.routing.AssignmentRepository;
import com.loanqueues.orchestrator.routing.RoutingDecision;
import com.loanqueues.orchestrator.routing.RoutingService;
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
    private final ApplicationRepository applications;
    private final RoutingService routing;
    private final AssignmentRepository assignments;

    public WorkService(AgentRepository agents, WorkRepository work, ApplicationRepository applications,
            RoutingService routing, AssignmentRepository assignments) {
        this.agents = agents;
        this.work = work;
        this.applications = applications;
        this.routing = routing;
        this.assignments = assignments;
    }

    /** The item the agent already holds, or else the best one available. */
    @Transactional
    public Optional<WorkItem> next(UUID agentId, String user) {
        Agent agent = agents.lock(agentId).orElseThrow(() -> unknownAgent(agentId));
        requireSelf(agent, user);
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

    /** Finishes the item. Creates new work only if the data changed meanwhile and belongs elsewhere (FR-11). */
    @Transactional
    public void complete(UUID agentId, UUID assignmentId, String user) {
        requireSelf(agents.find(agentId).orElseThrow(() -> unknownAgent(agentId)), user);
        String applicationId = lockApplication(assignmentId);
        HeldItem item = lockHeld(assignmentId, agentId);
        work.complete(assignmentId, user);
        if (!item.dataChanged()) {
            return;
        }
        RoutingDecision decision = routing.route(applications.findFacts(applicationId));
        if (!decision.closesApplication() && !decision.queue().id().equals(item.queueId())) {
            assignments.create(applicationId, decision.queue().id(), decision.ruleId());
        }
    }

    /**
     * Hands the item back, re-routed from stored data (FR-12) unless a rebalance put it where it is (003 FR-16).
     * A supervisor may do this for any agent.
     */
    @Transactional
    public void release(UUID agentId, UUID assignmentId, String user, boolean supervisor) {
        Agent agent = agents.find(agentId).orElseThrow(() -> unknownAgent(agentId));
        if (supervisor) {
            UserHeader.check(user);
        } else {
            requireSelf(agent, user);
        }
        String applicationId = lockApplication(assignmentId);
        HeldItem item = lockHeld(assignmentId, agentId);
        RoutingDecision decision = routing.route(applications.findFacts(applicationId));
        if (decision.closesApplication()) {
            work.complete(assignmentId, user);
        } else {
            boolean stays = item.rebalanced() && routing.mayStay(item.queueId(), decision.queue());
            work.release(assignmentId, stays ? item.queueId() : decision.queue().id(), decision.ruleId(), user);
        }
    }

    /** Same lock order as event processing: application first, then assignment. */
    private String lockApplication(UUID assignmentId) {
        String applicationId = work.findApplicationId(assignmentId).orElseThrow(WorkService::notHeld);
        applications.lock(applicationId);
        return applicationId;
    }

    private HeldItem lockHeld(UUID assignmentId, UUID agentId) {
        return work.lockHeld(assignmentId, agentId).orElseThrow(WorkService::notHeld);
    }

    private static void requireSelf(Agent agent, String user) {
        if (!agent.agentCode().equals(user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "X-User must be the agent's own code");
        }
    }

    private static ResponseStatusException unknownAgent(UUID agentId) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "No agent " + agentId);
    }

    private static ResponseStatusException notHeld() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "The agent does not hold this item");
    }
}
