package com.loanqueues.orchestrator.agents;

import static org.assertj.core.api.Assertions.assertThat;

import com.loanqueues.orchestrator.ingestion.IngestionService;
import com.loanqueues.orchestrator.routing.QueueRepository;
import com.loanqueues.orchestrator.seed.AgentSeeder;
import com.loanqueues.orchestrator.testdata.TestDataGenerator;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/** All 25 agents work all seeded applications at the same time until nothing is left (AC-3). */
@SpringBootTest
@ActiveProfiles("test")
class DrainIT {

    private record Pull(Agent agent, WorkItem item) {}

    @Autowired
    JdbcClient jdbc;

    @Autowired
    AgentRepository agents;

    @Autowired
    QueueRepository queues;

    @Autowired
    WorkService work;

    @Autowired
    IngestionService ingestion;

    @BeforeEach
    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM queue_assignments").update();
        jdbc.sql("DELETE FROM applications").update();
        jdbc.sql("DELETE FROM agents").update();
    }

    @Test
    void everyItemIsWorkedOnceByAQualifiedAgent() throws Exception {
        new AgentSeeder(agents).run(null);
        ingestAll();

        List<Pull> pulls = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(25)) {
            List<Future<List<Pull>>> workers = new ArrayList<>();
            for (Agent agent : agents.findAll()) {
                workers.add(pool.submit(() -> workUntilEmpty(agent)));
            }
            for (Future<List<Pull>> worker : workers) {
                pulls.addAll(worker.get());
            }
        }

        assertThat(pulls).hasSize(245);
        assertThat(pulls).extracting(p -> p.item().assignmentId()).doesNotHaveDuplicates();
        assertThat(pulls).allSatisfy(p -> assertThat(queues.getByName(p.item().queueName())
                .accepts(p.agent().certifiedSkills(), p.agent().geography())).isTrue());

        ingestAll(); // seeding again must not bring finished work back
        assertThat(jdbc.sql("SELECT DISTINCT assignment_status FROM queue_assignments").query(String.class).list())
                .containsExactly("COMPLETED");
        assertThat(jdbc.sql("SELECT count(*) FROM queue_assignments").query(Integer.class).single()).isEqualTo(245);
    }

    private List<Pull> workUntilEmpty(Agent agent) {
        List<Pull> pulls = new ArrayList<>();
        Optional<WorkItem> item = work.next(agent.id(), agent.agentCode());
        while (item.isPresent()) {
            pulls.add(new Pull(agent, item.get()));
            work.complete(agent.id(), item.get().assignmentId(), agent.agentCode());
            item = work.next(agent.id(), agent.agentCode());
        }
        return pulls;
    }

    private void ingestAll() {
        TestDataGenerator.seededApps().forEach(app -> ingestion.process(app.id()));
    }
}
