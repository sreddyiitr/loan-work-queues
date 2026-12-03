package com.loanqueues.orchestrator.routing;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class QueueRepository {

    /** SQL condition on a queue with alias q: open for work right now. */
    public static final String IS_AVAILABLE = """
            (q.status = 'ACTIVE'
             AND (q.effective_start_at IS NULL OR q.effective_start_at <= now())
             AND (q.effective_end_at IS NULL OR q.effective_end_at > now()))""";

    private static final String SELECT = """
            SELECT q.id, q.name, q.required_skills, q.allowed_agent_geographies, %s AS available
            FROM queues q
            """.formatted(IS_AVAILABLE);

    private final JdbcClient jdbc;

    public QueueRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public WorkQueue get(UUID id) {
        return jdbc.sql(SELECT + "WHERE id = ?").param(id).query(QueueRepository::map).single();
    }

    public WorkQueue getByName(String name) {
        return jdbc.sql(SELECT + "WHERE name = ?").param(name).query(QueueRepository::map).single();
    }

    private static WorkQueue map(ResultSet rs, int rowNum) throws SQLException {
        return new WorkQueue(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                rs.getBoolean("available"),
                Set.of((String[]) rs.getArray("required_skills").getArray()),
                Set.of((String[]) rs.getArray("allowed_agent_geographies").getArray()));
    }
}
