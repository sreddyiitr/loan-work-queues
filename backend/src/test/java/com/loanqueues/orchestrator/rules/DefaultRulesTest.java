package com.loanqueues.orchestrator.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Checks the shipped rules, read from the migration itself, against the FR-6 table. */
class DefaultRulesTest {

    private static final Pattern ROW =
            Pattern.compile("\\((\\d+), '([^']+)', (?:TRUE|FALSE), (?:NULL|'(\\w+)'), '(\\{.*})'\\)");
    private static final Map<UUID, String> QUEUES = new HashMap<>();
    private static List<RoutingRule> rules;

    @BeforeAll
    static void readMigration() throws IOException {
        try (InputStream in =
                DefaultRulesTest.class.getResourceAsStream("/db/migration/V2__default_queues_and_rules.sql")) {
            rules = ROW.matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8)).results()
                    .map(m -> new RoutingRule(UUID.randomUUID(), m.group(2), Integer.parseInt(m.group(1)),
                            queueId(m.group(3)), null, null, PredicateParser.parse(m.group(4))))
                    .toList();
        }
    }

    @Test
    void findsAllRules() {
        assertThat(rules).hasSize(15);
    }

    @ParameterizedTest
    @CsvSource({
        "FUNDED,       TX, '',                              NONE",
        "FUNDED,       TX, FRAUD_ALERT,                     NONE",
        "FRAUD_REVIEW, TX, '',                              FRAUD_SPECIALIST_QUEUE",
        "FUNDING,      TX, GAP_STIP FRAUD_ALERT,            FRAUD_SPECIALIST_QUEUE",
        "UNFUNDED,     TX, FRAUD_ALERT,                     FRAUD_SPECIALIST_QUEUE",
        "UNFUNDED,     TX, '',                              UNFUNDED_DISPOSITION_QUEUE",
        "IN_REVIEW,    TX, PROOF_OF_INCOME,                 PROOF_OF_INCOME_QUEUE",
        "IN_REVIEW,    TX, PROOF_OF_RESIDENCE,              PROOF_OF_RESIDENCE_QUEUE",
        "IN_REVIEW,    TX, PROOF_OF_RESIDENCE PROOF_OF_INCOME, PROOF_OF_INCOME_QUEUE",
        "FUNDING,      TX, GAP_STIP,                        GAP_VERIFICATION_QUEUE",
        "FUNDING,      TX, INCOME_STIP,                     PROOF_OF_INCOME_QUEUE",
        "FUNDING,      TX, ID_VERIFICATION_STIP,            ID_VERIFICATION_QUEUE",
        "FUNDING,      TX, OUTBOUND_CALL_STIP,              OUTBOUND_CALL_QUEUE",
        "FUNDING,      TX, OUTBOUND_CALL_STIP GAP_STIP,     GAP_VERIFICATION_QUEUE",
        "FUNDING,      TX, '',                              FUNDING_CLEAN_QUEUE",
        "APPROVED,     TX, '',                              APPROVED_TX_QUEUE",
        "APPROVED,     CA, '',                              APPROVED_CA_QUEUE",
        "APPROVED,     NY, '',                              APPROVED_NY_QUEUE",
        "APPROVED,     FL, '',                              APPROVED_FL_QUEUE",
        "APPROVED,     OH, '',                              APPROVED_QUEUE",
        "IN_REVIEW,    TX, '',                              FALLBACK",
        "FUNDING,      TX, SOMETHING_NEW,                   FALLBACK",
    })
    void routesAsSpecified(String status, String state, String tasks, String expected) {
        List<String> openTasks = tasks.isEmpty() ? List.of() : List.of(tasks.split(" "));
        var match = RuleEngine.evaluate(
                rules, new ApplicationFacts(state, status, openTasks, null, "US"), Instant.now()).match();

        String actual = match.map(r -> r.queueId() == null ? "NONE" : QUEUES.get(r.queueId())).orElse("FALLBACK");
        assertThat(actual).isEqualTo(expected);
    }

    private static UUID queueId(String name) {
        if (name == null) {
            return null;
        }
        UUID id = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
        QUEUES.put(id, name);
        return id;
    }
}
