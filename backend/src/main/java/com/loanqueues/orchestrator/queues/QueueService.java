package com.loanqueues.orchestrator.queues;

import com.loanqueues.orchestrator.agents.Agent;
import com.loanqueues.orchestrator.agents.AgentRepository;
import com.loanqueues.orchestrator.config.UserHeader;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Queue changes. Invalid input gives 400; breaking a guardrail (FR-19, FR-20) gives 409. */
@Service
public class QueueService {

    private static final Set<String> TYPES =
            Set.of("SPECIALIST", "GENERALIST", "FRAUD", "UNFUNDED", "EXCEPTION", "STANDARD");
    private static final Set<String> SKILLS = Set.of("PROOF_OF_INCOME", "PROOF_OF_RESIDENCE", "GAP_STIP",
            "ID_VERIFICATION", "OUTBOUND_CALL", "FRAUD_INVESTIGATION", "CLEAN_FUNDING", "GENERAL_OPS",
            "STIPULATIONS_GENERALIST");
    private static final Set<String> GEOGRAPHIES =
            Set.of("US_CENTRAL", "US_EAST", "US_WEST", "LATAM_NEARSHORE", "APAC_OPS");
    private static final Set<String> NEVER_RELAXED = Set.of("FRAUD_INVESTIGATION", "OUTBOUND_CALL");
    /** Routing and relaxation depend on these queues requiring these skills, so they must never be removed. */
    private static final Map<String, String> MANDATORY_SKILL = Map.of(
            "FRAUD_SPECIALIST_QUEUE", "FRAUD_INVESTIGATION",
            "OUTBOUND_CALL_QUEUE", "OUTBOUND_CALL",
            "GENERAL_STIPULATIONS_QUEUE", "STIPULATIONS_GENERALIST");

    private final QueueAdminRepository queues;
    private final AgentRepository agents;

    public QueueService(QueueAdminRepository queues, AgentRepository agents) {
        this.queues = queues;
        this.agents = agents;
    }

    public List<QueueView> list() {
        return queues.findAll();
    }

    public QueueView get(UUID id) {
        return queues.find(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No queue " + id));
    }

    public List<Agent> eligibleAgents(UUID id) {
        get(id);
        return agents.findEligible(id);
    }

    public QueueView create(QueueRequest request, String user) {
        UserHeader.check(user);
        validate(request);
        guardRelaxable(request);
        try {
            return get(queues.insert(request, user));
        } catch (DuplicateKeyException e) {
            throw nameTaken(request);
        }
    }

    public QueueView update(UUID id, QueueRequest request, String user) {
        UserHeader.check(user);
        QueueView current = get(id);
        validate(request);
        guardRelaxable(request);
        if (current.system()) {
            guardSystemQueue(current, request);
        }
        try {
            queues.update(id, request, user);
        } catch (DuplicateKeyException e) {
            throw nameTaken(request);
        }
        return get(id);
    }

    public void delete(UUID id, String user) {
        UserHeader.check(user);
        guard(!get(id).system(), "Seeded queues cannot be deleted");
        try {
            queues.delete(id);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Rules or assignments use this queue; deactivate it instead");
        }
    }

    private static void validate(QueueRequest q) {
        require(q.name() != null && !q.name().isBlank() && q.name().length() <= 100, "name must have 1 to 100 characters");
        require(q.queueType() != null && TYPES.contains(q.queueType()), "queueType must be one of " + TYPES);
        require(q.priority() != null && q.priority() > 0, "priority must be positive");
        require(q.maxDepthThreshold() != null && q.maxDepthThreshold() > 0, "maxDepthThreshold must be positive");
        require(Set.of("ACTIVE", "INACTIVE").contains(q.status()), "status must be ACTIVE or INACTIVE");
        require(!q.allowedAgentGeographies().isEmpty() && GEOGRAPHIES.containsAll(q.allowedAgentGeographies()),
                "allowedAgentGeographies needs at least one of " + GEOGRAPHIES);
        require(SKILLS.containsAll(q.requiredSkills()), "requiredSkills must be from " + SKILLS);
        require(q.effectiveStartAt() == null || q.effectiveEndAt() == null
                || q.effectiveEndAt().isAfter(q.effectiveStartAt()), "effectiveEndAt must be after effectiveStartAt");
    }

    private static void guardRelaxable(QueueRequest request) {
        guard(!request.relaxable() || NEVER_RELAXED.stream().noneMatch(request.requiredSkills()::contains),
                "Fraud and outbound-call queues cannot be relaxable");
    }

    private static void guardSystemQueue(QueueView current, QueueRequest request) {
        guard(current.name().equals(request.name()) && current.queueType().equals(request.queueType()),
                "Seeded queues cannot be renamed or given another type");
        String skill = MANDATORY_SKILL.get(current.name());
        guard(skill == null || request.requiredSkills().contains(skill), current.name() + " must keep " + skill);
        guard(!current.name().equals("DEFAULT_EXCEPTION_QUEUE") || request.status().equals("ACTIVE")
                && request.effectiveStartAt() == null && request.effectiveEndAt() == null,
                "DEFAULT_EXCEPTION_QUEUE must stay active without dates");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }

    private static void guard(boolean condition, String message) {
        if (!condition) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, message);
        }
    }

    private static ResponseStatusException nameTaken(QueueRequest request) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "A queue is already named " + request.name());
    }
}
