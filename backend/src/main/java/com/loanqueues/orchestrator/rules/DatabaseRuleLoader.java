package com.loanqueues.orchestrator.rules;

import jakarta.annotation.PostConstruct;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** In-memory copy of the active rules. Call {@link #refresh()} after a rule change commits. */
@Component
public class DatabaseRuleLoader {

    private final JdbcClient jdbc;
    private volatile List<RoutingRule> rules = List.of();

    public DatabaseRuleLoader(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<RoutingRule> activeRules() {
        return rules;
    }

    /** Synchronized so that a slower, older read cannot replace a newer one. */
    @PostConstruct
    public synchronized void refresh() {
        rules = List.copyOf(jdbc.sql("""
                SELECT id, name, evaluation_order, queue_id, effective_start_at, effective_end_at, krules_definition
                FROM routing_rules
                WHERE is_active AND deleted_at IS NULL
                ORDER BY evaluation_order""").query(DatabaseRuleLoader::map).list());
    }

    private static RoutingRule map(ResultSet rs, int rowNum) throws SQLException {
        return new RoutingRule(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getInt("evaluation_order"),
                rs.getObject("queue_id", UUID.class),
                instant(rs, "effective_start_at"),
                instant(rs, "effective_end_at"),
                PredicateParser.parse(rs.getString("krules_definition")));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
