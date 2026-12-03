package com.loanqueues.orchestrator.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.loanqueues.orchestrator.rules.ApplicationFacts;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

class ExternalApplicationTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Test
    void readsAllFacts() {
        ExternalApplication app = from("""
                {"applicationId":"A1","appStatus":"FUNDING","state":"TX","loanAmount":100.5,"customerCountry":"US"}""",
                "{\"openTasks\":[\"GAP_STIP\"],\"riskFlags\":[\"X\"]}");

        assertThat(app.facts()).isEqualTo(
                new ApplicationFacts("TX", "FUNDING", List.of("GAP_STIP"), new BigDecimal("100.5"), "US"));
        assertThat(app.rawPayload()).contains("riskFlags");
    }

    @Test
    void optionalFactsMayBeMissing() {
        ExternalApplication app =
                from("{\"applicationId\":\"A1\",\"appStatus\":\"FUNDING\",\"state\":null}", "{\"openTasks\":[]}");

        assertThat(app.facts()).isEqualTo(new ApplicationFacts(null, "FUNDING", List.of(), null, null));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "{\"applicationId\":\"A2\",\"appStatus\":\"FUNDING\"} | {\"openTasks\":[]}",
        "{\"applicationId\":\"A1\"}                           | {\"openTasks\":[]}",
        "{\"applicationId\":\"A1\",\"appStatus\":\"FUNDING\"} | {}",
        "{\"applicationId\":\"A1\",\"appStatus\":\"FUNDING\"} | {\"openTasks\":null}",
        "{\"applicationId\":\"A1\",\"appStatus\":\"FUNDING\"} | {\"openTasks\":[1]}",
    })
    void rejectsDataThatCouldMisroute(String details, String tasks) {
        assertThatThrownBy(() -> from(details, tasks)).isInstanceOf(RuntimeException.class);
    }

    private static ExternalApplication from(String details, String tasks) {
        return ExternalApplication.from("A1", MAPPER.readTree(details), MAPPER.readTree(tasks));
    }
}
