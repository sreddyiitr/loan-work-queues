package com.loanqueues.orchestrator.seed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import software.amazon.awssdk.services.sqs.SqsAsyncClient;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;

/** The "local" profile turns the seeder on; "test" comes last so its database and queues win. */
@SpringBootTest
@ActiveProfiles({"local", "test"})
class SeedIT {

    private static final Duration TIMEOUT = Duration.ofSeconds(60);

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    SqsAsyncClient sqs;

    @Value("${ingestion.queue}")
    String queue;

    @AfterEach
    void cleanUp() {
        // A late redelivery must not write into the next test's data
        awaitEmptyQueue();
        jdbc.sql("DELETE FROM queue_assignments").update();
        jdbc.sql("DELETE FROM applications").update();
        jdbc.sql("DELETE FROM agents").update();
    }

    @Test
    void startupSeedFillsQueuesAndSeedingAgainChangesNothing() throws Exception {
        awaitAllSyncedAfter(OffsetDateTime.parse("2020-01-01T00:00:00Z"));
        assertThat(activeByQueue()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "PROOF_OF_INCOME_QUEUE", 60L,
                "PROOF_OF_RESIDENCE_QUEUE", 35L,
                "FUNDING_CLEAN_QUEUE", 30L,
                "APPROVED", 30L,
                "GAP_VERIFICATION_QUEUE", 25L,
                "ID_VERIFICATION_QUEUE", 20L,
                "OUTBOUND_CALL_QUEUE", 20L,
                "FRAUD_SPECIALIST_QUEUE", 15L,
                "UNFUNDED_DISPOSITION_QUEUE", 10L));
        List<String> before = assignments();
        assertThat(before).hasSize(245);
        assertThat(jdbc.sql("SELECT count(*) FROM agents").query(Integer.class).single()).isEqualTo(25);
        OffsetDateTime secondSeed = jdbc.sql("SELECT clock_timestamp()").query(OffsetDateTime.class).single();

        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
        mvc.perform(post("/api/v1/admin/seed-test-data")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/seed-test-data").header("X-Role", "SUPERVISOR"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.published").value(260));

        awaitAllSyncedAfter(secondSeed);
        assertThat(assignments()).isEqualTo(before);
    }

    private void awaitAllSyncedAfter(OffsetDateTime time) {
        await().atMost(TIMEOUT).untilAsserted(() -> assertThat(
                jdbc.sql("SELECT count(*) FROM applications WHERE last_synced_at > ?").param(time)
                        .query(Integer.class).single()).isEqualTo(260));
    }

    private void awaitEmptyQueue() {
        String url = sqs.getQueueUrl(r -> r.queueName(queue)).join().queueUrl();
        await().atMost(TIMEOUT).until(() -> sqs.getQueueAttributes(r -> r.queueUrl(url).attributeNames(
                        QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES,
                        QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES_NOT_VISIBLE))
                .join().attributes().values().stream().allMatch("0"::equals));
    }

    /** Combines APPROVED_QUEUE and its state queues. */
    private Map<String, Long> activeByQueue() {
        return jdbc.sql("""
                SELECT CASE WHEN q.name LIKE 'APPROVED%' THEN 'APPROVED' ELSE q.name END
                FROM queue_assignments qa JOIN queues q ON q.id = qa.queue_id
                WHERE qa.assignment_status = 'READY'""").query(String.class).list().stream()
                .collect(Collectors.groupingBy(name -> name, Collectors.counting()));
    }

    private List<String> assignments() {
        return jdbc.sql("SELECT qa::TEXT FROM queue_assignments qa ORDER BY application_id").query(String.class).list();
    }
}
