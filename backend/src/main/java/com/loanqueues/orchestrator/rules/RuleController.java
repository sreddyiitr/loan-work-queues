package com.loanqueues.orchestrator.rules;

import com.loanqueues.orchestrator.config.RequiresRole;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@RequestMapping("/api/v1/rules")
public class RuleController {

    private final RuleService rules;

    public RuleController(RuleService rules) {
        this.rules = rules;
    }

    @GetMapping
    public List<RuleView> list() {
        return rules.list();
    }

    @GetMapping("/{id}")
    public RuleView get(@PathVariable UUID id) {
        return rules.get(id);
    }

    @RequiresRole("SUPERVISOR")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RuleView create(@RequestBody RuleRequest request, @RequestHeader("X-User") String user) {
        return rules.create(request, user);
    }

    @RequiresRole("SUPERVISOR")
    @PutMapping("/{id}")
    public RuleView update(@PathVariable UUID id, @RequestBody RuleRequest request,
            @RequestHeader("X-User") String user) {
        return rules.update(id, request, user);
    }

    @RequiresRole("SUPERVISOR")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, @RequestHeader("X-User") String user) {
        rules.delete(id, user);
    }
}
