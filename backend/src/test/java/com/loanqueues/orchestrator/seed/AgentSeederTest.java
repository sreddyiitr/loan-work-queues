package com.loanqueues.orchestrator.seed;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.loanqueues.orchestrator.agents.AgentRepository;
import java.util.List;
import org.junit.jupiter.api.Test;

class AgentSeederTest {

    @Test
    void createsFiveAgentsPerGeography() {
        AgentRepository agents = mock();
        new AgentSeeder(agents).run(null);

        for (String geography : List.of("US_CENTRAL", "US_EAST", "US_WEST", "LATAM_NEARSHORE", "APAC_OPS")) {
            verify(agents, times(5)).insertIfAbsent(any(), any(), eq(geography), any());
        }
        verify(agents).insertIfAbsent("AG-USE-1", "Test Agent USE-1", "US_EAST", List.of("FRAUD_INVESTIGATION"));
    }
}
