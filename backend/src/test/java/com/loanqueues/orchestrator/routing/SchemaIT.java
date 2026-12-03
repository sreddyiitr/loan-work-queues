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

    private void assign(String status) {
        jdbc.sql("""
                INSERT INTO queue_assignments (application_id, queue_id, assignment_status)
                SELECT 'APP-SCHEMA', id, ? FROM queues WHERE name = 'FUNDING_CLEAN_QUEUE'""").param(status).update();
    }
}
