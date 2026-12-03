package com.loanqueues.orchestrator.agents;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.stubbing.StubMapping;
import com.loanqueues.orchestrator.ingestion.IngestionService;
import com.loanqueues.orchestrator.seed.AgentSeeder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** Completing and releasing over HTTP, with application data coming from WireMock. */
@SpringBootTest
@ActiveProfiles("test")
class WorkFinishIT {

    private static final String APP = "APP-9101";
    /** Both can work GAP and ID items. */
    private static final String AGENT = "AG-USW-4";
    private static final String OTHER = "AG-LAT-4";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    AgentRepository agents;

    @Autowired
    WorkService work;

    @Autowired
    IngestionService ingestion;

    private final WireMock wireMock = new WireMock("localhost", 8089);
    private final List<StubMapping> stubs = new ArrayList<>();
    private MockMvc mvc;
    private Map<String, UUID> ids;

    @BeforeEach
    void setUp() {
        cleanUp();
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        new AgentSeeder(agents).run(null);
        ids = agents.findAll().stream().collect(Collectors.toMap(Agent::agentCode, Agent::id));
    }

    @AfterEach
    void cleanUp() {
        stubs.forEach(wireMock::removeStubMapping);
        stubs.clear();
        jdbc.sql("DELETE FROM queue_assignments").update();
        jdbc.sql("DELETE FROM applications").update();
        jdbc.sql("DELETE FROM agents").update();
    }

    @Test
    void completedWorkReturnsOnlyWhenDataChanges() throws Exception {
        event(APP, "GAP_STIP");
        finish(AGENT, pull(AGENT), "complete", "AGENT", AGENT, 204);
        event(APP, "GAP_STIP");
        assertThat(assignments()).containsExactly("GAP_VERIFICATION_QUEUE COMPLETED " + AGENT);

        event(APP, "ID_VERIFICATION_STIP");
        assertThat(assignments()).containsExactly(
                "GAP_VERIFICATION_QUEUE COMPLETED " + AGENT, "ID_VERIFICATION_QUEUE READY system");
    }

    @Test
    void dataChangedWhileHeldMovesOnCompletionAndRelease() throws Exception {
        event(APP, "GAP_STIP");
        UUID item = pull(AGENT);
        event(APP, "ID_VERIFICATION_STIP");
        finish(AGENT, item, "complete", "AGENT", AGENT, 204);
        assertThat(assignments()).containsExactly(
                "GAP_VERIFICATION_QUEUE COMPLETED " + AGENT, "ID_VERIFICATION_QUEUE READY system");

        item = pull(AGENT);
        event(APP, "GAP_STIP");
        finish(AGENT, item, "release", "AGENT", AGENT, 204);
        assertThat(assignments()).containsExactly(
                "GAP_VERIFICATION_QUEUE COMPLETED " + AGENT, "GAP_VERIFICATION_QUEUE READY " + AGENT);
    }

    @Test
    void completionIgnoresAQueueThatClosedMeanwhile() throws Exception {
        event(APP, "GAP_STIP");
        UUID item = pull(AGENT);
        jdbc.sql("UPDATE queues SET status = 'INACTIVE' WHERE name = 'GAP_VERIFICATION_QUEUE'").update();
        try {
            finish(AGENT, item, "complete", "AGENT", AGENT, 204);
        } finally {
            jdbc.sql("UPDATE queues SET status = 'ACTIVE' WHERE name = 'GAP_VERIFICATION_QUEUE'").update();
        }
        assertThat(assignments()).containsExactly("GAP_VERIFICATION_QUEUE COMPLETED " + AGENT);
    }

    @Test
    void releasedItemKeepsItsPlaceAndPrefersOthers() throws Exception {
        event(APP, "GAP_STIP");
        jdbc.sql("UPDATE queue_assignments SET assigned_at = '2020-01-01Z'").update();
        UUID released = pull(AGENT);
        finish(AGENT, released, "release", "AGENT", AGENT, 204);
        assertThat(jdbc.sql("SELECT assigned_at < '2021-01-01Z' FROM queue_assignments").query(Boolean.class).single())
                .isTrue();
        event("APP-9102", "ID_VERIFICATION_STIP");

        UUID next = pull(AGENT);
        assertThat(next).isNotEqualTo(released);
        finish(AGENT, next, "complete", "AGENT", AGENT, 204);
        assertThat(pull(AGENT)).isEqualTo(released); // nothing else left
        finish(AGENT, released, "release", "AGENT", AGENT, 204);
        assertThat(pull(OTHER)).isEqualTo(released);
    }

    @Test
    void onlyTheHolderOrASupervisorCanFinish() throws Exception {
        event(APP, "GAP_STIP");
        UUID item = pull(AGENT);
        finish(AGENT, item, "release", "AGENT", OTHER, 403);
        finish(OTHER, item, "release", "AGENT", OTHER, 409);
        finish(OTHER, item, "complete", "AGENT", OTHER, 409);
        finish(AGENT, UUID.randomUUID(), "complete", "AGENT", AGENT, 409);
        finish(AGENT, item, "complete", "SUPERVISOR", "pat", 403);

        finish(AGENT, item, "release", "SUPERVISOR", "pat", 204);
        assertThat(assignments()).containsExactly("GAP_VERIFICATION_QUEUE READY pat");
        finish(AGENT, item, "release", "SUPERVISOR", "pat", 409);
    }

    private void event(String id, String task) {
        String path = "/external-api/applications/" + id;
        stubs.add(wireMock.register(get(urlPathEqualTo(path)).willReturn(okJson(
                "{\"applicationId\":\"%s\",\"appStatus\":\"FUNDING\",\"state\":\"TX\"}".formatted(id)))));
        stubs.add(wireMock.register(get(urlPathEqualTo(path + "/tasks")).willReturn(okJson(
                "{\"openTasks\":[\"%s\"],\"riskFlags\":[]}".formatted(task)))));
        ingestion.process(id);
    }

    private UUID pull(String code) {
        return work.next(ids.get(code), code).orElseThrow().assignmentId();
    }

    private void finish(String agent, UUID item, String action, String role, String user, int expected)
            throws Exception {
        assertThat(mvc.perform(post("/api/v1/agents/{a}/work/{i}/{action}", ids.get(agent), item, action)
                        .header("X-Role", role).header("X-User", user)).andReturn().getResponse().getStatus())
                .isEqualTo(expected);
    }

    private List<String> assignments() {
        return jdbc.sql("""
                SELECT q.name || ' ' || qa.assignment_status || ' ' || qa.updated_by FROM queue_assignments qa
                JOIN queues q ON q.id = qa.queue_id WHERE qa.application_id = ? ORDER BY qa.created_at""")
                .param(APP).query(String.class).list();
    }
}
