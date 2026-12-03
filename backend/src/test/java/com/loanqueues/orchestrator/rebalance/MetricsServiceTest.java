package com.loanqueues.orchestrator.rebalance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.loanqueues.orchestrator.agents.Agent;
import com.loanqueues.orchestrator.agents.AgentRepository;
import com.loanqueues.orchestrator.rebalance.MetricsRepository.QueueCounts;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MetricsServiceTest {

    @Test
    void spikesOnlyAboveThresholdAndCountsAgents() {
        UUID id = UUID.randomUUID();
        MetricsRepository repository = mock();
        AgentRepository agents = mock();
        when(repository.counts()).thenReturn(List.of(
                new QueueCounts(id, "A", 1, 10, 10, 0, 0, 0), new QueueCounts(id, "B", 1, 10, 11, 0, 0, 0)));
        when(agents.findEligible(id)).thenReturn(List.of(
                agent("US_EAST", Set.of("X", "Y")), agent("US_EAST", Set.of("X")), agent("US_WEST", Set.of("X"))));

        List<QueueMetrics> metrics = new MetricsService(repository, agents).all();

        assertThat(metrics).extracting(QueueMetrics::spike).containsExactly(false, true);
        assertThat(metrics.getFirst().eligibleAgents()).isEqualTo(3);
        assertThat(metrics.getFirst().eligibleByGeography()).isEqualTo(Map.of("US_EAST", 2, "US_WEST", 1));
        assertThat(metrics.getFirst().eligibleBySkill()).isEqualTo(Map.of("X", 3, "Y", 1));
    }

    private static Agent agent(String geography, Set<String> skills) {
        return new Agent(UUID.randomUUID(), "AG", "Test", geography, skills, true);
    }
}
