package com.loanqueues.orchestrator.queues;

import com.loanqueues.orchestrator.agents.Agent;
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
@RequestMapping("/api/v1/queues")
public class QueueController {

    private final QueueService queues;

    public QueueController(QueueService queues) {
        this.queues = queues;
    }

    @GetMapping
    public List<QueueView> list() {
        return queues.list();
    }

    @GetMapping("/{queueId}")
    public QueueView get(@PathVariable UUID queueId) {
        return queues.get(queueId);
    }

    @GetMapping("/{queueId}/eligible-agents")
    public List<Agent> eligibleAgents(@PathVariable UUID queueId) {
        return queues.eligibleAgents(queueId);
    }

    @RequiresRole("SUPERVISOR")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public QueueView create(@RequestBody QueueRequest request, @RequestHeader("X-User") String user) {
        return queues.create(request, user);
    }

    @RequiresRole("SUPERVISOR")
    @PutMapping("/{queueId}")
    public QueueView update(@PathVariable UUID queueId, @RequestBody QueueRequest request,
            @RequestHeader("X-User") String user) {
        return queues.update(queueId, request, user);
    }

    @RequiresRole("SUPERVISOR")
    @DeleteMapping("/{queueId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID queueId, @RequestHeader("X-User") String user) {
        queues.delete(queueId, user);
    }
}
