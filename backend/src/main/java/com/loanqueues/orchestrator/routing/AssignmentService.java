package com.loanqueues.orchestrator.routing;

import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Applies a routing decision to an application's assignment (FR-9 to FR-12). */
@Service
public class AssignmentService {

    private final AssignmentRepository assignments;
    private final RoutingService routing;

    public AssignmentService(AssignmentRepository assignments, RoutingService routing) {
        this.assignments = assignments;
        this.routing = routing;
    }

    @Transactional
    public void apply(String applicationId, RoutingDecision decision) {
        Optional<ActiveAssignment> active = assignments.lockActive(applicationId);
        if (decision.closesApplication()) {
            active.ifPresent(a -> assignments.complete(a.id()));
        } else if (active.isEmpty()) {
            if (!assignments.isWorkFinished(applicationId)) {
                assignments.create(applicationId, decision.queue().id(), decision.ruleId());
            }
        } else if (active.get().inProgress()) {
            applyToInProgress(active.get(), decision);
        } else {
            applyToReady(active.get(), decision);
        }
    }

    private void applyToInProgress(ActiveAssignment current, RoutingDecision decision) {
        WorkQueue target = decision.queue();
        // Work stays with its agent unless it became fraud or outbound-call work they may not handle
        if (target.isRestricted() && !target.accepts(current.agentSkills(), current.agentGeography())) {
            assignments.moveToReady(current.id(), target.id(), decision.ruleId());
        }
    }

    private void applyToReady(ActiveAssignment current, RoutingDecision decision) {
        boolean stays = current.queueId().equals(decision.queue().id())
                || current.rebalanced() && routing.mayStay(current.queueId(), decision.queue());
        if (!stays) {
            assignments.moveToReady(current.id(), decision.queue().id(), decision.ruleId());
        } else if (!Objects.equals(current.ruleId(), decision.ruleId())) {
            assignments.updateRule(current.id(), decision.ruleId());
        }
    }
}
