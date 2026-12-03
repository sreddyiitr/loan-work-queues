package com.loanqueues.orchestrator.rebalance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.loanqueues.orchestrator.agents.AgentRepository;
import com.loanqueues.orchestrator.ingestion.IngestionService;
import com.loanqueues.orchestrator.seed.AgentSeeder;
import com.loanqueues.orchestrator.testdata.TestDataGenerator;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Starts every test with the 260 seeded applications and 25 agents. */
@SpringBootTest
@ActiveProfiles("test")
class RebalanceIT {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    AgentRepository agents;

    @Autowired
    IngestionService ingestion;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        cleanUp();
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        new AgentSeeder(agents).run(null);
        TestDataGenerator.seededApps().forEach(app -> ingestion.process(app.id()));
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM queue_assignments").update();
        jdbc.sql("DELETE FROM applications").update();
        jdbc.sql("DELETE FROM agents").update();
    }

    @Test
    void metricsShowExactlyTheTwoSeededSpikes() throws Exception {
        List<String> spikes = new ArrayList<>();
        for (JsonNode queue : metrics()) {
            if (queue.get("spike").booleanValue()) {
                spikes.add("%s %d/%d".formatted(queue.get("name").stringValue(), queue.get("ready").intValue(),
                        queue.get("maxDepthThreshold").intValue()));
            }
            if (queue.get("name").stringValue().equals("GENERAL_STIPULATIONS_QUEUE")) {
                assertThat(queue.get("eligibleAgents").intValue()).isEqualTo(6);
                assertThat(queue.get("eligibleByGeography").get("US_EAST").intValue()).isEqualTo(2);
                assertThat(queue.get("eligibleBySkill").get("PROOF_OF_INCOME").intValue()).isEqualTo(1);
            }
        }
        assertThat(spikes).containsExactly("PROOF_OF_INCOME_QUEUE 60/40", "PROOF_OF_RESIDENCE_QUEUE 35/25");
    }

    private JsonNode metrics() throws Exception {
        return MAPPER.readTree(
                mvc.perform(get("/api/v1/queues/metrics")).andReturn().getResponse().getContentAsString());
    }
}
