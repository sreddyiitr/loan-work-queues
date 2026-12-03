package com.loanqueues.orchestrator.agents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.loanqueues.orchestrator.routing.QueueRepository;
import com.loanqueues.orchestrator.routing.WorkQueue;
import com.loanqueues.orchestrator.seed.AgentSeeder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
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

@SpringBootTest
@ActiveProfiles("test")
class WorkPullIT {

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    AgentRepository agents;

    @Autowired
    QueueRepository queues;

    @Autowired
    WorkService work;

    private Map<String, Agent> byCode;
    private int created;

    @BeforeEach
    void setUp() {
        cleanUp();
        new AgentSeeder(agents).run(null);
        byCode = agents.findAll().stream().collect(Collectors.toMap(Agent::agentCode, a -> a));
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM queue_assignments").update();
        jdbc.sql("DELETE FROM applications").update();
        jdbc.sql("DELETE FROM agents").update();
        jdbc.sql("UPDATE queues SET status = 'ACTIVE' WHERE is_system").update();
    }

    @Test
    void everyQueueHasTwoEligibleAgentsAndSqlAgreesWithJava() {
        assertThat(byCode).hasSize(25);
        for (String name : jdbc.sql("SELECT name FROM queues WHERE is_system").query(String.class).list()) {
            WorkQueue queue = queues.getByName(name);
            List<UUID> eligible = jdbc.sql("SELECT agent_id FROM agent_queue_eligibility WHERE queue_id = ?")
                    .param(queue.id()).query(UUID.class).list();

            assertThat(eligible).as(name).hasSizeGreaterThanOrEqualTo(2)
                    .containsExactlyInAnyOrderElementsOf(byCode.values().stream()
                            .filter(a -> queue.accepts(a.certifiedSkills(), a.geography())).map(Agent::id).toList());
        }
    }

    @Test
    void workComesByPriorityThenAge() {
        item("PROOF_OF_INCOME_QUEUE", 90);
        item("GAP_VERIFICATION_QUEUE", 10);
        item("GAP_VERIFICATION_QUEUE", 20);
        item("FRAUD_SPECIALIST_QUEUE", 99); // this agent has no fraud skill
        item("FUNDING_CLEAN_QUEUE", 1);

        List<String> pulled = new ArrayList<>();
        for (WorkItem item = pull("AG-USE-5"); item != null; item = pull("AG-USE-5")) {
            pulled.add(item.queueName() + " " + item.applicationId());
            finish(item);
        }
        assertThat(pulled).containsExactly("FUNDING_CLEAN_QUEUE APP-T5", "GAP_VERIFICATION_QUEUE APP-T3",
                "GAP_VERIFICATION_QUEUE APP-T2", "PROOF_OF_INCOME_QUEUE APP-T1");
    }

    @Test
    void closedQueueIsNotPulled() {
        item("FUNDING_CLEAN_QUEUE", 1);
        jdbc.sql("UPDATE queues SET status = 'INACTIVE' WHERE name = 'FUNDING_CLEAN_QUEUE'").update();
        assertThat(pull("AG-USW-3")).isNull();
    }

    @Test
    void itemsReleasedByTheAgentComeLast() {
        item("FUNDING_CLEAN_QUEUE", 90);
        item("FUNDING_CLEAN_QUEUE", 1);
        jdbc.sql("UPDATE queue_assignments SET last_released_by = ? WHERE application_id = 'APP-T1'")
                .param(byCode.get("AG-USW-3").id()).update();

        WorkItem first = pull("AG-USW-3");
        assertThat(first.applicationId()).isEqualTo("APP-T2");
        finish(first);
        assertThat(pull("AG-USW-3").applicationId()).isEqualTo("APP-T1");
    }

    @Test
    void outboundWorkInExceptionQueueNeedsOutboundSkill() {
        item("DEFAULT_EXCEPTION_QUEUE", 1, "OUTBOUND_CALL_STIP");
        assertThat(pull("AG-USE-4")).isNull();
        assertThat(pull("AG-USW-2")).isNotNull();
    }

    @Test
    void simultaneousAgentsGetDifferentItems() throws Exception {
        for (String queue : jdbc.sql("SELECT name FROM queues WHERE is_system").query(String.class).list()) {
            for (int i = 0; i < 10; i++) {
                item(queue, i);
            }
        }
        List<WorkItem> items = pullTogether(new ArrayList<>(byCode.keySet()));
        assertThat(items).hasSize(25).doesNotContainNull();
        assertThat(items).extracting(WorkItem::assignmentId).doesNotHaveDuplicates();
    }

    @Test
    void simultaneousRequestsOfOneAgentGetOneItem() throws Exception {
        for (int i = 0; i < 10; i++) {
            item("FUNDING_CLEAN_QUEUE", i);
        }
        List<WorkItem> items = pullTogether(List.of("AG-USW-3", "AG-USW-3", "AG-USW-3", "AG-USW-3", "AG-USW-3"));
        assertThat(items).extracting(WorkItem::assignmentId).containsOnly(items.getFirst().assignmentId());
        assertThat(jdbc.sql("SELECT count(*) FROM queue_assignments WHERE assignment_status = 'IN_PROGRESS'")
                .query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    void httpResponses() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
        Agent agent = byCode.get("AG-USW-3");
        String url = "/api/v1/agents/" + agent.id();
        mvc.perform(get("/api/v1/agents")).andExpect(jsonPath("$.length()").value(25));
        mvc.perform(get(url)).andExpect(jsonPath("$.geography").value("US_WEST"));
        mvc.perform(get("/api/v1/agents/" + UUID.randomUUID())).andExpect(status().isNotFound());

        var asAgent = post(url + "/next-work").header("X-Role", "AGENT").header("X-User", "AG-USW-3");
        mvc.perform(asAgent).andExpect(status().isNoContent());
        item("FUNDING_CLEAN_QUEUE", 1);
        mvc.perform(asAgent).andExpect(status().isOk())
                .andExpect(jsonPath("$.queueName").value("FUNDING_CLEAN_QUEUE"))
                .andExpect(jsonPath("$.rawPayload").doesNotExist());
        assertThat(jdbc.sql("SELECT updated_by FROM queue_assignments").query(String.class).single())
                .isEqualTo("AG-USW-3");

        mvc.perform(post(url + "/next-work").header("X-Role", "AGENT").header("X-User", "AG-USC-1"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/agents/" + UUID.randomUUID() + "/next-work")
                .header("X-Role", "AGENT").header("X-User", "AG-USW-3")).andExpect(status().isNotFound());
        jdbc.sql("UPDATE agents SET is_active = FALSE WHERE id = ?").param(agent.id()).update();
        mvc.perform(asAgent).andExpect(status().isConflict());
    }

    private WorkItem pull(String code) {
        return work.next(byCode.get(code).id(), code).orElse(null);
    }

    private List<WorkItem> pullTogether(List<String> codes) throws Exception {
        CyclicBarrier start = new CyclicBarrier(codes.size());
        try (ExecutorService pool = Executors.newFixedThreadPool(codes.size())) {
            List<Future<WorkItem>> pulls = new ArrayList<>();
            for (String code : codes) {
                pulls.add(pool.submit(() -> {
                    start.await();
                    return pull(code);
                }));
            }
            List<WorkItem> result = new ArrayList<>();
            for (Future<WorkItem> pull : pulls) {
                result.add(pull.get());
            }
            return result;
        }
    }

    private void finish(WorkItem item) {
        jdbc.sql("UPDATE queue_assignments SET assignment_status = 'COMPLETED', completed_at = now() WHERE id = ?")
                .param(item.assignmentId()).update();
    }

    /** Creates APP-T1, APP-T2 and so on, waiting for the given number of minutes. */
    private void item(String queue, int minutesOld, String... tasks) {
        String id = "APP-T" + ++created;
        jdbc.sql("""
                INSERT INTO applications (application_id, app_status, open_tasks, raw_payload, last_synced_at)
                VALUES (?, 'FUNDING', ?, '{}', now())""").params(id, tasks).update();
        jdbc.sql("""
                INSERT INTO queue_assignments (application_id, queue_id, assigned_at)
                SELECT ?, id, now() - make_interval(mins => ?) FROM queues WHERE name = ?""")
                .params(id, minutesOld, queue).update();
    }
}
