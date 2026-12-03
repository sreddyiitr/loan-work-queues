package com.loanqueues.orchestrator.routing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.loanqueues.orchestrator.rules.PredicateParser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class SchemaIT {

    @Autowired
    JdbcClient jdbc;

    @Test
    void defaultQueuesAndRulesAreLoaded() {
        assertThat(jdbc.sql("SELECT count(*) FROM queues WHERE created_by = 'system'").query(Integer.class).single())
                .isEqualTo(15);
        assertThat(jdbc.sql("SELECT name FROM routing_rules WHERE queue_id IS NULL").query(String.class).list())
                .containsExactly("Funded is terminal");
        assertThat(jdbc.sql("SELECT krules_definition::TEXT FROM routing_rules WHERE created_by = 'system'")
                        .query(String.class).list())
                .hasSize(15)
                .allSatisfy(PredicateParser::parse);
    }

    @Test
    void onlyOneActiveAssignmentPerApplication() {
        jdbc.sql("""
                INSERT INTO applications (application_id, app_status, open_tasks, raw_payload, last_synced_at)
                VALUES ('APP-SCHEMA', 'FUNDING', '{}', '{}', now())""").update();
        assign("COMPLETED");
        assign("COMPLETED");
        assign("READY");

        assertThatThrownBy(() -> assign("READY")).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void agentHoldsAtMostOneItem() {
        jdbc.sql("""
                INSERT INTO applications (application_id, app_status, open_tasks, raw_payload, last_synced_at)
                VALUES ('APP-A', 'FUNDING', '{}', '{}', now()), ('APP-B', 'FUNDING', '{}', '{}', now())""").update();
        jdbc.sql("INSERT INTO agents (agent_code, full_name, geography) VALUES ('IT-ONE', 'Test', 'US_EAST')").update();
        String hold = """
                INSERT INTO queue_assignments (application_id, queue_id, assignment_status, assigned_agent_id)
                SELECT ?, q.id, 'IN_PROGRESS', a.id FROM queues q, agents a
                WHERE q.name = 'FUNDING_CLEAN_QUEUE' AND a.agent_code = 'IT-ONE'""";
        jdbc.sql(hold).param("APP-A").update();

        assertThatThrownBy(() -> jdbc.sql(hold).param("APP-B").update()).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void eligibilityNeedsActiveAgentSkillAndGeography() {
        jdbc.sql("""
                INSERT INTO agents (agent_code, full_name, geography, certified_skills, is_active) VALUES
                ('IT-OK', 'Test', 'US_EAST', '{FRAUD_INVESTIGATION,GAP_STIP}', TRUE),
                ('IT-SKILL', 'Test', 'US_EAST', '{GAP_STIP}', TRUE),
                ('IT-PLACE', 'Test', 'APAC_OPS', '{FRAUD_INVESTIGATION}', TRUE),
                ('IT-INACTIVE', 'Test', 'US_EAST', '{FRAUD_INVESTIGATION}', FALSE)""").update();

        assertThat(jdbc.sql("""
                SELECT a.agent_code FROM agent_queue_eligibility e
                JOIN agents a ON a.id = e.agent_id JOIN queues q ON q.id = e.queue_id
                WHERE q.name = 'FRAUD_SPECIALIST_QUEUE' AND a.agent_code LIKE 'IT-%'""").query(String.class).list())
                .containsExactly("IT-OK");
    }

    private void assign(String status) {
        jdbc.sql("""
                INSERT INTO queue_assignments (application_id, queue_id, assignment_status, completed_at)
                SELECT 'APP-SCHEMA', id, ?, CASE WHEN ? = 'COMPLETED' THEN now() END
                FROM queues WHERE name = 'FUNDING_CLEAN_QUEUE'""").params(status, status).update();
    }
}
