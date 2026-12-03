package com.loanqueues.orchestrator.rebalance;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class MetricsRepository {

    public record QueueCounts(UUID queueId, String name, int priority, int maxDepthThreshold,
            int ready, int inProgress, int completed, int relaxed) {}

    private final JdbcClient jdbc;

    public MetricsRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<QueueCounts> counts() {
        return jdbc.sql("""
                SELECT q.id AS queue_id, q.name, q.priority, q.max_depth_threshold,
                       count(*) FILTER (WHERE qa.assignment_status = 'READY') AS ready,
                       count(*) FILTER (WHERE qa.assignment_status = 'IN_PROGRESS') AS in_progress,
                       count(*) FILTER (WHERE qa.assignment_status = 'COMPLETED') AS completed,
                       count(*) FILTER (WHERE qa.is_skill_relaxed AND qa.assignment_status <> 'COMPLETED') AS relaxed
                FROM queues q LEFT JOIN queue_assignments qa ON qa.queue_id = q.id
                GROUP BY q.id ORDER BY q.priority, q.name""").query(QueueCounts.class).list();
    }
}
