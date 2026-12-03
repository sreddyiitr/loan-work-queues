package com.loanqueues.orchestrator.rebalance;

import com.loanqueues.orchestrator.config.UserHeader;
import com.loanqueues.orchestrator.rebalance.RebalancePlanner.Move;
import com.loanqueues.orchestrator.rebalance.RebalanceResult.Depth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Moves waiting work between queues. Invalid input gives 400, an unknown queue 404, an unsafe move 409. */
@Service
public class RebalanceService {

    private final RebalanceRepository rebalances;
    private final PolicyRepository policies;
    private final TransactionTemplate transaction;

    public RebalanceService(RebalanceRepository rebalances, PolicyRepository policies,
            PlatformTransactionManager transactionManager) {
        this.rebalances = rebalances;
        this.policies = policies;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    public List<RebalanceLogEntry> latestLogs() {
        return rebalances.latestLogs();
    }

    /** A dry run does the same work and rolls it back, so the preview cannot differ from the real thing (FR-8). */
    public RebalanceResult run(RebalanceRequest request, String user) {
        UserHeader.check(user);
        validate(request);
        return transaction.execute(status -> {
            if (request.dryRun()) {
                status.setRollbackOnly();
            }
            rebalances.lockRun();
            return switch (request.strategy()) {
                case SKILL_RELAXATION -> relax(request, user);
                case OVERFLOW_SPILLOVER, MANUAL_TRANSFER -> transfer(request, user);
                case LEAST_LOADED -> even(request, user);
            };
        });
    }

    private RebalanceResult relax(RebalanceRequest request, String user) {
        UUID sourceId = request.sourceQueueId();
        RelaxationPolicy policy = policies.lockActive(sourceId).orElse(null);
        if (policy == null) {
            lockQueues(List.of(sourceId)); // 404 if there is no such queue
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The source has no active relaxation policy");
        }
        UUID targetId = policy.fallbackQueueId();
        Map<UUID, RebalanceQueue> queues = lockQueues(List.of(sourceId, targetId));
        RebalanceGuard.checkRelaxation(queues.get(sourceId), queues.get(targetId), policy);
        Map<UUID, Integer> depths = depths(queues);
        int count = RebalancePlanner.excess(depths.get(sourceId), policy.triggerDepthThreshold(),
                depths.get(targetId), queues.get(targetId).maxDepthThreshold());
        return execute(request, user, queues, depths, List.of(new Move(sourceId, targetId, count)));
    }

    private RebalanceResult transfer(RebalanceRequest request, String user) {
        UUID sourceId = request.sourceQueueId();
        UUID targetId = request.targetQueueId();
        Map<UUID, RebalanceQueue> queues = lockQueues(List.of(sourceId, targetId));
        RebalanceQueue source = queues.get(sourceId);
        RebalanceQueue target = queues.get(targetId);
        RebalanceGuard.checkTransfer(source, target);
        Map<UUID, Integer> depths = depths(queues);
        int count = request.strategy() == Strategy.MANUAL_TRANSFER ? request.count()
                : RebalancePlanner.excess(depths.get(sourceId), source.maxDepthThreshold(),
                        depths.get(targetId), target.maxDepthThreshold());
        return execute(request, user, queues, depths, List.of(new Move(sourceId, targetId, count)));
    }

    private RebalanceResult even(RebalanceRequest request, String user) {
        Map<UUID, RebalanceQueue> queues = lockQueues(request.queueIds());
        RebalanceGuard.checkInterchangeable(List.copyOf(queues.values()));
        Map<UUID, Integer> depths = depths(queues);
        return execute(request, user, queues, depths, RebalancePlanner.even(depths));
    }

    private RebalanceResult execute(RebalanceRequest request, String user, Map<UUID, RebalanceQueue> queues,
            Map<UUID, Integer> before, List<Move> plan) {
        UUID runId = UUID.randomUUID();
        boolean relax = request.strategy() == Strategy.SKILL_RELAXATION;
        Map<UUID, Integer> after = new HashMap<>(before);
        List<Move> moves = new ArrayList<>();
        for (Move planned : plan) {
            int moved = rebalances.move(
                    planned.sourceId(), planned.targetId(), planned.count(), request.state(), relax, user);
            moves.add(new Move(planned.sourceId(), planned.targetId(), moved));
            after.merge(planned.sourceId(), -moved, Integer::sum);
            after.merge(planned.targetId(), moved, Integer::sum);
            rebalances.log(runId, planned.sourceId(), planned.targetId(), request.strategy(), moved, user,
                    request.notes());
        }
        if (plan.isEmpty()) {
            rebalances.log(runId, null, null, request.strategy(), 0, user, request.notes());
        }
        List<Depth> depths = queues.values().stream()
                .map(q -> new Depth(q.id(), q.name(), before.get(q.id()), after.get(q.id()))).toList();
        return new RebalanceResult(request.dryRun() ? null : runId, request.dryRun(),
                moves.stream().mapToInt(Move::count).sum(), moves, depths);
    }

    private Map<UUID, RebalanceQueue> lockQueues(List<UUID> ids) {
        Map<UUID, RebalanceQueue> queues = rebalances.lockQueues(ids).stream()
                .collect(Collectors.toMap(RebalanceQueue::id, Function.identity()));
        for (UUID id : ids) {
            if (!queues.containsKey(id)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No queue " + id);
            }
        }
        return queues;
    }

    private Map<UUID, Integer> depths(Map<UUID, RebalanceQueue> queues) {
        Map<UUID, Integer> found = rebalances.depths(queues.keySet());
        return queues.keySet().stream().collect(Collectors.toMap(id -> id, id -> found.getOrDefault(id, 0)));
    }

    private static void validate(RebalanceRequest r) {
        require(r.strategy() != null, "strategy is required");
        Set<String> required = switch (r.strategy()) {
            case SKILL_RELAXATION -> Set.of("sourceQueueId");
            case OVERFLOW_SPILLOVER -> Set.of("sourceQueueId", "targetQueueId");
            case LEAST_LOADED -> Set.of("queueIds");
            case MANUAL_TRANSFER -> Set.of("sourceQueueId", "targetQueueId", "count");
        };
        Map<String, Object> inputs = new HashMap<>();
        inputs.put("sourceQueueId", r.sourceQueueId());
        inputs.put("targetQueueId", r.targetQueueId());
        inputs.put("queueIds", r.queueIds());
        inputs.put("count", r.count());
        inputs.values().removeIf(value -> value == null);
        require(inputs.keySet().equals(required), r.strategy() + " takes exactly " + required);
        require(r.state() == null || r.strategy() == Strategy.MANUAL_TRANSFER, r.strategy() + " takes no state");
        require(r.state() == null || r.state().matches("[A-Z]{2}"), "state must be a two-letter US state code");
        require(r.count() == null || r.count() > 0, "count must be positive");
        require(r.queueIds() == null || r.queueIds().size() > 1
                && new HashSet<>(r.queueIds()).size() == r.queueIds().size(), "queueIds needs two or more different queues");
        require(r.notes() == null || r.notes().length() <= 500, "notes must have at most 500 characters");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }
}
