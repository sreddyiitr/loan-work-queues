package com.loanqueues.orchestrator.rebalance;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PolicyRepository {

    private final JdbcClient jdbc;

    public PolicyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Locked against changes until the transaction ends. */
    public Optional<RelaxationPolicy> lockActive(UUID sourceQueueId) {
        return jdbc.sql("SELECT * FROM skill_relaxation_policies WHERE source_queue_id = ? AND is_active FOR SHARE")
                .param(sourceQueueId).query(PolicyRepository::map).optional();
    }

    public List<RelaxationPolicy> findAll() {
        return jdbc.sql("SELECT * FROM skill_relaxation_policies ORDER BY created_at, id")
                .query(PolicyRepository::map).list();
    }

    public void insert(RelaxationPolicy p, String user) {
        jdbc.sql("""
                INSERT INTO skill_relaxation_policies
                    (source_queue_id, target_fallback_queue_id, allowed_geographies, trigger_depth_threshold,
                     is_active, created_by, updated_by, id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(p.sourceQueueId(), p.fallbackQueueId(), p.allowedGeographies().toArray(String[]::new),
                        p.triggerDepthThreshold(), p.active(), user, user, p.id())
                .update();
    }

    /** Returns 0 if there is no such policy. */
    public int update(RelaxationPolicy p, String user) {
        return jdbc.sql("""
                UPDATE skill_relaxation_policies
                SET source_queue_id = ?, target_fallback_queue_id = ?, allowed_geographies = ?,
                    trigger_depth_threshold = ?, is_active = ?, updated_by = ?, updated_at = now()
                WHERE id = ?""")
                .params(p.sourceQueueId(), p.fallbackQueueId(), p.allowedGeographies().toArray(String[]::new),
                        p.triggerDepthThreshold(), p.active(), user, p.id())
                .update();
    }

    private static RelaxationPolicy map(ResultSet rs, int rowNum) throws SQLException {
        return new RelaxationPolicy(
                rs.getObject("id", UUID.class),
                rs.getObject("source_queue_id", UUID.class),
                rs.getObject("target_fallback_queue_id", UUID.class),
                Set.of((String[]) rs.getArray("allowed_geographies").getArray()),
                rs.getInt("trigger_depth_threshold"),
                rs.getBoolean("is_active"));
    }
}
