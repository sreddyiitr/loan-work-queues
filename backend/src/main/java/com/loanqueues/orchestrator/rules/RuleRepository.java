package com.loanqueues.orchestrator.rules;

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
import tools.jackson.databind.json.JsonMapper;

/** Rule storage for the Admin API. Deleted rules stay in the table for history but are never returned. */
@Repository
public class RuleRepository {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final String SELECT = """
            SELECT r.*, q.name AS queue_name FROM routing_rules r LEFT JOIN queues q ON q.id = r.queue_id
            WHERE r.deleted_at IS NULL
            """;

    private final JdbcClient jdbc;

    public RuleRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<RuleView> findAll() {
        return jdbc.sql(SELECT + "ORDER BY r.evaluation_order, r.created_at").query(RuleRepository::map).list();
    }

    /** The rules that routing evaluates, whatever their effective dates. */
    public List<RoutingRule> findActive() {
        return jdbc.sql("""
                SELECT id, name, evaluation_order, queue_id, effective_start_at, effective_end_at, krules_definition
                FROM routing_rules
                WHERE is_active AND deleted_at IS NULL
                ORDER BY evaluation_order""").query(RuleRepository::mapRoutingRule).list();
    }

    public Optional<RuleView> find(UUID id) {
        return jdbc.sql(SELECT + "AND r.id = ?").param(id).query(RuleRepository::map).optional();
    }

    public int highestProtectedOrder() {
        return jdbc.sql("SELECT COALESCE(max(evaluation_order), 0) FROM routing_rules WHERE is_protected")
                .query(Integer.class).single();
    }

    public boolean queueExists(UUID queueId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM queues WHERE id = ?)").param(queueId)
                .query(Boolean.class).single();
    }

    public UUID insert(RuleRequest rule, String user) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO routing_rules (name, evaluation_order, queue_id, is_active, effective_start_at,
                                           effective_end_at, krules_definition, created_by, updated_by, id)
                VALUES (?, ?, ?, ?, ?, ?, ?::JSONB, ?, ?, ?)""")
                .params(rule.name(), rule.evaluationOrder(), rule.queueId(), rule.active(),
                        utc(rule.effectiveStartAt()), utc(rule.effectiveEndAt()), rule.definition().toString(),
                        user, user, id)
                .update();
        return id;
    }

    public void update(UUID id, RuleRequest rule, String user) {
        jdbc.sql("""
                UPDATE routing_rules
                SET name = ?, evaluation_order = ?, queue_id = ?, is_active = ?, effective_start_at = ?,
                    effective_end_at = ?, krules_definition = ?::JSONB, updated_by = ?,
                    updated_at = now()
                WHERE id = ? AND NOT is_locked AND deleted_at IS NULL""")
                .params(rule.name(), rule.evaluationOrder(), rule.queueId(), rule.active(),
                        utc(rule.effectiveStartAt()), utc(rule.effectiveEndAt()), rule.definition().toString(),
                        user, id)
                .update();
    }

    public void softDelete(UUID id, String user) {
        jdbc.sql("""
                UPDATE routing_rules SET is_active = FALSE, deleted_at = now(), updated_by = ?, updated_at = now()
                WHERE id = ? AND NOT is_locked AND deleted_at IS NULL""").params(user, id).update();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static RoutingRule mapRoutingRule(ResultSet rs, int rowNum) throws SQLException {
        return new RoutingRule(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getInt("evaluation_order"),
                rs.getObject("queue_id", UUID.class),
                instant(rs, "effective_start_at"),
                instant(rs, "effective_end_at"),
                PredicateParser.parse(rs.getString("krules_definition")));
    }

    private static RuleView map(ResultSet rs, int rowNum) throws SQLException {
        return new RuleView(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getInt("evaluation_order"),
                rs.getObject("queue_id", UUID.class),
                rs.getString("queue_name"),
                rs.getBoolean("is_active"),
                rs.getBoolean("is_protected"),
                rs.getBoolean("is_locked"),
                instant(rs, "effective_start_at"),
                instant(rs, "effective_end_at"),
                rs.getString("updated_by"),
                MAPPER.readTree(rs.getString("krules_definition")));
    }
}
