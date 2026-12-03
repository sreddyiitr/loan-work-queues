package com.loanqueues.orchestrator.queues;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.loanqueues.orchestrator.agents.Agent;
import com.loanqueues.orchestrator.agents.AgentRepository;
import com.loanqueues.orchestrator.agents.WorkService;
import com.loanqueues.orchestrator.seed.AgentSeeder;
import java.util.List;
import java.util.UUID;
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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Queue management over HTTP. Every test rolls back, so a test may break the database at most once, at its end. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class QueueApiIT {

    private static final String QUEUES = "/api/v1/queues";
    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    AgentRepository agents;

    @Autowired
    WorkService work;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void createReadUpdateDelete() throws Exception {
        JsonNode created = call(HttpMethod.POST, QUEUES, body("IT_QUEUE", "STANDARD", 5, "\"GAP_STIP\"", ""), 201);
        String url = QUEUES + "/" + created.get("id").stringValue();
        assertThat(created.get("updatedBy").stringValue()).isEqualTo("sam");

        JsonNode expired = call(HttpMethod.PUT, url,
                body("IT_QUEUE", "STANDARD", 6, "\"GAP_STIP\"", "\"effectiveEndAt\":\"2020-01-01T00:00:00Z\","), 200);
        assertThat(expired.get("status").stringValue()).isEqualTo("EXPIRED");
        assertThat(call(HttpMethod.GET, QUEUES, null, 200)).hasSize(16);
        call(HttpMethod.DELETE, url, null, 204);
        call(HttpMethod.GET, url, null, 404);
        call(HttpMethod.POST, QUEUES, body("APPROVED_QUEUE", "STANDARD", 5, "", ""), 400); // name taken
    }

    @Test
    void guardrails() throws Exception {
        call(HttpMethod.PUT, url("FRAUD_SPECIALIST_QUEUE"), body("FRAUD_SPECIALIST_QUEUE", "FRAUD", 10, "", ""), 409);
        call(HttpMethod.PUT, url("OUTBOUND_CALL_QUEUE"), body("OUTBOUND_CALL_QUEUE", "SPECIALIST", 10, "", ""), 409);
        call(HttpMethod.PUT, url("OUTBOUND_CALL_QUEUE"),
                body("OUTBOUND_CALL_QUEUE", "SPECIALIST", 10, "\"OUTBOUND_CALL\"", "\"relaxable\":true,"), 409);
        call(HttpMethod.PUT, url("DEFAULT_EXCEPTION_QUEUE"),
                body("DEFAULT_EXCEPTION_QUEUE", "EXCEPTION", 10, "", "\"status\":\"INACTIVE\","), 409);
        call(HttpMethod.PUT, url("GENERAL_STIPULATIONS_QUEUE"),
                body("GENERAL_STIPULATIONS_QUEUE", "GENERALIST", 80, "\"PROOF_OF_INCOME\"", ""), 409);
        call(HttpMethod.PUT, url("APPROVED_QUEUE"), body("RENAMED", "STANDARD", 10, "", ""), 409);
        call(HttpMethod.DELETE, url("APPROVED_QUEUE"), null, 409);
        call(HttpMethod.POST, QUEUES, "{}", 400);
        call(HttpMethod.POST, QUEUES, body("Q", "STANDARD", 10, "\"JUGGLING\"", ""), 400);

        JsonNode created = call(HttpMethod.POST, QUEUES, body("IT_QUEUE", "STANDARD", 5, "", ""), 201);
        jdbc.sql("UPDATE routing_rules SET queue_id = ?::UUID WHERE evaluation_order = 150")
                .param(created.get("id").stringValue()).update();
        call(HttpMethod.DELETE, QUEUES + "/" + created.get("id").stringValue(), null, 409); // used by a rule
    }

    @Test
    void invalidInputIsRejected() throws Exception {
        String valid = body("IT_QUEUE", "STANDARD", 5, "", "");
        String future = "\"effectiveStartAt\":\"2999-01-01T00:00:00Z\",";
        for (String invalid : List.of(
                valid.replace("IT_QUEUE", " "),
                valid.replace("IT_QUEUE", "x".repeat(101)),
                valid.replace("\"queueType\":\"STANDARD\",", ""),
                valid.replace("STANDARD", "OTHER"),
                valid.replace("\"priority\":5,", ""),
                valid.replace("\"priority\":5", "\"priority\":0"),
                valid.replace("\"maxDepthThreshold\":10,", ""),
                valid.replace("\"maxDepthThreshold\":10", "\"maxDepthThreshold\":0"),
                valid.replace("US_EAST", "MARS"),
                valid.replace("\"US_CENTRAL\",\"US_EAST\"", ""),
                body("IT_QUEUE", "STANDARD", 5, "", "\"status\":\"EXPIRED\","),
                body("IT_QUEUE", "STANDARD", 5, "", future + "\"effectiveEndAt\":\"2020-01-01T00:00:00Z\","))) {
            call(HttpMethod.POST, QUEUES, invalid, 400);
        }
        call(HttpMethod.POST, QUEUES, body("IT_QUEUE", "STANDARD", 5, "",
                future + "\"effectiveEndAt\":\"2999-01-02T00:00:00Z\",\"relaxable\":true,"), 201);
        String exception = "DEFAULT_EXCEPTION_QUEUE";
        call(HttpMethod.PUT, url(exception), body(exception, "EXCEPTION", 120, "\"GENERAL_OPS\"", future), 409);
        call(HttpMethod.PUT, url(exception), body(exception, "EXCEPTION", 120, "\"GENERAL_OPS\"",
                "\"effectiveEndAt\":\"2999-01-01T00:00:00Z\","), 409);
        call(HttpMethod.PUT, url(exception), body(exception, "EXCEPTION", 119, "\"GENERAL_OPS\"", ""), 200);
        call(HttpMethod.PUT, url("APPROVED_QUEUE"), body("APPROVED_QUEUE", "FRAUD", 100, "", ""), 409);
        call(HttpMethod.GET, QUEUES + "/" + UUID.randomUUID() + "/eligible-agents", null, 404);
    }

    @Test
    void eligibleAgentsAndPriorityChangeAffectTheNextPull() throws Exception {
        new AgentSeeder(agents).run(null);
        assertThat(call(HttpMethod.GET, url("FRAUD_SPECIALIST_QUEUE") + "/eligible-agents", null, 200))
                .extracting(a -> a.get("agentCode").stringValue())
                .containsExactly("AG-USC-1", "AG-USE-1", "AG-USW-1");
        item("APP-CLEAN", "FUNDING_CLEAN_QUEUE");
        item("APP-GAP", "GAP_VERIFICATION_QUEUE");

        call(HttpMethod.PUT, url("GAP_VERIFICATION_QUEUE"),
                body("GAP_VERIFICATION_QUEUE", "SPECIALIST", 1, "\"GAP_STIP\"", ""), 200);

        Agent agent = agents.findAll().stream().filter(a -> a.agentCode().equals("AG-USC-3")).findFirst().orElseThrow();
        assertThat(work.next(agent.id(), "AG-USC-3").orElseThrow().applicationId()).isEqualTo("APP-GAP");
    }

    private void item(String id, String queue) {
        jdbc.sql("""
                INSERT INTO applications (application_id, app_status, open_tasks, raw_payload, last_synced_at)
                VALUES (?, 'FUNDING', '{}', '{}', now())""").param(id).update();
        jdbc.sql("INSERT INTO queue_assignments (application_id, queue_id) SELECT ?, id FROM queues WHERE name = ?")
                .params(id, queue).update();
    }

    private String url(String name) {
        return QUEUES + "/" + jdbc.sql("SELECT id FROM queues WHERE name = ?").param(name).query(UUID.class).single();
    }

    private JsonNode call(HttpMethod method, String url, String body, int expectedStatus) throws Exception {
        var request = request(method, url).header("X-Role", "SUPERVISOR").header("X-User", "sam");
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        MockHttpServletResponse response = mvc.perform(request).andReturn().getResponse();
        assertThat(response.getStatus()).as(url + " " + response.getContentAsString()).isEqualTo(expectedStatus);
        return MAPPER.readTree(response.getContentAsString().isEmpty() ? "null" : response.getContentAsString());
    }

    private static String body(String name, String type, int priority, String skills, String extra) {
        return """
                {%s"name":"%s","queueType":"%s","priority":%d,"maxDepthThreshold":10,
                 "allowedAgentGeographies":["US_CENTRAL","US_EAST"],"requiredSkills":[%s]}"""
                .formatted(extra, name, type, priority, skills);
    }
}
