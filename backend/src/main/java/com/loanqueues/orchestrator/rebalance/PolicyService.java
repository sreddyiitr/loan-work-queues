package com.loanqueues.orchestrator.rebalance;

import com.loanqueues.orchestrator.config.UserHeader;
import com.loanqueues.orchestrator.queues.QueueService;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Relaxation policies (FR-18). Invalid input gives 400, an unknown policy or queue 404, an unsafe policy 409. */
@Service
public class PolicyService {

    private final PolicyRepository policies;
    private final RebalanceRepository rebalances;

    public PolicyService(PolicyRepository policies, RebalanceRepository rebalances) {
        this.policies = policies;
        this.rebalances = rebalances;
    }

    public List<RelaxationPolicy> list() {
        return policies.findAll();
    }

    @Transactional
    public RelaxationPolicy create(PolicyRequest request, String user) {
        RelaxationPolicy policy = check(UUID.randomUUID(), request, user);
        try {
            policies.insert(policy, user);
        } catch (DuplicateKeyException e) {
            throw alreadyActive();
        }
        return policy;
    }

    @Transactional
    public RelaxationPolicy update(UUID id, PolicyRequest request, String user) {
        RelaxationPolicy policy = check(id, request, user);
        try {
            if (policies.update(policy, user) == 0) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No policy " + id);
            }
        } catch (DuplicateKeyException e) {
            throw alreadyActive();
        }
        return policy;
    }

    private RelaxationPolicy check(UUID id, PolicyRequest r, String user) {
        UserHeader.check(user);
        require(r.sourceQueueId() != null && r.fallbackQueueId() != null,
                "sourceQueueId and fallbackQueueId are required");
        require(!r.allowedGeographies().isEmpty() && QueueService.GEOGRAPHIES.containsAll(r.allowedGeographies()),
                "allowedGeographies needs at least one of " + QueueService.GEOGRAPHIES);
        require(r.triggerDepthThreshold() != null && r.triggerDepthThreshold() > 0,
                "triggerDepthThreshold must be positive");
        require(!r.sourceQueueId().equals(r.fallbackQueueId()), "Source and fallback must be different queues");
        RelaxationPolicy policy = new RelaxationPolicy(id, r.sourceQueueId(), r.fallbackQueueId(),
                r.allowedGeographies(), r.triggerDepthThreshold(), r.active());
        List<RebalanceQueue> queues = rebalances.lockQueues(List.of(r.sourceQueueId(), r.fallbackQueueId()));
        RebalanceQueue source = find(queues, r.sourceQueueId());
        RebalanceQueue fallback = find(queues, r.fallbackQueueId());
        // An inactive policy is never used, and it must be possible to switch off one that became unsafe
        if (policy.active()) {
            RebalanceGuard.checkRelaxation(source, fallback, policy);
        }
        return policy;
    }

    private static RebalanceQueue find(List<RebalanceQueue> queues, UUID id) {
        return queues.stream().filter(q -> q.id().equals(id)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No queue " + id));
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }

    private static ResponseStatusException alreadyActive() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "The source already has an active policy");
    }
}
