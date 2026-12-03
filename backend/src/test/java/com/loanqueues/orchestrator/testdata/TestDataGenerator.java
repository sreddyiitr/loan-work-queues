package com.loanqueues.orchestrator.testdata;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import tools.jackson.databind.json.JsonMapper;

/** Deterministic, synthetic loan applications served by WireMock. Uses no randomness or clock. */
public final class TestDataGenerator {

    public record App(String id, String state, String status, List<String> openTasks, List<String> riskFlags) {}

    private record Scenario(int count, String status, List<String> openTasks, List<String> riskFlags) {
        Scenario(int count, String status, String... openTasks) {
            this(count, status, List.of(openTasks), List.of());
        }
    }

    private static final List<String> STATES =
            List.of("TX", "CA", "NY", "FL", "IL", "OH", "GA", "PA", "NC", "AZ", "WA", "VA");

    private static final List<Scenario> SEEDED = List.of(
            new Scenario(30, "APPROVED"),
            new Scenario(35, "IN_REVIEW", "PROOF_OF_INCOME"),
            new Scenario(35, "IN_REVIEW", "PROOF_OF_RESIDENCE"),
            new Scenario(30, "FUNDING"),
            new Scenario(25, "FUNDING", "GAP_STIP"),
            new Scenario(25, "FUNDING", "INCOME_STIP"),
            new Scenario(20, "FUNDING", "ID_VERIFICATION_STIP"),
            new Scenario(20, "FUNDING", "OUTBOUND_CALL_STIP"),
            new Scenario(15, "FRAUD_REVIEW", List.of(), List.of("IDENTITY_MISMATCH")),
            new Scenario(15, "FUNDED"),
            new Scenario(10, "UNFUNDED"));

    /** Edge cases for tests only; the seeder does not publish them. */
    private static final List<Scenario> EDGE_CASES = List.of(
            new Scenario(1, "IN_REVIEW"),
            new Scenario(1, "FUNDING", "UNRECOGNISED_STIP"),
            new Scenario(1, "FUNDING", "OUTBOUND_CALL_STIP", "GAP_STIP"),
            new Scenario(1, "IN_REVIEW", "PROOF_OF_RESIDENCE", "PROOF_OF_INCOME"),
            new Scenario(1, "FUNDING", "GAP_STIP", "FRAUD_ALERT"),
            new Scenario(1, "UNFUNDED", "FRAUD_ALERT"));

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private TestDataGenerator() {}

    /** APP-1001 to APP-1260. */
    public static List<App> seededApps() {
        return apps(1001, SEEDED);
    }

    /** APP-2001 onwards. */
    public static List<App> edgeCaseApps() {
        return apps(2001, EDGE_CASES);
    }

    /** WireMock mapping file with one stub per line, so diffs stay readable. */
    public static String mappingFile(List<App> apps) {
        return apps.stream()
                .flatMap(app -> List.of(detailsStub(app), tasksStub(app)).stream())
                .collect(Collectors.joining(",\n", "{\"mappings\":[\n", "\n]}\n"));
    }

    private static List<App> apps(int firstNumber, List<Scenario> scenarios) {
        List<App> apps = new ArrayList<>();
        for (Scenario s : scenarios) {
            for (int i = 0; i < s.count(); i++) {
                int index = apps.size();
                apps.add(new App("APP-" + (firstNumber + index), STATES.get(index % STATES.size()),
                        s.status(), s.openTasks(), s.riskFlags()));
            }
        }
        return apps;
    }

    private static String detailsStub(App app) {
        int number = Integer.parseInt(app.id().substring(4));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("applicationId", app.id());
        body.put("state", app.state());
        body.put("appStatus", app.status());
        body.put("loanAmount", 12000 + number * 137 % 48000);
        body.put("customerCountry", number % 10 == 0 ? "CA" : "US");
        body.put("applicantName", "Test Applicant " + number);
        body.put("dealerState", app.state());
        return stub("/external-api/applications/" + app.id(), body);
    }

    private static String tasksStub(App app) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("openTasks", app.openTasks());
        body.put("riskFlags", app.riskFlags());
        return stub("/external-api/applications/" + app.id() + "/tasks", body);
    }

    private static String stub(String path, Map<String, Object> body) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("method", "GET");
        request.put("urlPath", path);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", 200);
        response.put("headers", Map.of("Content-Type", "application/json"));
        response.put("jsonBody", body);
        Map<String, Object> stub = new LinkedHashMap<>();
        stub.put("request", request);
        stub.put("response", response);
        return MAPPER.writeValueAsString(stub);
    }
}
