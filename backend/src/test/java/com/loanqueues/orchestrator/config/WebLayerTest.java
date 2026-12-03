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

import com.loanqueues.orchestrator.rules.InvalidRuleException;
import com.loanqueues.orchestrator.rules.RuleController;
import com.loanqueues.orchestrator.rules.RuleService;
import com.loanqueues.orchestrator.seed.ApplicationStartupSeeder;
import com.loanqueues.orchestrator.seed.SeedController;
import com.loanqueues.orchestrator.simulation.SimulationController;
import com.loanqueues.orchestrator.simulation.SimulationService;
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
    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new RuleController(rules), new SimulationController(simulation), new SeedController(seeder))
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

    private static MockHttpServletRequestBuilder supervisor(MockHttpServletRequestBuilder request) {
        return json(request).header("X-Role", "SUPERVISOR").header("X-User", "sam");
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request) {
        return request.contentType(MediaType.APPLICATION_JSON).content("{}");
    }
}
