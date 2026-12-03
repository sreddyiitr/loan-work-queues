package com.loanqueues.orchestrator.rebalance;

import com.loanqueues.orchestrator.agents.Agent;
import com.loanqueues.orchestrator.agents.AgentRepository;
import com.loanqueues.orchestrator.rebalance.MetricsRepository.QueueCounts;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;

@Service
public class MetricsService {

    private final MetricsRepository metrics;
    private final AgentRepository agents;

    public MetricsService(MetricsRepository metrics, AgentRepository agents) {
        this.metrics = metrics;
        this.agents = agents;
    }

    public List<QueueMetrics> all() {
        return metrics.counts().stream().map(this::describe).toList();
    }

    private QueueMetrics describe(QueueCounts c) {
        List<Agent> eligible = agents.findEligible(c.queueId());
        Map<String, Integer> byGeography = new TreeMap<>();
        Map<String, Integer> bySkill = new TreeMap<>();
        for (Agent agent : eligible) {
            byGeography.merge(agent.geography(), 1, Integer::sum);
            agent.certifiedSkills().forEach(skill -> bySkill.merge(skill, 1, Integer::sum));
        }
        return new QueueMetrics(c.queueId(), c.name(), c.priority(), c.ready(), c.inProgress(), c.completed(),
                c.relaxed(), c.maxDepthThreshold(), c.ready() > c.maxDepthThreshold(),
                eligible.size(), byGeography, bySkill);
    }
}
