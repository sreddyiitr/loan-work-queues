package com.loanqueues.orchestrator.agents;

import com.loanqueues.orchestrator.config.RequiresRole;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/agents")
public class AgentController {

    private final AgentRepository agents;
    private final WorkService work;

    public AgentController(AgentRepository agents, WorkService work) {
        this.agents = agents;
        this.work = work;
    }

    @GetMapping
    public List<Agent> list() {
        return agents.findAll();
    }

    @GetMapping("/{agentId}")
    public Agent get(@PathVariable UUID agentId) {
        return agents.find(agentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No agent " + agentId));
    }

    /** 204 when there is nothing the agent may work. */
    @RequiresRole("AGENT")
    @PostMapping("/{agentId}/next-work")
    public ResponseEntity<WorkItem> nextWork(@PathVariable UUID agentId, @RequestHeader("X-User") String user) {
        return work.next(agentId, user).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @RequiresRole("AGENT")
    @PostMapping("/{agentId}/work/{assignmentId}/complete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void complete(@PathVariable UUID agentId, @PathVariable UUID assignmentId,
            @RequestHeader("X-User") String user) {
        work.complete(agentId, assignmentId, user);
    }

    @RequiresRole({"AGENT", "SUPERVISOR"})
    @PostMapping("/{agentId}/work/{assignmentId}/release")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(@PathVariable UUID agentId, @PathVariable UUID assignmentId,
            @RequestHeader("X-User") String user, @RequestHeader("X-Role") String role) {
        work.release(agentId, assignmentId, user, role.equals("SUPERVISOR"));
    }
}
