package com.loanqueues.orchestrator.testdata;

import static org.assertj.core.api.Assertions.assertThat;

import com.loanqueues.orchestrator.testdata.TestDataGenerator.App;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Keeps committed WireMock files equal to the generator's output. `make generate-data` rewrites them. */
class TestDataTest {

    private static final Path MAPPINGS = Path.of("../wiremock/mappings");

    @Test
    void committedMappingsMatchGenerator() throws IOException {
        verify("seeded-applications.json", TestDataGenerator.seededApps());
        verify("edge-case-applications.json", TestDataGenerator.edgeCaseApps());
    }

    @Test
    void seededAppsMatchSpecCounts() {
        List<App> apps = TestDataGenerator.seededApps();

        assertThat(apps).hasSize(260);
        assertThat(apps.getFirst().id()).isEqualTo("APP-1001");
        assertThat(apps.getLast().id()).isEqualTo("APP-1260");
        assertThat(apps).extracting(App::state).containsOnly(
                "TX", "CA", "NY", "FL", "IL", "OH", "GA", "PA", "NC", "AZ", "WA", "VA");
        Map<String, Long> counts = apps.stream().collect(
                Collectors.groupingBy(a -> a.status() + a.openTasks(), Collectors.counting()));
        assertThat(counts).containsExactlyInAnyOrderEntriesOf(Map.ofEntries(
                Map.entry("APPROVED[]", 30L),
                Map.entry("IN_REVIEW[PROOF_OF_INCOME]", 35L),
                Map.entry("IN_REVIEW[PROOF_OF_RESIDENCE]", 35L),
                Map.entry("FUNDING[]", 30L),
                Map.entry("FUNDING[GAP_STIP]", 25L),
                Map.entry("FUNDING[INCOME_STIP]", 25L),
                Map.entry("FUNDING[ID_VERIFICATION_STIP]", 20L),
                Map.entry("FUNDING[OUTBOUND_CALL_STIP]", 20L),
                Map.entry("FRAUD_REVIEW[]", 15L),
                Map.entry("FUNDED[]", 15L),
                Map.entry("UNFUNDED[]", 10L)));
    }

    private static void verify(String fileName, List<App> apps) throws IOException {
        Path file = MAPPINGS.resolve(fileName);
        String expected = TestDataGenerator.mappingFile(apps);
        if (Boolean.getBoolean("generate-data")) {
            Files.writeString(file, expected);
        }
        assertThat(Files.readString(file)).isEqualTo(expected);
    }
}
