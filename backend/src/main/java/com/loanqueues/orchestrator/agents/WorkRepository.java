package com.loanqueues.orchestrator.agents;

import com.loanqueues.orchestrator.routing.QueueRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class WorkRepository {

    private final JdbcClient jdbc;

    public WorkRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<WorkItem> findHeld(UUID agentId) {
        return jdbc.sql("""
                SELECT qa.id, qa.application_id, q.name AS queue_name, app.state, app.app_status, app.open_tasks,
                       app.loan_amount, qa.assigned_at
                FROM queue_assignments qa
                JOIN queues q ON q.id = qa.queue_id
                JOIN applications app ON app.application_id = qa.application_id
                WHERE qa.assigned_agent_id = ? AND qa.assignment_status = 'IN_PROGRESS'""")
                .param(agentId).query(WorkRepository::map).optional();
    }

    /**
     * Locks the best READY item the agent may work, skipping items locked by others. Items this agent last
     * released come after everything else (FR-13). Outbound-call work that fell back to an exception queue
     * still needs the OUTBOUND_CALL skill (FR-9).
     */
    public Optional<UUID> lockNextReady(UUID agentId) {
        return jdbc.sql("""
                SELECT qa.id
                FROM queue_assignments qa
                JOIN queues q ON q.id = qa.queue_id
                JOIN agent_queue_eligibility e ON e.queue_id = q.id
                JOIN agents a ON a.id = e.agent_id
                JOIN applications app ON app.application_id = qa.application_id
                WHERE a.id = ?
                  AND qa.assignment_status = 'READY'
                  AND %s
                  AND (q.queue_type <> 'EXCEPTION'
                       OR NOT 'OUTBOUND_CALL_STIP' = ANY (app.open_tasks)
                       OR 'OUTBOUND_CALL' = ANY (a.certified_skills))
                ORDER BY qa.last_released_by IS NOT DISTINCT FROM a.id, q.priority, qa.assigned_at, qa.id
                LIMIT 1
                FOR UPDATE OF qa SKIP LOCKED""".formatted(QueueRepository.IS_AVAILABLE))
                .param(agentId).query(UUID.class).optional();
    }

    public void start(UUID assignmentId, UUID agentId, String user) {
        jdbc.sql("""
                UPDATE queue_assignments
                SET assignment_status = 'IN_PROGRESS', assigned_agent_id = ?, updated_by = ?,
                    started_at = clock_timestamp(), updated_at = now(),
                    version = version + 1
                WHERE id = ?""").params(agentId, user, assignmentId).update();
    }

    public Optional<String> findApplicationId(UUID assignmentId) {
        return jdbc.sql("SELECT application_id FROM queue_assignments WHERE id = ?")
                .param(assignmentId).query(String.class).optional();
    }

    /** Locks the item if this agent still holds it. Call with the application lock held. */
    public Optional<HeldItem> lockHeld(UUID assignmentId, UUID agentId) {
        return jdbc.sql("""
                SELECT qa.queue_id,
                       app.facts_changed_at > COALESCE(qa.started_at, '-infinity') AS data_changed,
                       COALESCE(qa.rebalanced_at > app.facts_changed_at, FALSE) AS rebalanced
                FROM queue_assignments qa
                JOIN applications app ON app.application_id = qa.application_id
                WHERE qa.id = ? AND qa.assigned_agent_id = ? AND qa.assignment_status = 'IN_PROGRESS'
                FOR UPDATE OF qa""").params(assignmentId, agentId)
                .query((rs, rowNum) -> new HeldItem(
                        rs.getObject("queue_id", UUID.class), rs.getBoolean("data_changed"), rs.getBoolean("rebalanced")))
                .optional();
    }

    /** Keeps the agent on the row for history. */
    public void complete(UUID assignmentId, String user) {
        jdbc.sql("""
                UPDATE queue_assignments
                SET assignment_status = 'COMPLETED', completed_at = clock_timestamp(), updated_by = ?,
                    updated_at = now(), version = version + 1
                WHERE id = ?""").params(user, assignmentId).update();
    }

    /** Returns the item to READY. It keeps its waiting time and rebalance marks if the queue is unchanged. */
    public void release(UUID assignmentId, UUID queueId, UUID ruleId, String user) {
        jdbc.sql("""
                UPDATE queue_assignments
                SET assignment_status = 'READY', last_released_by = assigned_agent_id, assigned_agent_id = NULL,
                    started_at = NULL, matched_rule_id = ?,
                    assigned_at = CASE WHEN queue_id = ? THEN assigned_at ELSE now() END,
                    is_skill_relaxed = is_skill_relaxed AND queue_id = ?,
                    rebalanced_at = CASE WHEN queue_id = ? THEN rebalanced_at END,
                    queue_id = ?, updated_by = ?, updated_at = now(), version = version + 1
                WHERE id = ?""").params(ruleId, queueId, queueId, queueId, queueId, user, assignmentId).update();
    }

    private static WorkItem map(ResultSet rs, int rowNum) throws SQLException {
        return new WorkItem(
                rs.getObject("id", UUID.class),
                rs.getString("application_id"),
                rs.getString("queue_name"),
                rs.getString("state"),
                rs.getString("app_status"),
                List.of((String[]) rs.getArray("open_tasks").getArray()),
                rs.getBigDecimal("loan_amount"),
                rs.getObject("assigned_at", OffsetDateTime.class).toInstant());
    }
}
