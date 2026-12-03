package com.loanqueues.orchestrator.queues;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Queue storage for the Admin API. Routing reads queues through its own repository. */
@Repository
public class QueueAdminRepository {

    private static final String SELECT = """
            SELECT *, CASE WHEN effective_end_at <= now() THEN 'EXPIRED' ELSE status END AS shown_status FROM queues
            """;

    private final JdbcClient jdbc;

    public QueueAdminRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<QueueView> findAll() {
        return jdbc.sql(SELECT + "ORDER BY priority, name").query(QueueAdminRepository::map).list();
    }

    public Optional<QueueView> find(UUID id) {
        return jdbc.sql(SELECT + "WHERE id = ?").param(id).query(QueueAdminRepository::map).optional();
    }

    public UUID insert(QueueRequest q, String user) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO queues (name, queue_type, priority, status, effective_start_at, effective_end_at,
                                    max_depth_threshold, allowed_agent_geographies, required_skills, is_relaxable,
                                    updated_by, created_by, id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(q.name(), q.queueType(), q.priority(), q.status(), utc(q.effectiveStartAt()),
                        utc(q.effectiveEndAt()), q.maxDepthThreshold(), array(q.allowedAgentGeographies()),
                        array(q.requiredSkills()), q.relaxable(), user, user, id)
                .update();
        return id;
    }

    public void update(UUID id, QueueRequest q, String user) {
        jdbc.sql("""
                UPDATE queues
                SET name = ?, queue_type = ?, priority = ?, status = ?, effective_start_at = ?, effective_end_at = ?,
                    max_depth_threshold = ?, allowed_agent_geographies = ?, required_skills = ?, is_relaxable = ?,
                    updated_by = ?, updated_at = now()
                WHERE id = ?""")
                .params(q.name(), q.queueType(), q.priority(), q.status(), utc(q.effectiveStartAt()),
                        utc(q.effectiveEndAt()), q.maxDepthThreshold(), array(q.allowedAgentGeographies()),
                        array(q.requiredSkills()), q.relaxable(), user, id)
                .update();
    }

    public void delete(UUID id) {
        jdbc.sql("DELETE FROM queues WHERE id = ? AND NOT is_system").param(id).update();
    }

    private static String[] array(List<String> values) {
        return values.toArray(String[]::new);
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static QueueView map(ResultSet rs, int rowNum) throws SQLException {
        return new QueueView(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getString("queue_type"),
                rs.getInt("priority"),
                rs.getString("shown_status"),
                instant(rs, "effective_start_at"),
                instant(rs, "effective_end_at"),
                rs.getInt("max_depth_threshold"),
                List.of((String[]) rs.getArray("allowed_agent_geographies").getArray()),
                List.of((String[]) rs.getArray("required_skills").getArray()),
                rs.getBoolean("is_relaxable"),
                rs.getBoolean("is_system"),
                rs.getString("updated_by"));
    }
}
