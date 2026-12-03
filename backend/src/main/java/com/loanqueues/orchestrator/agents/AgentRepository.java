package com.loanqueues.orchestrator.agents;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AgentRepository {

    private static final String SELECT =
            "SELECT id, agent_code, full_name, geography, certified_skills, is_active FROM agents ";

    private final JdbcClient jdbc;

    public AgentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Agent> findAll() {
        return jdbc.sql(SELECT + "ORDER BY agent_code").query(AgentRepository::map).list();
    }

    public Optional<Agent> find(UUID id) {
        return jdbc.sql(SELECT + "WHERE id = ?").param(id).query(AgentRepository::map).optional();
    }

    /** Active agents with the queue's skills and an allowed geography. */
    public List<Agent> findEligible(UUID queueId) {
        return jdbc.sql(SELECT + """
                WHERE id IN (SELECT agent_id FROM agent_queue_eligibility WHERE queue_id = ?)
                ORDER BY agent_code""").param(queueId).query(AgentRepository::map).list();
    }

    /** Makes simultaneous requests of one agent take turns. Does not block foreign key checks. */
    public Optional<Agent> lock(UUID id) {
        return jdbc.sql(SELECT + "WHERE id = ? FOR NO KEY UPDATE").param(id).query(AgentRepository::map).optional();
    }

    public void insertIfAbsent(String code, String fullName, String geography, List<String> skills) {
        jdbc.sql("""
                INSERT INTO agents (agent_code, full_name, geography, certified_skills) VALUES (?, ?, ?, ?)
                ON CONFLICT (agent_code) DO NOTHING""")
                .params(code, fullName, geography, skills.toArray(String[]::new)).update();
    }

    private static Agent map(ResultSet rs, int rowNum) throws SQLException {
        return new Agent(
                rs.getObject("id", UUID.class),
                rs.getString("agent_code"),
                rs.getString("full_name"),
                rs.getString("geography"),
                Set.of((String[]) rs.getArray("certified_skills").getArray()),
                rs.getBoolean("is_active"));
    }
}
