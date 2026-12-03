package com.loanqueues.orchestrator.rebalance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.loanqueues.orchestrator.agents.Agent;
import com.loanqueues.orchestrator.agents.AgentRepository;
import com.loanqueues.orchestrator.agents.WorkItem;
import com.loanqueues.orchestrator.agents.WorkService;
import com.loanqueues.orchestrator.ingestion.IngestionService;
import com.loanqueues.orchestrator.seed.AgentSeeder;
import com.loanqueues.orchestrator.testdata.TestDataGenerator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Starts every test with the 260 seeded applications and 25 agents. */
@SpringBootTest
@ActiveProfiles("test")
class RebalanceIT {

    private static final String INCOME = "PROOF_OF_INCOME_QUEUE";
    private static final String RESIDENCE = "PROOF_OF_RESIDENCE_QUEUE";
    private static final String GENERAL = "GENERAL_STIPULATIONS_QUEUE";
    private static final String EXCEPTION = "DEFAULT_EXCEPTION_QUEUE";
    private static final List<String> APPROVED = List.of("APPROVED_QUEUE", "APPROVED_TX_QUEUE", "APPROVED_CA_QUEUE",
            "APPROVED_NY_QUEUE", "APPROVED_FL_QUEUE");
    private static final String US = "{US_CENTRAL,US_EAST,US_WEST}";
    private static final String ALL = "{US_CENTRAL,US_EAST,US_WEST,LATAM_NEARSHORE,APAC_OPS}";
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    AgentRepository agents;

    @Autowired
    IngestionService ingestion;

    @Autowired
    WorkService work;

    @Autowired
    PlatformTransactionManager transactions;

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
        jdbc.sql("DELETE FROM rebalance_audit_logs").update();
        jdbc.sql("DELETE FROM skill_relaxation_policies WHERE created_by IN ('it', 'sam')").update();
        jdbc.sql("DELETE FROM queue_assignments").update();
        jdbc.sql("DELETE FROM applications").update();
        jdbc.sql("DELETE FROM agents").update();
        jdbc.sql("DELETE FROM queues WHERE created_by = 'it'").update();
        jdbc.sql("UPDATE queues SET is_relaxable = name IN (?, ?), status = 'ACTIVE' WHERE is_system")
                .params(INCOME, RESIDENCE).update();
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

    @Test
    void relaxationClearsBothSpikesAndGeneralistsGetTheWork() throws Exception {
        assertThat(rebalance(relax(INCOME), 200).get("movedCount").intValue()).isEqualTo(20);

        // This agent has the generalist skill but not the income skill
        jdbc.sql("DELETE FROM queue_assignments WHERE queue_id = ?").param(id("ID_VERIFICATION_QUEUE")).update();
        Agent agent = agents.findAll().stream().filter(a -> a.agentCode().equals("AG-APC-4")).findFirst().orElseThrow();
        WorkItem item = work.next(agent.id(), agent.agentCode()).orElseThrow();
        assertThat(item.queueName()).isEqualTo(GENERAL);
        assertThat(item.openTasks()).containsAnyOf("PROOF_OF_INCOME", "INCOME_STIP");

        assertThat(rebalance(relax(RESIDENCE), 200).get("movedCount").intValue()).isEqualTo(10);
        for (JsonNode queue : metrics()) {
            assertThat(queue.get("spike").booleanValue()).as(queue.toString()).isFalse();
            if (queue.get("name").stringValue().equals(GENERAL)) {
                assertThat(queue.get("relaxed").intValue()).isEqualTo(30);
            }
        }
    }

    @Test
    void newestItemsMoveAndKeepTheirWaitingTime() throws Exception {
        List<String> newest = jdbc.sql("""
                SELECT application_id || assigned_at FROM queue_assignments WHERE queue_id = ?
                ORDER BY assigned_at DESC, id LIMIT 20""").param(id(INCOME)).query(String.class).list();
        rebalance(relax(INCOME), 200);
        assertThat(jdbc.sql("""
                SELECT application_id || assigned_at FROM queue_assignments
                WHERE queue_id = ? AND is_skill_relaxed AND rebalanced_at IS NOT NULL AND updated_by = 'sam'""")
                .param(id(GENERAL)).query(String.class).list()).containsExactlyInAnyOrderElementsOf(newest);
    }

    @Test
    void fraudAndOutboundWorkNeverLeavesForAnUnqualifiedQueue() throws Exception {
        // Even if the database were misconfigured to allow relaxing them
        jdbc.sql("UPDATE queues SET is_relaxable = TRUE WHERE is_system").update();
        List<String> targets = jdbc.sql("SELECT name FROM queues WHERE is_system").query(String.class).list();
        for (String source : List.of("FRAUD_SPECIALIST_QUEUE", "OUTBOUND_CALL_QUEUE")) {
            int before = depth(source);
            assertThat(before).isPositive();
            policy(source, GENERAL);
            rebalance(relax(source), 409);
            for (String target : targets) {
                if (!target.equals(source)) {
                    rebalance(transfer("OVERFLOW_SPILLOVER", source, target, ""), 409);
                    rebalance(transfer("MANUAL_TRANSFER", source, target, ",\"count\":5"), 409);
                    rebalance(even(List.of(source, target)), 409);
                }
            }
            assertThat(depth(source)).isEqualTo(before);
        }
        assertThat(logs()).isEmpty();
    }

    @Test
    void outboundWorkInAnExceptionQueueMovesOnlyToProtectedQueues() throws Exception {
        for (String from : List.of("OUTBOUND_CALL_QUEUE", "FUNDING_CLEAN_QUEUE")) {
            jdbc.sql("""
                    UPDATE queue_assignments SET queue_id = ?
                    WHERE id = (SELECT id FROM queue_assignments WHERE queue_id = ? LIMIT 1)""")
                    .params(id(EXCEPTION), id(from)).update();
        }
        queue("IT_OUTBOUND", "STANDARD", 10, "{GENERAL_OPS,OUTBOUND_CALL}", US);
        queue("IT_EXCEPTION", "EXCEPTION", 10, "{GENERAL_OPS}", US);

        String five = ",\"count\":5";
        assertThat(moved(transfer("MANUAL_TRANSFER", EXCEPTION, "APPROVED_QUEUE", five))).isEqualTo(1);
        assertThat(depth(EXCEPTION)).isEqualTo(1);
        assertThat(moved(transfer("MANUAL_TRANSFER", EXCEPTION, "IT_EXCEPTION", five))).isEqualTo(1);
        assertThat(moved(transfer("MANUAL_TRANSFER", "IT_EXCEPTION", "APPROVED_QUEUE", five))).isZero();
        assertThat(moved(transfer("MANUAL_TRANSFER", "IT_EXCEPTION", "IT_OUTBOUND", five))).isEqualTo(1);
    }

    @Test
    void otherGuardrailsAndInvalidInput() throws Exception {
        String count = ",\"count\":5";
        String tx = "APPROVED_TX_QUEUE";
        queue("IT_ALL_GEOGRAPHIES", "STANDARD", 10, "{GENERAL_OPS}", ALL);
        queue("IT_US_GENERALIST", "SPECIALIST", 10, "{STIPULATIONS_GENERALIST}", US);
        rebalance(transfer("MANUAL_TRANSFER", tx, tx, count), 409);
        rebalance(transfer("MANUAL_TRANSFER", tx, "IT_ALL_GEOGRAPHIES", count), 409);
        rebalance(transfer("MANUAL_TRANSFER", INCOME, GENERAL, count), 409);
        rebalance(even(List.of("APPROVED_QUEUE", "UNFUNDED_DISPOSITION_QUEUE")), 409);
        rebalance(relax("GAP_VERIFICATION_QUEUE"), 409); // no policy
        policy("GAP_VERIFICATION_QUEUE", GENERAL);
        rebalance(relax("GAP_VERIFICATION_QUEUE"), 409); // not relaxable
        jdbc.sql("UPDATE queues SET is_relaxable = TRUE WHERE name = 'ID_VERIFICATION_QUEUE'").update();
        policy("ID_VERIFICATION_QUEUE", "IT_US_GENERALIST");
        rebalance(relax("ID_VERIFICATION_QUEUE"), 409); // not a generalist queue
        jdbc.sql("UPDATE queues SET status = 'INACTIVE' WHERE name = ?").param(tx).update();
        rebalance(transfer("MANUAL_TRANSFER", "APPROVED_QUEUE", tx, count), 409);
        rebalance(even(List.of("APPROVED_QUEUE", tx)), 409);

        rebalance("{}", 400);
        rebalance("{\"strategy\":\"OTHER\"}", 400);
        rebalance(transfer("OVERFLOW_SPILLOVER", "APPROVED_QUEUE", tx, count), 400);
        rebalance(transfer("OVERFLOW_SPILLOVER", "APPROVED_QUEUE", tx, ",\"state\":\"TX\""), 400);
        rebalance(transfer("MANUAL_TRANSFER", "APPROVED_QUEUE", tx, ",\"count\":0"), 400);
        rebalance(transfer("MANUAL_TRANSFER", "APPROVED_QUEUE", tx, count + ",\"state\":\"Texas\""), 400);
        rebalance(transfer("MANUAL_TRANSFER", "APPROVED_QUEUE", tx,
                count + ",\"notes\":\"%s\"".formatted("x".repeat(501))), 400);
        rebalance(even(List.of(tx)), 400);
        rebalance(even(List.of(tx, tx)), 400);
        rebalance("{\"strategy\":\"SKILL_RELAXATION\",\"sourceQueueId\":\"%s\"}".formatted(UUID.randomUUID()), 404);
        assertThat(logs()).isEmpty();
    }

    @Test
    void spilloverTransferAndLeastLoadedMoveTheRightAmount() throws Exception {
        queue("IT_INCOME", "SPECIALIST", 12, "{PROOF_OF_INCOME}", ALL);
        assertThat(moved(transfer("OVERFLOW_SPILLOVER", INCOME, "IT_INCOME", ""))).isEqualTo(12);
        assertThat(moved(transfer("OVERFLOW_SPILLOVER", INCOME, "IT_INCOME", ""))).isZero();

        String fromIllinois = ",\"state\":\"IL\",\"count\":";
        int illinois = jdbc.sql("""
                SELECT count(*) FROM queue_assignments JOIN applications USING (application_id)
                WHERE queue_id = ? AND state = 'IL'""").param(id(INCOME)).query(Integer.class).single();
        assertThat(illinois).isGreaterThan(1);
        assertThat(moved(transfer("MANUAL_TRANSFER", INCOME, "IT_INCOME", fromIllinois + 1))).isEqualTo(1);
        assertThat(moved(transfer("MANUAL_TRANSFER", INCOME, "IT_INCOME", fromIllinois + 99))).isEqualTo(illinois - 1);

        int total = 0;
        for (String queue : APPROVED) {
            total += depth(queue);
        }
        assertThat(moved(even(APPROVED))).isPositive();
        for (String queue : APPROVED) {
            assertThat(depth(queue)).isBetween(total / 5, (total + 4) / 5);
        }
    }

    @Test
    void dryRunMatchesTheRealRunAndChangesNothing() throws Exception {
        queue("IT_INCOME", "SPECIALIST", 12, "{PROOF_OF_INCOME}", ALL);
        for (String request : List.of(relax(RESIDENCE), transfer("OVERFLOW_SPILLOVER", INCOME, "IT_INCOME", ""),
                transfer("MANUAL_TRANSFER", INCOME, "IT_INCOME", ",\"count\":3"), even(APPROVED))) {
            String before = snapshot();
            JsonNode preview = rebalance(request.replace("{\"strategy\"", "{\"dryRun\":true,\"strategy\""), 200);
            assertThat(snapshot()).isEqualTo(before);
            assertThat(preview.get("dryRun").booleanValue()).isTrue();
            assertThat(preview.get("runId").isNull()).isTrue();

            JsonNode real = rebalance(request, 200);
            assertThat(real.get("movedCount").intValue()).isPositive();
            for (String field : List.of("movedCount", "moves", "depths")) {
                assertThat(preview.get(field)).isEqualTo(real.get(field));
            }
            assertThat(snapshot()).isNotEqualTo(before);
        }
    }

    @Test
    void realRunsAreLoggedEvenIfEmpty() throws Exception {
        rebalance(relax(INCOME).replace("}", ",\"notes\":\"spike\"}"), 200);
        rebalance(relax(INCOME), 200);
        JsonNode evened = rebalance(even(APPROVED), 200);
        rebalance(even(APPROVED), 200);

        JsonNode logs = logs();
        int pairs = evened.get("moves").size();
        assertThat(logs).hasSize(3 + pairs);
        assertThat(logs).allSatisfy(log -> assertThat(log.get("triggeredBy").stringValue()).isEqualTo("sam"));
        assertThat(logs.get(0).get("movedCount").intValue()).isZero();
        assertThat(logs.get(0).get("sourceQueue").isNull()).isTrue();
        for (int i = 1; i <= pairs; i++) {
            assertThat(logs.get(i).get("runId")).isEqualTo(evened.get("runId"));
        }
        assertThat(logs.get(pairs + 1).get("movedCount").intValue()).isZero();
        JsonNode first = logs.get(pairs + 2);
        assertThat(first.get("movedCount").intValue()).isEqualTo(20);
        assertThat(first.get("notes").stringValue()).isEqualTo("spike");
        assertThat(first.get("strategy").stringValue()).isEqualTo("SKILL_RELAXATION");
        assertThat(first.get("sourceQueue").stringValue()).isEqualTo(INCOME);
        assertThat(first.get("targetQueue").stringValue()).isEqualTo(GENERAL);
    }

    @Test
    void rebalancedWorkStaysUntilDataChangesOrTheQueueCloses() throws Exception {
        rebalance(relax(INCOME), 200);
        TestDataGenerator.seededApps().forEach(app -> ingestion.process(app.id()));
        assertThat(depth(GENERAL)).isEqualTo(20);
        assertThat(depth(INCOME)).isEqualTo(40);

        jdbc.sql("DELETE FROM queue_assignments WHERE queue_id = ?").param(id("ID_VERIFICATION_QUEUE")).update();
        Agent agent = agents.findAll().stream().filter(a -> a.agentCode().equals("AG-APC-4")).findFirst().orElseThrow();
        WorkItem item = work.next(agent.id(), agent.agentCode()).orElseThrow();
        work.release(agent.id(), item.assignmentId(), agent.agentCode(), false);
        assertThat(where(item.applicationId())).isEqualTo(GENERAL + " relaxed rebalanced");

        // The next event brings other data than what is stored
        jdbc.sql("UPDATE applications SET loan_amount = 1 WHERE application_id = ?")
                .param(item.applicationId()).update();
        ingestion.process(item.applicationId());
        assertThat(where(item.applicationId())).isEqualTo(INCOME);

        WorkItem second = work.next(agent.id(), agent.agentCode()).orElseThrow();
        jdbc.sql("UPDATE queues SET status = 'INACTIVE' WHERE name = ?").param(GENERAL).update();
        work.release(agent.id(), second.assignmentId(), agent.agentCode(), false);
        assertThat(where(second.applicationId())).isEqualTo(INCOME);
        TestDataGenerator.seededApps().forEach(app -> ingestion.process(app.id()));
        assertThat(depth(GENERAL)).isZero();
        assertThat(depth(INCOME)).isEqualTo(60);
    }

    @Test
    void itemsOfApplicationsBeingUpdatedAreSkipped() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            jdbc.sql("""
                    UPDATE applications SET facts_changed_at = clock_timestamp()
                    WHERE application_id IN (SELECT application_id FROM queue_assignments WHERE queue_id = ?)""")
                    .param(id(INCOME)).update();
            String request = relax(INCOME);
            assertThat(CompletableFuture.supplyAsync(() -> {
                try {
                    return moved(request);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }).orTimeout(10, TimeUnit.SECONDS).join()).isZero();
        });
    }

    @Test
    void policiesAreValidatedAndUsed() throws Exception {
        String url = "/api/v1/skill-relaxation-policies";
        assertThat(call(HttpMethod.GET, url, "", 200)).hasSize(2);
        call(HttpMethod.POST, url, policyBody(INCOME, GENERAL, 10, true), 409); // already has one
        call(HttpMethod.POST, url, policyBody("FRAUD_SPECIALIST_QUEUE", GENERAL, 10, true), 409);
        call(HttpMethod.POST, url, policyBody("OUTBOUND_CALL_QUEUE", GENERAL, 10, true), 409);
        call(HttpMethod.POST, url, policyBody(INCOME, RESIDENCE, 10, true), 409);
        call(HttpMethod.POST, url, policyBody(INCOME, GENERAL, 10, true).replace("\"APAC_OPS\",", ""), 409);
        call(HttpMethod.POST, url, "{}", 400);
        call(HttpMethod.POST, url, policyBody(INCOME, GENERAL, 0, true), 400);
        call(HttpMethod.POST, url, policyBody(INCOME, GENERAL, 10, true).replace("US_EAST", "MARS"), 400);
        call(HttpMethod.POST, url, policyBody(INCOME, INCOME, 10, true), 400);
        call(HttpMethod.POST, url,
                policyBody(INCOME, GENERAL, 10, true).replace(id(INCOME).toString(), UUID.randomUUID().toString()), 404);
        call(HttpMethod.PUT, url + "/" + UUID.randomUUID(), policyBody(INCOME, GENERAL, 10, false), 404);

        jdbc.sql("UPDATE queues SET is_relaxable = TRUE WHERE name = 'GAP_VERIFICATION_QUEUE'").update();
        String gap = "GAP_VERIFICATION_QUEUE";
        JsonNode created = call(HttpMethod.POST, url, policyBody(gap, GENERAL, 10, true), 201);
        String one = url + "/" + created.get("id").stringValue();
        call(HttpMethod.PUT, one, policyBody(INCOME, GENERAL, 10, true), 409);
        call(HttpMethod.PUT, one, policyBody(gap, GENERAL, 20, true), 200);
        assertThat(moved(relax(gap))).isEqualTo(5); // 25 items, trigger now 20

        // A policy can be switched off even after its queue stopped being relaxable
        jdbc.sql("UPDATE queues SET is_relaxable = FALSE WHERE name = 'GAP_VERIFICATION_QUEUE'").update();
        call(HttpMethod.PUT, one, policyBody(gap, GENERAL, 20, true), 409);
        call(HttpMethod.PUT, one, policyBody(gap, GENERAL, 20, false), 200);
        rebalance(relax(gap), 409);
    }

    @Test
    void simultaneousRelaxationsMoveTheExcessOnce() throws Exception {
        CyclicBarrier start = new CyclicBarrier(2);
        String request = relax(INCOME);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> runs = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                runs.add(pool.submit(() -> {
                    start.await();
                    return moved(request);
                }));
            }
            assertThat(List.of(runs.get(0).get(), runs.get(1).get())).containsExactlyInAnyOrder(20, 0);
        }
        assertThat(depth(INCOME)).isEqualTo(40);
    }

    @Test
    void workInProgressNeverMovesAndNothingIsLostWhileAgentsPull() throws Exception {
        queue("IT_INCOME", "SPECIALIST", 100, "{PROOF_OF_INCOME}", ALL);
        List<String> requests = List.of(transfer("MANUAL_TRANSFER", INCOME, "IT_INCOME", ",\"count\":5"),
                relax(INCOME), relax(RESIDENCE), even(APPROVED),
                transfer("MANUAL_TRANSFER", "IT_INCOME", INCOME, ",\"count\":5"));
        List<Agent> all = agents.findAll();
        int applications = jdbc.sql("SELECT count(*) FROM queue_assignments").query(Integer.class).single();
        Map<UUID, String> pulledFrom = new ConcurrentHashMap<>();
        AtomicBoolean rebalancingDone = new AtomicBoolean();
        int moved = 0;
        try (ExecutorService pool = Executors.newFixedThreadPool(all.size())) {
            List<Future<?>> agentRuns = new ArrayList<>();
            for (Agent agent : all) {
                agentRuns.add(pool.submit(() -> {
                    workUntilEmpty(agent, pulledFrom, rebalancingDone);
                    return null;
                }));
            }
            try {
                for (int i = 0; i < 20; i++) {
                    for (String request : requests) {
                        moved += moved(request);
                    }
                }
            } finally {
                rebalancingDone.set(true);
            }
            for (Future<?> run : agentRuns) {
                run.get(60, TimeUnit.SECONDS);
            }
        }

        assertThat(moved).isPositive();
        assertThat(pulledFrom).hasSize(applications);
        Map<UUID, String> finishedIn = new ConcurrentHashMap<>();
        jdbc.sql("""
                SELECT qa.id, q.name FROM queue_assignments qa JOIN queues q ON q.id = qa.queue_id
                WHERE assignment_status = 'COMPLETED'""")
                .query(rs -> {
                    finishedIn.put(rs.getObject("id", UUID.class), rs.getString("name"));
                });
        assertThat(finishedIn).isEqualTo(pulledFrom);
        assertThat(jdbc.sql("SELECT count(DISTINCT application_id) = count(*) FROM queue_assignments")
                .query(Boolean.class).single()).isTrue();
    }

    private void workUntilEmpty(Agent agent, Map<UUID, String> pulledFrom, AtomicBoolean rebalancingDone)
            throws InterruptedException {
        while (true) {
            boolean last = rebalancingDone.get(); // read first: a rebalance may hide items while it runs
            WorkItem item = work.next(agent.id(), agent.agentCode()).orElse(null);
            if (item == null && last) {
                return;
            }
            Thread.sleep(10);
            if (item != null) {
                assertThat(pulledFrom.put(item.assignmentId(), item.queueName())).isNull();
                work.complete(agent.id(), item.assignmentId(), agent.agentCode());
            }
        }
    }

    private JsonNode call(HttpMethod method, String url, String body, int expectedStatus) throws Exception {
        MockHttpServletResponse response = mvc.perform(request(method, url)
                .header("X-Role", "SUPERVISOR").header("X-User", "sam")
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse();
        assertThat(response.getStatus()).as(body + " " + response.getContentAsString()).isEqualTo(expectedStatus);
        return MAPPER.readTree(response.getContentAsString());
    }

    private String policyBody(String source, String fallback, int trigger, boolean active) {
        return """
                {"sourceQueueId":"%s","fallbackQueueId":"%s","triggerDepthThreshold":%d,"active":%s,
                 "allowedGeographies":["APAC_OPS","US_CENTRAL","US_EAST","US_WEST","LATAM_NEARSHORE"]}"""
                .formatted(id(source), id(fallback), trigger, active);
    }

    private String where(String applicationId) {
        return jdbc.sql("""
                SELECT q.name || CASE WHEN is_skill_relaxed THEN ' relaxed' ELSE '' END
                              || CASE WHEN rebalanced_at IS NOT NULL THEN ' rebalanced' ELSE '' END
                FROM queue_assignments qa JOIN queues q ON q.id = qa.queue_id
                WHERE application_id = ?""").param(applicationId).query(String.class).single();
    }

    private String relax(String source) {
        return "{\"strategy\":\"SKILL_RELAXATION\",\"sourceQueueId\":\"%s\"}".formatted(id(source));
    }

    private String transfer(String strategy, String source, String target, String extra) {
        return "{\"strategy\":\"%s\",\"sourceQueueId\":\"%s\",\"targetQueueId\":\"%s\"%s}"
                .formatted(strategy, id(source), id(target), extra);
    }

    private String even(List<String> queues) {
        return "{\"strategy\":\"LEAST_LOADED\",\"queueIds\":[%s]}".formatted(
                queues.stream().map(q -> "\"" + id(q) + "\"").collect(Collectors.joining(",")));
    }

    private int moved(String body) throws Exception {
        return rebalance(body, 200).get("movedCount").intValue();
    }

    private JsonNode rebalance(String body, int expectedStatus) throws Exception {
        return call(HttpMethod.POST, "/api/v1/queues/rebalance", body, expectedStatus);
    }

    private JsonNode logs() throws Exception {
        return MAPPER.readTree(
                mvc.perform(get("/api/v1/rebalance-audit-logs")).andReturn().getResponse().getContentAsString());
    }

    private UUID id(String queue) {
        return jdbc.sql("SELECT id FROM queues WHERE name = ?").param(queue).query(UUID.class).single();
    }

    private int depth(String queue) {
        return jdbc.sql("SELECT count(*) FROM queue_assignments WHERE queue_id = ? AND assignment_status = 'READY'")
                .param(id(queue)).query(Integer.class).single();
    }

    private void queue(String name, String type, int threshold, String skills, String geographies) {
        jdbc.sql("""
                INSERT INTO queues (name, queue_type, priority, max_depth_threshold, required_skills,
                                    allowed_agent_geographies, created_by)
                VALUES (?, ?, 60, ?, ?::TEXT[], ?::TEXT[], 'it')""")
                .params(name, type, threshold, skills, geographies).update();
    }

    private void policy(String source, String target) {
        jdbc.sql("""
                INSERT INTO skill_relaxation_policies
                    (source_queue_id, target_fallback_queue_id, allowed_geographies, trigger_depth_threshold, created_by)
                VALUES (?, ?, ?::TEXT[], 1, 'it')""").params(id(source), id(target), ALL).update();
    }

    private String snapshot() {
        StringBuilder result = new StringBuilder();
        for (String table : List.of("queues", "routing_rules", "agents", "applications", "queue_assignments",
                "skill_relaxation_policies", "rebalance_audit_logs")) {
            result.append(jdbc.sql("SELECT COALESCE(md5(string_agg(t::TEXT, '|' ORDER BY t::TEXT)), '-') FROM " + table + " t")
                    .query(String.class).single()).append(' ');
        }
        return result.toString();
    }

    private JsonNode metrics() throws Exception {
        return MAPPER.readTree(
                mvc.perform(get("/api/v1/queues/metrics")).andReturn().getResponse().getContentAsString());
    }
}
