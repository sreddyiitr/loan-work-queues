package com.loanqueues.orchestrator.rebalance;

import com.loanqueues.orchestrator.config.RequiresRole;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/skill-relaxation-policies")
public class PolicyController {

    private final PolicyService policies;

    public PolicyController(PolicyService policies) {
        this.policies = policies;
    }

    @GetMapping
    public List<RelaxationPolicy> list() {
        return policies.list();
    }

    @RequiresRole("SUPERVISOR")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RelaxationPolicy create(@RequestBody PolicyRequest request, @RequestHeader("X-User") String user) {
        return policies.create(request, user);
    }

    @RequiresRole("SUPERVISOR")
    @PutMapping("/{policyId}")
    public RelaxationPolicy update(@PathVariable UUID policyId, @RequestBody PolicyRequest request,
            @RequestHeader("X-User") String user) {
        return policies.update(policyId, request, user);
    }
}
