package com.loanqueues.orchestrator.rebalance;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class RebalanceController {

    private final MetricsService metrics;

    public RebalanceController(MetricsService metrics) {
        this.metrics = metrics;
    }

    @GetMapping("/queues/metrics")
    public List<QueueMetrics> metrics() {
        return metrics.all();
    }
}
