package com.loanqueues.orchestrator.rules;

import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Rule changes. Each write is a single auto-committed statement, so the cache refresh that follows
 * always sees it and the change is live before the API responds.
 */
@Service
public class RuleService {

    private final RuleRepository rules;
    private final DatabaseRuleLoader loader;

    public RuleService(RuleRepository rules, DatabaseRuleLoader loader) {
        this.rules = rules;
        this.loader = loader;
    }

    public List<RuleView> list() {
        return rules.findAll();
    }

    public RuleView get(UUID id) {
        return rules.find(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No rule " + id));
    }

    public RuleView create(RuleRequest request, String user) {
        requireUser(user);
        validate(request);
        UUID id;
        try {
            id = rules.insert(request, user);
        } catch (DuplicateKeyException e) {
            throw orderTaken(request);
        }
        loader.refresh();
        return get(id);
    }

    public RuleView update(UUID id, RuleRequest request, String user) {
        requireUser(user);
        requireChangeable(id);
        validate(request);
        try {
            rules.update(id, request, user);
        } catch (DuplicateKeyException e) {
            throw orderTaken(request);
        }
        loader.refresh();
        return get(id);
    }

    public void delete(UUID id, String user) {
        requireUser(user);
        requireChangeable(id);
        rules.softDelete(id, user);
        loader.refresh();
    }

    /** Checks everything except whether the order is free, and returns the parsed definition. */
    public Predicate validate(RuleRequest request) {
        require(request.name() != null && !request.name().isBlank() && request.name().length() <= 200,
                "name must have 1 to 200 characters");
        require(request.evaluationOrder() != null, "evaluationOrder is required");
        int protectedOrder = rules.highestProtectedOrder();
        require(request.evaluationOrder() > protectedOrder,
                "evaluationOrder must be above " + protectedOrder + ", the last protected rule");
        require(request.queueId() != null && rules.queueExists(request.queueId()), "queueId must be an existing queue");
        require(request.effectiveStartAt() == null || request.effectiveEndAt() == null
                || request.effectiveEndAt().isAfter(request.effectiveStartAt()),
                "effectiveEndAt must be after effectiveStartAt");
        require(request.definition() != null, "definition is required");
        return PredicateParser.parse(request.definition());
    }

    private static void requireUser(String user) {
        require(!user.isBlank() && user.length() <= 100, "X-User must have 1 to 100 characters");
    }

    private void requireChangeable(UUID id) {
        if (get(id).isProtected()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Protected rules cannot be changed");
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new InvalidRuleException(message);
        }
    }

    private static InvalidRuleException orderTaken(RuleRequest request) {
        return new InvalidRuleException("An active rule already uses evaluationOrder " + request.evaluationOrder());
    }
}
