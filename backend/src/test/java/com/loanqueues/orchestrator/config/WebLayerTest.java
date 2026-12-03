package com.loanqueues.orchestrator.config;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.loanqueues.orchestrator.agents.Agent;
import com.loanqueues.orchestrator.agents.AgentController;
import com.loanqueues.orchestrator.agents.AgentRepository;
import com.loanqueues.orchestrator.agents.WorkItem;
import com.loanqueues.orchestrator.agents.WorkService;
import com.loanqueues.orchestrator.queues.QueueController;
import com.loanqueues.orchestrator.queues.QueueService;
import com.loanqueues.orchestrator.rebalance.MetricsService;
import com.loanqueues.orchestrator.rebalance.PolicyController;
import com.loanqueues.orchestrator.rebalance.PolicyService;
import com.loanqueues.orchestrator.rebalance.RebalanceController;
import com.loanqueues.orchestrator.rebalance.RebalanceService;
import com.loanqueues.orchestrator.rules.InvalidRuleException;
import com.loanqueues.orchestrator.rules.RuleController;
import com.loanqueues.orchestrator.rules.RuleService;
import com.loanqueues.orchestrator.seed.ApplicationStartupSeeder;
import com.loanqueues.orchestrator.seed.SeedController;
import com.loanqueues.orchestrator.simulation.SimulationController;
import com.loanqueues.orchestrator.simulation.SimulationService;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Controllers, role check and error mapping, with services mocked. */
class WebLayerTest {

    private static final UUID ID = UUID.randomUUID();
    private static final String RULES = "/api/v1/rules";

    private final RuleService rules = mock();
    private final SimulationService simulation = mock();
    private final ApplicationStartupSeeder seeder = mock();
    private final AgentRepository agents = mock();
    private final WorkService work = mock();
    private final QueueService queues = mock();
    private final MetricsService metrics = mock();
    private final RebalanceService rebalances = mock();
    private final PolicyService policies = mock();
    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new RuleController(rules), new SimulationController(simulation), new SeedController(seeder),
                    new AgentController(agents, work), new QueueController(queues),
                    new RebalanceController(metrics, rebalances), new PolicyController(policies))
            .setControllerAdvice(new ApiErrors())
            .addInterceptors(new RoleCheck())
            .build();

    @Test
    void readingRulesIsOpen() throws Exception {
        mvc.perform(get(RULES)).andExpect(status().isOk());
        mvc.perform(get(RULES + "/" + ID)).andExpect(status().isOk());
        verify(rules).get(ID);
    }

    @Test
    void supervisorCanChangeSimulateAndSeed() throws Exception {
        when(seeder.seed()).thenReturn(260);

        mvc.perform(supervisor(post(RULES))).andExpect(status().isCreated());
        mvc.perform(supervisor(put(RULES + "/" + ID))).andExpect(status().isOk());
        mvc.perform(supervisor(delete(RULES + "/" + ID))).andExpect(status().isNoContent());
        mvc.perform(supervisor(post(RULES + "/simulate"))).andExpect(status().isOk());
        mvc.perform(supervisor(post("/api/v1/admin/seed-test-data")))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.published").value(260));

        verify(rules).create(any(), eq("sam"));
        verify(rules).update(eq(ID), any(), eq("sam"));
        verify(rules).delete(ID, "sam");
        verify(simulation).simulate(any());
    }

    @Test
    void othersAreForbidden() throws Exception {
        mvc.perform(json(post(RULES))).andExpect(status().isForbidden());
        mvc.perform(json(post(RULES + "/simulate")).header("X-Role", "AGENT")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/admin/seed-test-data")).andExpect(status().isForbidden());
        verifyNoInteractions(rules, simulation, seeder);
    }

    @Test
    void invalidRuleIsBadRequestWithReason() throws Exception {
        when(rules.create(any(), any())).thenThrow(new InvalidRuleException("bad order"));
        mvc.perform(supervisor(post(RULES)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("bad order"));
    }

    @Test
    void finishingWork() throws Exception {
        String url = "/api/v1/agents/" + ID + "/work/" + ID;
        mvc.perform(supervisor(post(url + "/complete"))).andExpect(status().isForbidden());
        mvc.perform(post(url + "/complete").header("X-Role", "AGENT").header("X-User", "AG-1"))
                .andExpect(status().isNoContent());
        mvc.perform(post(url + "/release").header("X-Role", "AGENT").header("X-User", "AG-1"))
                .andExpect(status().isNoContent());
        mvc.perform(supervisor(post(url + "/release"))).andExpect(status().isNoContent());

        verify(work).complete(ID, ID, "AG-1");
        verify(work).release(ID, ID, "AG-1", false);
        verify(work).release(ID, ID, "sam", true);
    }

    @Test
    void queueEndpoints() throws Exception {
        String url = "/api/v1/queues";
        mvc.perform(get(url)).andExpect(status().isOk());
        mvc.perform(get(url + "/" + ID)).andExpect(status().isOk());
        mvc.perform(get(url + "/" + ID + "/eligible-agents")).andExpect(status().isOk());
        mvc.perform(json(post(url))).andExpect(status().isForbidden());
        mvc.perform(supervisor(post(url))).andExpect(status().isCreated());
        mvc.perform(supervisor(put(url + "/" + ID))).andExpect(status().isOk());
        mvc.perform(supervisor(delete(url + "/" + ID))).andExpect(status().isNoContent());
        verify(queues).delete(ID, "sam");
    }

    @Test
    void rebalancingNeedsSupervisorButReadsAreOpen() throws Exception {
        mvc.perform(get("/api/v1/queues/metrics")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/rebalance-audit-logs")).andExpect(status().isOk());
        mvc.perform(json(post("/api/v1/queues/rebalance"))).andExpect(status().isForbidden());
        verify(rebalances).latestLogs();
        mvc.perform(supervisor(post("/api/v1/queues/rebalance"))).andExpect(status().isOk());
        verify(rebalances).run(any(), eq("sam"));
    }

    @Test
    void policyEndpoints() throws Exception {
        String url = "/api/v1/skill-relaxation-policies";
        mvc.perform(get(url)).andExpect(status().isOk());
        mvc.perform(json(post(url))).andExpect(status().isForbidden());
        mvc.perform(json(put(url + "/" + ID))).andExpect(status().isForbidden());
        mvc.perform(supervisor(post(url))).andExpect(status().isCreated());
        mvc.perform(supervisor(put(url + "/" + ID))).andExpect(status().isOk());
        verify(policies).create(any(), eq("sam"));
        verify(policies).update(eq(ID), any(), eq("sam"));
    }

    @Test
    void agentsCanBeRead() throws Exception {
        when(agents.find(ID)).thenReturn(Optional.of(new Agent(ID, "AG-1", "Test", "US_EAST", Set.of(), true)));
        mvc.perform(get("/api/v1/agents")).andExpect(status().isOk());
        mvc.perform(get("/api/v1/agents/" + ID)).andExpect(jsonPath("$.agentCode").value("AG-1"));
        mvc.perform(get("/api/v1/agents/" + UUID.randomUUID())).andExpect(status().isNotFound());
    }

    @Test
    void nextWorkNeedsAgentRoleAndMayBeEmpty() throws Exception {
        String url = "/api/v1/agents/" + ID + "/next-work";
        mvc.perform(supervisor(post(url))).andExpect(status().isForbidden());

        when(work.next(ID, "AG-1")).thenReturn(Optional.empty());
        mvc.perform(post(url).header("X-Role", "AGENT").header("X-User", "AG-1")).andExpect(status().isNoContent());

        when(work.next(ID, "AG-1")).thenReturn(Optional.of(
                new WorkItem(ID, "APP-1", "GAP_VERIFICATION_QUEUE", "TX", "FUNDING", List.of(), null, null)));
        mvc.perform(post(url).header("X-Role", "AGENT").header("X-User", "AG-1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.applicationId").value("APP-1"));
    }

    private static MockHttpServletRequestBuilder supervisor(MockHttpServletRequestBuilder request) {
        return json(request).header("X-Role", "SUPERVISOR").header("X-User", "sam");
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request) {
        return request.contentType(MediaType.APPLICATION_JSON).content("{}");
    }
}
