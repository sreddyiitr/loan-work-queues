package com.loanqueues.orchestrator.rebalance;

import com.loanqueues.orchestrator.routing.QueueRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class RebalanceRepository {

    /** Any fixed number; only rebalancing uses it. */
    private static final long LOCK_KEY = 3003;

    private final JdbcClient jdbc;

    public RebalanceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Waits for any other rebalance to finish. Released when the transaction ends (FR-5). */
    public void lockRun() {
        jdbc.sql("SELECT pg_advisory_xact_lock(?)").param(LOCK_KEY).query((rs, rowNum) -> true).single();
    }

    /** Locked against changes until the transaction ends, so that checked guardrails stay true. */
    public List<RebalanceQueue> lockQueues(Collection<UUID> ids) {
        return jdbc.sql("""
                SELECT q.*, %s AS available FROM queues q WHERE q.id IN (:ids) ORDER BY q.id FOR SHARE"""
                .formatted(QueueRepository.IS_AVAILABLE))
                .param("ids", ids).query(RebalanceRepository::mapQueue).list();
    }

    /** READY items per queue. Empty queues are left out. */
    public Map<UUID, Integer> depths(Collection<UUID> ids) {
        Map<UUID, Integer> depths = new HashMap<>();
        jdbc.sql("""
                SELECT queue_id, count(*) AS depth FROM queue_assignments
                WHERE assignment_status = 'READY' AND queue_id IN (:ids) GROUP BY queue_id""")
                .param("ids", ids)
                .query(rs -> {
                    depths.put(rs.getObject("queue_id", UUID.class), rs.getInt("depth"));
                });
        return depths;
    }

    /**
     * Moves up to {@code count} READY items, newest first, skipping items locked by others. They keep their
     * waiting time, and stay flagged if they were relaxed before. Outbound-call work leaves an exception queue
     * only for a queue that still protects it (FR-14). Applications an event is updating are skipped too: otherwise
     * the move would look newer than the data change, and the item would wrongly stay put (FR-15).
     *
     * @param state only applications from this US state; null for all
     * @return how many items really moved
     */
    public int move(UUID sourceId, UUID targetId, int count, String state, boolean relax, String user) {
        return jdbc.sql("""
                WITH picked AS MATERIALIZED (
                    SELECT qa.id
                    FROM queue_assignments qa
                    JOIN applications app ON app.application_id = qa.application_id
                    JOIN queues s ON s.id = qa.queue_id
                    JOIN queues t ON t.id = :target
                    WHERE qa.queue_id = :source
                      AND qa.assignment_status = 'READY'
                      AND (CAST(:state AS VARCHAR) IS NULL OR app.state = :state)
                      AND (s.queue_type <> 'EXCEPTION'
                           OR NOT 'OUTBOUND_CALL_STIP' = ANY (app.open_tasks)
                           OR t.queue_type = 'EXCEPTION'
                           OR 'OUTBOUND_CALL' = ANY (t.required_skills))
                    ORDER BY qa.assigned_at DESC, qa.id
                    LIMIT :count
                    FOR UPDATE OF qa SKIP LOCKED
                    FOR SHARE OF app SKIP LOCKED)
                UPDATE queue_assignments qa
                SET queue_id = :target, is_skill_relaxed = qa.is_skill_relaxed OR :relax,
                    rebalanced_at = clock_timestamp(), updated_by = :user, updated_at = now(),
                    version = qa.version + 1
                FROM picked WHERE qa.id = picked.id""")
                .param("source", sourceId).param("target", targetId).param("count", count)
                .param("state", state).param("relax", relax).param("user", user)
                .update();
    }

    public void log(UUID runId, UUID sourceId, UUID targetId, Strategy strategy, int moved, String user, String notes) {
        jdbc.sql("""
                INSERT INTO rebalance_audit_logs (run_id, source_queue_id, target_queue_id, strategy, moved_count,
                                                  triggered_by, created_by, notes, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, clock_timestamp())""")
                .params(runId, sourceId, targetId, strategy.name(), moved, user, user, notes).update();
    }

    public List<RebalanceLogEntry> latestLogs() {
        return jdbc.sql("""
                SELECT l.*, s.name AS source_name, t.name AS target_name
                FROM rebalance_audit_logs l
                LEFT JOIN queues s ON s.id = l.source_queue_id
                LEFT JOIN queues t ON t.id = l.target_queue_id
                ORDER BY l.created_at DESC, l.id LIMIT 100""").query(RebalanceRepository::mapLog).list();
    }

    private static RebalanceQueue mapQueue(ResultSet rs, int rowNum) throws SQLException {
        return new RebalanceQueue(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("queue_type"),
                rs.getBoolean("available"),
                rs.getInt("max_depth_threshold"),
                Set.of((String[]) rs.getArray("required_skills").getArray()),
                Set.of((String[]) rs.getArray("allowed_agent_geographies").getArray()),
                rs.getBoolean("is_relaxable"));
    }

    private static RebalanceLogEntry mapLog(ResultSet rs, int rowNum) throws SQLException {
        return new RebalanceLogEntry(
                rs.getObject("id", UUID.class),
                rs.getObject("run_id", UUID.class),
                rs.getString("strategy"),
                rs.getString("source_name"),
                rs.getString("target_name"),
                rs.getInt("moved_count"),
                rs.getString("triggered_by"),
                rs.getString("notes"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }
}
