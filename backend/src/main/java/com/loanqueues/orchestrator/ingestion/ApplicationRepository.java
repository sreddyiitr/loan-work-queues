package com.loanqueues.orchestrator.ingestion;

import com.loanqueues.orchestrator.rules.ApplicationFacts;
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

    public void upsert(ExternalApplication application) {
        ApplicationFacts facts = application.facts();
        jdbc.sql("""
                INSERT INTO applications (application_id, state, app_status, open_tasks, loan_amount,
                                          customer_country, raw_payload, last_synced_at)
                VALUES (?, ?, ?, ?, ?, ?, ?::JSONB, now())
                ON CONFLICT (application_id) DO UPDATE SET
                    state = EXCLUDED.state, app_status = EXCLUDED.app_status, open_tasks = EXCLUDED.open_tasks,
                    loan_amount = EXCLUDED.loan_amount, customer_country = EXCLUDED.customer_country,
                    raw_payload = EXCLUDED.raw_payload, last_synced_at = now(), updated_at = now()""")
                .params(application.applicationId(), facts.state(), facts.appStatus(),
                        facts.openTasks().toArray(String[]::new), facts.loanAmount(), facts.customerCountry(),
                        application.rawPayload())
                .update();
    }
}
