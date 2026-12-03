package com.loanqueues.orchestrator.ingestion;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;
import com.loanqueues.orchestrator.testdata.TestDataGenerator;
import com.loanqueues.orchestrator.testdata.TestDataGenerator.App;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.services.sqs.SqsAsyncClient;
import software.amazon.awssdk.services.sqs.model.Message;

/** SQS to database, with WireMock and Floci from the Compose stack. */
@SpringBootTest
@ActiveProfiles("test")
class IngestionIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    @Autowired
    JdbcClient jdbc;

    @Autowired
    SqsAsyncClient sqs;

    @Autowired
    IngestionService ingestion;

    @Autowired
    TransactionTemplate transactions;

    @Value("${ingestion.queue}")
    String queue;

    @Value("${ingestion.dead-letter-queue}")
    String deadLetterQueue;

    private final WireMock wireMock = new WireMock("localhost", 8089);
    private final List<StubMapping> stubs = new ArrayList<>();

    @BeforeEach
    void cleanDatabase() {
        jdbc.sql("DELETE FROM queue_assignments").update();
        jdbc.sql("DELETE FROM applications").update();
        jdbc.sql("DELETE FROM agents").update();
    }

    @AfterEach
    void removeStubs() {
        stubs.forEach(wireMock::removeStubMapping);
        cleanDatabase();
    }

    @Test
    void edgeCasesReachExpectedQueues() {
        List<String> expected = List.of(
                "DEFAULT_EXCEPTION_QUEUE", "DEFAULT_EXCEPTION_QUEUE", "GAP_VERIFICATION_QUEUE",
                "PROOF_OF_INCOME_QUEUE", "FRAUD_SPECIALIST_QUEUE", "FRAUD_SPECIALIST_QUEUE");
        List<App> apps = TestDataGenerator.edgeCaseApps();
        apps.forEach(app -> publish(app.id()));

        for (int i = 0; i < apps.size(); i++) {
            awaitAssignment(apps.get(i).id(), expected.get(i) + " READY");
        }
    }

    @Test
    void fundedEventCompletesReadyAndInProgressWork() {
        for (boolean started : List.of(false, true)) {
            String id = started ? "APP-9002" : "APP-9001";
            stub(id, "FUNDING", "[\"GAP_STIP\"]", 0);
            publish(id);
            awaitAssignment(id, "GAP_VERIFICATION_QUEUE READY");
            if (started) {
                startWork(id, "US_EAST", "GAP_STIP");
            }

            stub(id, "FUNDED", "[]", 0);
            publish(id);
            awaitAssignment(id, "GAP_VERIFICATION_QUEUE COMPLETED");
        }
    }

    @Test
    void fraudEventLeavesAgentsWhoMayNotHandleIt() {
        assertFraudOutcome("APP-9011", "US_EAST", "FRAUD_SPECIALIST_QUEUE READY", "GAP_STIP");
        assertFraudOutcome("APP-9012", "APAC_OPS", "FRAUD_SPECIALIST_QUEUE READY", "GAP_STIP", "FRAUD_INVESTIGATION");
        assertFraudOutcome("APP-9013", "US_EAST", "GAP_VERIFICATION_QUEUE IN_PROGRESS", "GAP_STIP", "FRAUD_INVESTIGATION");
    }

    @Test
    void concurrentEventsLeaveOneActiveAssignment() throws Exception {
        stub("APP-9021", "FUNDING", "[\"GAP_STIP\"]", 100);
        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            List<Future<?>> runs = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                runs.add(pool.submit(() -> ingestion.process("APP-9021")));
            }
            for (Future<?> run : runs) {
                run.get();
            }
        }
        assertThat(assignments("APP-9021")).containsExactly("GAP_VERIFICATION_QUEUE READY");
    }

    @Test
    void unknownApplicationAndMalformedEventReachDeadLetterQueue() {
        String unknown = "{\"applicationId\":\"APP-UNKNOWN-%s\"}".formatted(UUID.randomUUID());
        String malformed = "not json " + UUID.randomUUID();
        String withoutId = "{\"other\":\"%s\"}".formatted(UUID.randomUUID());
        send(unknown);
        send(malformed);
        send(withoutId);

        List<String> dead = new ArrayList<>();
        await().atMost(TIMEOUT).until(() -> {
            dead.addAll(drainDeadLetters());
            return dead.containsAll(List.of(unknown, malformed, withoutId));
        });
        assertThat(jdbc.sql("SELECT count(*) FROM applications").query(Integer.class).single()).isZero();
    }

    @Test
    void failedFetchLeavesExistingDataUntouched() {
        stub("APP-9031", "FUNDING", "[\"GAP_STIP\"]", 0);
        ingestion.process("APP-9031");
        stub("APP-9031", "FUNDED", "null", 0);

        assertThatThrownBy(() -> ingestion.process("APP-9031")).isInstanceOf(IllegalStateException.class);

        assertThat(assignments("APP-9031")).containsExactly("GAP_VERIFICATION_QUEUE READY");
        assertThat(jdbc.sql("SELECT app_status FROM applications").query(String.class).single()).isEqualTo("FUNDING");
    }

    @Test
    void finishedWorkReturnsOnlyWhenDataChanges() {
        stub("APP-9041", "FUNDING", "[\"GAP_STIP\",\"OTHER\"]", 0);
        ingestion.process("APP-9041");
        startWork("APP-9041", "US_EAST", "GAP_STIP");
        jdbc.sql("UPDATE queue_assignments SET assignment_status = 'COMPLETED', completed_at = clock_timestamp()")
                .update();
        stub("APP-9041", "FUNDING", "[\"OTHER\",\"GAP_STIP\"]", 0); // same tasks, other order

        ingestion.process("APP-9041");
        assertThat(assignments("APP-9041")).containsExactly("GAP_VERIFICATION_QUEUE COMPLETED");

        stub("APP-9041", "FUNDING", "[\"ID_VERIFICATION_STIP\"]", 0);
        ingestion.process("APP-9041");
        assertThat(assignments("APP-9041")).containsExactlyInAnyOrder(
                "GAP_VERIFICATION_QUEUE COMPLETED", "ID_VERIFICATION_QUEUE READY");
    }

    @Test
    void eventWaitingOnConcurrentPullKeepsQualifiedAgent() throws Exception {
        stub("APP-9051", "FUNDING", "[\"OUTBOUND_CALL_STIP\"]", 0);
        ingestion.process("APP-9051");
        CountDownLatch pulled = new CountDownLatch(1);
        CountDownLatch commit = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<?> pull = pool.submit(() -> transactions.executeWithoutResult(tx -> {
                startWork("APP-9051", "US_EAST", "OUTBOUND_CALL");
                pulled.countDown();
                awaitLatch(commit);
            }));
            awaitLatch(pulled);
            Future<?> event = pool.submit(() -> ingestion.process("APP-9051"));
            try {
                await().atMost(TIMEOUT).until(() -> jdbc.sql("""
                        SELECT count(*) FROM pg_stat_activity
                        WHERE datname = current_database() AND wait_event_type = 'Lock'""")
                        .query(Integer.class).single() > 0);
            } finally {
                commit.countDown();
            }
            pull.get();
            event.get();
        }
        assertThat(assignments("APP-9051")).containsExactly("OUTBOUND_CALL_QUEUE IN_PROGRESS");
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            assertThat(latch.await(30, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private void assertFraudOutcome(String id, String geography, String expected, String... skills) {
        stub(id, "FUNDING", "[\"GAP_STIP\"]", 0);
        ingestion.process(id);
        startWork(id, geography, skills);
        stub(id, "FRAUD_REVIEW", "[]", 0);
        publish(id);

        await().atMost(TIMEOUT).until(() -> jdbc.sql("SELECT app_status FROM applications WHERE application_id = ?")
                .param(id).query(String.class).single().equals("FRAUD_REVIEW"));
        assertThat(assignments(id)).containsExactly(expected);
    }

    private void stub(String id, String status, String openTasks, int delayMs) {
        String path = "/external-api/applications/" + id;
        register(path, "{\"applicationId\":\"%s\",\"appStatus\":\"%s\",\"state\":\"TX\"}".formatted(id, status), delayMs);
        register(path + "/tasks", "{\"openTasks\":%s,\"riskFlags\":[]}".formatted(openTasks), delayMs);
    }

    private void register(String path, String json, int delayMs) {
        stubs.add(wireMock.register(get(urlPathEqualTo(path)).willReturn(okJson(json).withFixedDelay(delayMs))));
    }

    private void startWork(String id, String geography, String... skills) {
        jdbc.sql("""
                WITH agent AS (
                    INSERT INTO agents (agent_code, full_name, geography, certified_skills)
                    VALUES (?, 'Test Agent', ?, ?) RETURNING id)
                UPDATE queue_assignments SET assignment_status = 'IN_PROGRESS', assigned_agent_id = agent.id
                FROM agent WHERE application_id = ?""").params("AGENT-" + id, geography, skills, id).update();
    }

    private void awaitAssignment(String id, String expected) {
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(assignments(id)).containsExactly(expected));
    }

    private List<String> assignments(String id) {
        return jdbc.sql("""
                SELECT q.name || ' ' || qa.assignment_status FROM queue_assignments qa
                JOIN queues q ON q.id = qa.queue_id WHERE qa.application_id = ?""")
                .param(id).query(String.class).list();
    }

    private void publish(String id) {
        send("{\"applicationId\":\"%s\"}".formatted(id));
    }

    /** Uses the plain AWS client, so messages carry no Spring-specific headers. */
    private void send(String body) {
        sqs.sendMessage(r -> r.queueUrl(url(queue)).messageBody(body)).join();
    }

    private List<String> drainDeadLetters() {
        String url = url(deadLetterQueue);
        List<Message> messages =
                sqs.receiveMessage(r -> r.queueUrl(url).maxNumberOfMessages(10)).join().messages();
        messages.forEach(m -> sqs.deleteMessage(r -> r.queueUrl(url).receiptHandle(m.receiptHandle())).join());
        return messages.stream().map(Message::body).toList();
    }

    private String url(String name) {
        return sqs.getQueueUrl(r -> r.queueName(name)).join().queueUrl();
    }
}
