package com.loanqueues.orchestrator.simulation;

import com.loanqueues.orchestrator.ingestion.ExternalApiClient;
import com.loanqueues.orchestrator.routing.RoutingOutcome;
import com.loanqueues.orchestrator.routing.RoutingService;
import com.loanqueues.orchestrator.routing.WorkQueue;
import com.loanqueues.orchestrator.rules.ApplicationFacts;
import com.loanqueues.orchestrator.rules.DatabaseRuleLoader;
import com.loanqueues.orchestrator.rules.Predicate;
import com.loanqueues.orchestrator.rules.RoutingRule;
import com.loanqueues.orchestrator.rules.RuleRequest;
import com.loanqueues.orchestrator.rules.RuleService;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

/** Dry run of the live routing code (FR-18). Writes nothing. */
@Service
public class SimulationService {

    private final ExternalApiClient externalApi;
    private final RoutingService routing;
    private final DatabaseRuleLoader loader;
    private final RuleService rules;

    public SimulationService(ExternalApiClient externalApi, RoutingService routing, DatabaseRuleLoader loader,
            RuleService rules) {
        this.externalApi = externalApi;
        this.routing = routing;
        this.loader = loader;
        this.rules = rules;
    }

    public SimulationResponse simulate(SimulationRequest request) {
        if ((request.applicationId() == null) == (request.payload() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Send either applicationId or payload");
        }
        List<RoutingRule> candidates = request.rule() == null ? loader.activeRules() : withDraft(request.rule());
        ApplicationFacts facts = request.payload() != null ? request.payload() : fetch(request.applicationId());

        RoutingOutcome outcome = routing.evaluate(candidates, facts);
        WorkQueue queue = outcome.decision().queue();
        return new SimulationResponse(facts,
                outcome.ruleResult().match().map(RoutingRule::name).orElse(null),
                queue == null ? null : queue.name(),
                outcome.ruleResult().trace());
    }

    /** The draft counts as active and replaces any rule with the same order, which previews an edit. */
    private List<RoutingRule> withDraft(RuleRequest draft) {
        Predicate predicate = rules.validate(draft);
        List<RoutingRule> result = new ArrayList<>(loader.activeRules());
        result.removeIf(rule -> rule.evaluationOrder() == draft.evaluationOrder());
        result.add(new RoutingRule(null, draft.name(), draft.evaluationOrder(), draft.queueId(),
                draft.effectiveStartAt(), draft.effectiveEndAt(), predicate));
        return result;
    }

    private ApplicationFacts fetch(String applicationId) {
        try {
            return externalApi.fetch(applicationId).facts();
        } catch (HttpClientErrorException.NotFound e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No application " + applicationId);
        } catch (RestClientException | IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "External application API failed", e);
        }
    }
}
