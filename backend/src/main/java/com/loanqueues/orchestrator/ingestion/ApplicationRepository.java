package com.loanqueues.orchestrator.ingestion;

import com.loanqueues.orchestrator.rules.ApplicationFacts;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ApplicationRepository {

    private final JdbcClient jdbc;

    public ApplicationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Waits for any other transaction handling this application; released at commit or rollback. */
    public void lock(String applicationId) {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))").param(applicationId).query(rs -> {});
    }

    public ApplicationFacts findFacts(String applicationId) {
        return jdbc.sql("""
                SELECT state, app_status, open_tasks, loan_amount, customer_country FROM applications
                WHERE application_id = ?""").param(applicationId)
                .query((rs, rowNum) -> new ApplicationFacts(
                        rs.getString("state"),
                        rs.getString("app_status"),
                        List.of((String[]) rs.getArray("open_tasks").getArray()),
                        rs.getBigDecimal("loan_amount"),
                        rs.getString("customer_country")))
                .single();
    }

    /** facts_changed_at moves only when routing data differs; the order of open tasks does not matter. */
    public void upsert(ExternalApplication application) {
        ApplicationFacts facts = application.facts();
        jdbc.sql("""
                INSERT INTO applications (application_id, state, app_status, open_tasks, loan_amount,
                                          customer_country, raw_payload, last_synced_at)
                VALUES (?, ?, ?, ?, ?, ?, ?::JSONB, now())
                ON CONFLICT (application_id) DO UPDATE SET
                    facts_changed_at = CASE
                        WHEN (applications.state, applications.app_status, applications.loan_amount,
                              applications.customer_country)
                             IS NOT DISTINCT FROM
                             (EXCLUDED.state, EXCLUDED.app_status, EXCLUDED.loan_amount, EXCLUDED.customer_country)
                             AND applications.open_tasks @> EXCLUDED.open_tasks
                             AND applications.open_tasks <@ EXCLUDED.open_tasks
                        THEN applications.facts_changed_at ELSE clock_timestamp() END,
                    state = EXCLUDED.state, app_status = EXCLUDED.app_status, open_tasks = EXCLUDED.open_tasks,
                    loan_amount = EXCLUDED.loan_amount, customer_country = EXCLUDED.customer_country,
                    raw_payload = EXCLUDED.raw_payload, last_synced_at = now(), updated_at = now()""")
                .params(application.applicationId(), facts.state(), facts.appStatus(),
                        facts.openTasks().toArray(String[]::new), facts.loanAmount(), facts.customerCountry(),
                        application.rawPayload())
                .update();
    }
}
