package com.loanqueues.orchestrator.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.loanqueues.orchestrator.ingestion.IngestionService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Rules API and simulation over HTTP, with the real database and WireMock. */
@SpringBootTest
@ActiveProfiles("test")
class RuleApiIT {

    /** IN_REVIEW with no open tasks: matches no default rule. */
    private static final String UNMATCHED_APP = "APP-2001";
    private static final String RULES = "/api/v1/rules";
    private static final String IN_REVIEW = "{\"field\":\"appStatus\",\"op\":\"EQ\",\"value\":\"IN_REVIEW\"}";
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    IngestionService ingestion;

    @Autowired
    DatabaseRuleLoader loader;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        cleanUp();
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM queue_assignments").update();
        jdbc.sql("DELETE FROM applications").update();
        jdbc.sql("DELETE FROM routing_rules WHERE created_by <> 'system'").update();
        loader.refresh();
    }

    @Test
    void ruleChangesApplyToTheNextEvent() throws Exception {
        assertThat(processAndGetQueue()).isEqualTo("DEFAULT_EXCEPTION_QUEUE");

        JsonNode created = json(supervisor(HttpMethod.POST, RULES, rule(500, "GENERAL_STIPULATIONS_QUEUE", true)), 201);
        String url = RULES + "/" + created.get("id").stringValue();
        assertThat(processAndGetQueue()).isEqualTo("GENERAL_STIPULATIONS_QUEUE");
        assertThat(jdbc.sql("SELECT created_by FROM routing_rules WHERE evaluation_order = 500")
                .query(String.class).single()).isEqualTo("sam");

        JsonNode updated = json(supervisor(HttpMethod.PUT, url, rule(500, "APPROVED_QUEUE", true), "pat"), 200);
        assertThat(updated.get("updatedBy").stringValue()).isEqualTo("pat");
        assertThat(processAndGetQueue()).isEqualTo("APPROVED_QUEUE");

        json(supervisor(HttpMethod.PUT, url, rule(500, "APPROVED_QUEUE", false)), 200);
        assertThat(processAndGetQueue()).isEqualTo("DEFAULT_EXCEPTION_QUEUE");

        json(supervisor(HttpMethod.PUT, url, rule(500, "APPROVED_QUEUE", true)), 200);
        assertThat(processAndGetQueue()).isEqualTo("APPROVED_QUEUE");
        json(supervisor(HttpMethod.DELETE, url, null, "kim"), 204);
        assertThat(jdbc.sql("SELECT created_by || ' ' || updated_by FROM routing_rules WHERE evaluation_order = 500")
                .query(String.class).single()).isEqualTo("sam kim");
        assertThat(processAndGetQueue()).isEqualTo("DEFAULT_EXCEPTION_QUEUE");
        json(request(HttpMethod.GET, url), 404);
    }

    @Test
    void lockedRulesCannotBeChangedAndProtectedRulesCannotBePreceded() throws Exception {
        List<String> locked = new ArrayList<>();
        for (JsonNode rule : json(request(HttpMethod.GET, RULES), 200)) {
            if (rule.get("isLocked").booleanValue()) {
                locked.add(rule.get("name").stringValue());
                String url = RULES + "/" + rule.get("id").stringValue();
                json(supervisor(HttpMethod.PUT, url, rule(500, "APPROVED_QUEUE", false)), 409);
                json(supervisor(HttpMethod.DELETE, url, null), 409);
            }
        }
        assertThat(locked).containsExactly("Funded is terminal", "Fraud review or alert", "Funding: outbound call");
        json(supervisor(HttpMethod.POST, RULES, rule(85, "APPROVED_QUEUE", true)), 201); // may precede outbound call
        for (int order : List.of(5, 15, 20)) {
            json(supervisor(HttpMethod.POST, RULES, rule(order, "APPROVED_QUEUE", true)), 400);
        }
        assertThat(jdbc.sql("SELECT count(*) FROM routing_rules WHERE is_locked AND is_active")
                .query(Integer.class).single()).isEqualTo(3);
    }

    @Test
    void invalidRequestsAreRejected() throws Exception {
        json(supervisor(HttpMethod.POST, RULES, rule(30, "APPROVED_QUEUE", true)), 400); // order taken
        json(supervisor(HttpMethod.POST, RULES, rule(500, "APPROVED_QUEUE", true).replace("\"EQ\"", "\"GT\"")), 400);
        json(supervisor(HttpMethod.POST, RULES, "{}"), 400);
        json(request(HttpMethod.POST, RULES).header("X-Role", "SUPERVISOR")
                .contentType(MediaType.APPLICATION_JSON).content(rule(500, "APPROVED_QUEUE", true)), 400); // no X-User
        json(supervisor(HttpMethod.DELETE, RULES + "/" + UUID.randomUUID(), null), 404);
    }

    @Test
    void changesAndSimulationNeedSupervisorRole() throws Exception {
        String anyRule = RULES + "/" + UUID.randomUUID();
        json(request(HttpMethod.POST, RULES).contentType(MediaType.APPLICATION_JSON).content("{}"), 403);
        json(request(HttpMethod.PUT, anyRule).contentType(MediaType.APPLICATION_JSON).content("{}"), 403);
        json(request(HttpMethod.DELETE, anyRule).header("X-Role", "AGENT"), 403);
        json(request(HttpMethod.POST, RULES + "/simulate").contentType(MediaType.APPLICATION_JSON).content("{}"), 403);
    }

    @Test
    void simulationReportsRoutingAndWritesNothing() throws Exception {
        ingestion.process(UNMATCHED_APP);
        String before = snapshot();

        JsonNode fraud = simulate("{\"applicationId\":\"APP-2005\"}", 200);
        assertThat(fraud.get("targetQueue").stringValue()).isEqualTo("FRAUD_SPECIALIST_QUEUE");
        assertThat(fraud.get("trace")).hasSize(2);

        JsonNode funded = simulate("{\"payload\":{\"appStatus\":\"FUNDED\",\"openTasks\":[]}}", 200);
        assertThat(funded.get("matchedRule").stringValue()).isEqualTo("Funded is terminal");
        assertThat(funded.get("targetQueue").isNull()).isTrue();

        JsonNode draft = simulate("{\"applicationId\":\"%s\",\"rule\":%s}"
                .formatted(UNMATCHED_APP, rule(500, "GENERAL_STIPULATIONS_QUEUE", true)), 200);
        assertThat(draft.get("targetQueue").stringValue()).isEqualTo("GENERAL_STIPULATIONS_QUEUE");

        JsonNode unmatched = simulate("{\"applicationId\":\"%s\"}".formatted(UNMATCHED_APP), 200);
        assertThat(unmatched.get("matchedRule").isNull()).isTrue();
        assertThat(unmatched.get("targetQueue").stringValue()).isEqualTo("DEFAULT_EXCEPTION_QUEUE");

        simulate("{}", 400);
        simulate("{\"payload\":{\"appStatus\":\"FUNDING\"}}", 400); // openTasks unknown
        simulate("{\"applicationId\":\"APP-UNKNOWN\"}", 404);
        assertThat(snapshot()).isEqualTo(before);
    }

    private String processAndGetQueue() {
        ingestion.process(UNMATCHED_APP);
        return jdbc.sql("SELECT q.name FROM queue_assignments qa JOIN queues q ON q.id = qa.queue_id")
                .query(String.class).single();
    }

    private JsonNode simulate(String body, int expectedStatus) throws Exception {
        return json(supervisor(HttpMethod.POST, RULES + "/simulate", body), expectedStatus);
    }

    private JsonNode json(MockHttpServletRequestBuilder request, int expectedStatus) throws Exception {
        MockHttpServletResponse response = mvc.perform(request).andReturn().getResponse();
        assertThat(response.getStatus()).as(response.getContentAsString()).isEqualTo(expectedStatus);
        return MAPPER.readTree(response.getContentAsString().isEmpty() ? "null" : response.getContentAsString());
    }

    private static MockHttpServletRequestBuilder supervisor(HttpMethod method, String url, String body) {
        return supervisor(method, url, body, "sam");
    }

    private static MockHttpServletRequestBuilder supervisor(HttpMethod method, String url, String body, String user) {
        MockHttpServletRequestBuilder request =
                request(method, url).header("X-Role", "SUPERVISOR").header("X-User", user);
        return body == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private String rule(int order, String queue, boolean active) {
        UUID queueId = jdbc.sql("SELECT id FROM queues WHERE name = ?").param(queue).query(UUID.class).single();
        return "{\"name\":\"IT rule\",\"evaluationOrder\":%d,\"queueId\":\"%s\",\"active\":%s,\"definition\":%s}"
                .formatted(order, queueId, active, IN_REVIEW);
    }

    private String snapshot() {
        StringBuilder result = new StringBuilder();
        for (String table : List.of("queues", "routing_rules", "agents", "applications", "queue_assignments")) {
            result.append(jdbc.sql("SELECT COALESCE(md5(string_agg(t::TEXT, '|' ORDER BY t::TEXT)), '-') FROM " + table + " t")
                    .query(String.class).single()).append(' ');
        }
        return result.toString();
    }
}
