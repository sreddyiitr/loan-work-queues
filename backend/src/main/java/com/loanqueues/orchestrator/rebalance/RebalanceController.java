package com.loanqueues.orchestrator.rebalance;

import com.loanqueues.orchestrator.config.RequiresRole;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class RebalanceController {

    private final MetricsService metrics;
    private final RebalanceService rebalances;

    public RebalanceController(MetricsService metrics, RebalanceService rebalances) {
        this.metrics = metrics;
        this.rebalances = rebalances;
    }

    @GetMapping("/queues/metrics")
    public List<QueueMetrics> metrics() {
        return metrics.all();
    }

    @RequiresRole("SUPERVISOR")
    @PostMapping("/queues/rebalance")
    public RebalanceResult rebalance(@RequestBody RebalanceRequest request, @RequestHeader("X-User") String user) {
        return rebalances.run(request, user);
    }

    @GetMapping("/rebalance-audit-logs")
    public List<RebalanceLogEntry> logs() {
        return rebalances.latestLogs();
    }
}
