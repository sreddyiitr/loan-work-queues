package com.loanqueues.orchestrator.routing;

import static org.assertj.core.api.Assertions.assertThat;

import com.loanqueues.orchestrator.rules.ApplicationFacts;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

/** Routing and assignment against the real schema and default rules. Every test rolls back. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class RoutingIT {

    private static final String APP = "APP-ROUTING";

    @Autowired
    JdbcClient jdbc;

    @Autowired
    RoutingService routing;

    @Autowired
    AssignmentService assignments;

    @BeforeEach
    void createApplication() {
        jdbc.sql("""
                INSERT INTO applications (application_id, app_status, open_tasks, raw_payload, last_synced_at)
                VALUES (?, 'FUNDING', '{}', '{}', now())""").param(APP).update();
    }

    @Test
    void readyWorkMovesAndRestartsItsWaitingTime() {
        process("FUNDING", "GAP_STIP");
        backdate();
        process("FUNDING", "ID_VERIFICATION_STIP");

        assertThat(active()).containsEntry("queue", "ID_VERIFICATION_QUEUE").containsEntry("backdated", false);
    }

    @Test
    void sameQueueKeepsWaitingTimeAndRecordsNewRule() {
        process("IN_REVIEW", "PROOF_OF_INCOME");
        backdate();
        process("FUNDING", "INCOME_STIP");

        assertThat(active())
                .containsEntry("queue", "PROOF_OF_INCOME_QUEUE")
                .containsEntry("rule", "Funding: income")
                .containsEntry("backdated", true);
    }

    @Test
    void fundedCompletesReadyAndInProgressWork() {
        process("FUNDING", "GAP_STIP");
        process("FUNDED");
        assertThat(statuses()).containsExactly("COMPLETED");

        process("FUNDING", "GAP_STIP"); // reopened: history is kept
        startWork("GAP_STIP");
        process("FUNDED");
        assertThat(statuses()).containsExactly("COMPLETED", "COMPLETED");
    }

    @Test
    void fraudLeavesUncertifiedAgent() {
        process("FUNDING", "GAP_STIP");
        startWork("GAP_STIP");
        process("FRAUD_REVIEW");

        assertThat(active())
                .containsEntry("queue", "FRAUD_SPECIALIST_QUEUE")
                .containsEntry("status", "READY")
                .containsEntry("has_agent", false);
    }

    @Test
    void fraudStaysWithCertifiedAgent() {
        process("FUNDING", "GAP_STIP");
        startWork("GAP_STIP", "FRAUD_INVESTIGATION");
        process("FRAUD_REVIEW");

        assertThat(active()).containsEntry("status", "IN_PROGRESS").containsEntry("has_agent", true);
    }

    @Test
    void closedQueuesFallBackExceptRestrictedOnes() {
        jdbc.sql("UPDATE queues SET status = 'INACTIVE' WHERE name = 'GAP_VERIFICATION_QUEUE'").update();
        jdbc.sql("UPDATE queues SET effective_end_at = now() WHERE name = 'OUTBOUND_CALL_QUEUE'").update();

        process("FUNDING", "GAP_STIP");
        assertThat(active()).containsEntry("queue", "DEFAULT_EXCEPTION_QUEUE").containsEntry("rule", null);

        process("FUNDING", "OUTBOUND_CALL_STIP");
        assertThat(active()).containsEntry("queue", "OUTBOUND_CALL_QUEUE");
    }

    private void process(String status, String... tasks) {
        jdbc.sql("UPDATE applications SET facts_changed_at = clock_timestamp() WHERE application_id = ?")
                .param(APP).update();
        assignments.apply(APP, routing.route(new ApplicationFacts("TX", status, List.of(tasks), null, "US")));
    }

    private void startWork(String... skills) {
        jdbc.sql("""
                WITH agent AS (
                    INSERT INTO agents (agent_code, full_name, geography, certified_skills)
                    VALUES ('IT-AGENT', 'Test Agent', 'US_EAST', ?) RETURNING id)
                UPDATE queue_assignments SET assignment_status = 'IN_PROGRESS', assigned_agent_id = agent.id
                FROM agent WHERE application_id = ? AND assignment_status = 'READY'""")
                .params(skills, APP).update();
    }

    private void backdate() {
        jdbc.sql("UPDATE queue_assignments SET assigned_at = '2020-01-01Z' WHERE application_id = ?")
                .param(APP).update();
    }

    private Map<String, Object> active() {
        return jdbc.sql("""
                SELECT q.name AS queue, r.name AS rule, qa.assignment_status AS status,
                       qa.assigned_agent_id IS NOT NULL AS has_agent, qa.assigned_at < '2021-01-01Z' AS backdated
                FROM queue_assignments qa
                JOIN queues q ON q.id = qa.queue_id
                LEFT JOIN routing_rules r ON r.id = qa.matched_rule_id
                WHERE qa.application_id = ? AND qa.assignment_status <> 'COMPLETED'""")
                .param(APP).query().singleRow();
    }

    private List<String> statuses() {
        return jdbc.sql("SELECT assignment_status FROM queue_assignments WHERE application_id = ?")
                .param(APP).query(String.class).list();
    }
}
