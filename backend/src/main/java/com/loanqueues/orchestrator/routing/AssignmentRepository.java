package com.loanqueues.orchestrator.routing;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AssignmentRepository {

    private final JdbcClient jdbc;

    public AssignmentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Locks the row until the transaction ends, so agents and rebalancing cannot change it meanwhile. */
    public Optional<ActiveAssignment> lockActive(String applicationId) {
        return jdbc.sql("""
                SELECT qa.id, qa.queue_id, qa.matched_rule_id, qa.assignment_status = 'IN_PROGRESS' AS in_progress,
                       COALESCE(a.certified_skills, '{}') AS agent_skills, a.geography
                FROM queue_assignments qa
                LEFT JOIN agents a ON a.id = qa.assigned_agent_id
                WHERE qa.application_id = ? AND qa.assignment_status <> 'COMPLETED'
                FOR UPDATE OF qa""").param(applicationId).query(AssignmentRepository::map).optional();
    }

    public void create(String applicationId, UUID queueId, UUID ruleId) {
        jdbc.sql("INSERT INTO queue_assignments (application_id, queue_id, matched_rule_id) VALUES (?, ?, ?)")
                .params(applicationId, queueId, ruleId).update();
    }

    /** Puts the work in a queue as READY with no agent and a new waiting time. */
    public void moveToReady(UUID id, UUID queueId, UUID ruleId) {
        jdbc.sql("""
                UPDATE queue_assignments
                SET queue_id = ?, matched_rule_id = ?, assignment_status = 'READY', assigned_agent_id = NULL,
                    is_skill_relaxed = FALSE, assigned_at = now(), updated_at = now(), version = version + 1
                WHERE id = ?""").params(queueId, ruleId, id).update();
    }

    public void updateRule(UUID id, UUID ruleId) {
        jdbc.sql("""
                UPDATE queue_assignments SET matched_rule_id = ?, updated_at = now(), version = version + 1
                WHERE id = ?""").params(ruleId, id).update();
    }

    public void complete(UUID id) {
        jdbc.sql("""
                UPDATE queue_assignments
                SET assignment_status = 'COMPLETED', updated_at = now(), version = version + 1
                WHERE id = ?""").param(id).update();
    }

    private static ActiveAssignment map(ResultSet rs, int rowNum) throws SQLException {
        return new ActiveAssignment(
                rs.getObject("id", UUID.class),
                rs.getObject("queue_id", UUID.class),
                rs.getObject("matched_rule_id", UUID.class),
                rs.getBoolean("in_progress"),
                Set.of((String[]) rs.getArray("agent_skills").getArray()),
                rs.getString("geography"));
    }
}
