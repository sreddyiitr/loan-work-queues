package com.loanqueues.orchestrator.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** What supervisors can and cannot express in a rule, tried as unsaved drafts through the simulate API. */
@SpringBootTest
@ActiveProfiles("test")
class RuleDefinitionIT {

    private static final String FULL = """
            {"state":"TX","appStatus":"FUNDING","openTasks":["GAP_STIP"],"loanAmount":25000,"customerCountry":"US"}""";
    private static final String SPARSE = "{\"openTasks\":[]}";
    private static final String TX = "{\"field\":\"state\",\"op\":\"EQ\",\"value\":\"TX\"}";

    @Autowired
    WebApplicationContext context;

    @Autowired
    JdbcClient jdbc;

    private MockMvc mvc;
    private UUID queueId;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        queueId = jdbc.sql("SELECT id FROM queues WHERE name = 'APPROVED_QUEUE'").query(UUID.class).single();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "state           | EQ       | \"TX\"       | true",
        "state           | EQ       | \"CA\"       | false",
        "appStatus       | NEQ      | \"FUNDED\"   | true",
        "appStatus       | NEQ      | \"FUNDING\"  | false",
        "customerCountry | IN       | [\"US\"]     | true",
        "customerCountry | IN       | [\"CA\"]     | false",
        "loanAmount      | EQ       | 25000        | true",
        "loanAmount      | NEQ      | 25000        | false",
        "loanAmount      | GT       | 24999        | true",
        "loanAmount      | GT       | 25000        | false",
        "loanAmount      | GTE      | 25000        | true",
        "loanAmount      | GTE      | 25001        | false",
        "loanAmount      | LT       | 25001        | true",
        "loanAmount      | LT       | 25000        | false",
        "loanAmount      | LTE      | 25000        | true",
        "loanAmount      | LTE      | 24999        | false",
        "openTasks       | CONTAINS | \"GAP_STIP\" | true",
        "openTasks       | CONTAINS | \"OTHER\"    | false",
    })
    void operators(String field, String op, String value, boolean matches) throws Exception {
        String definition = "{\"field\":\"%s\",\"op\":\"%s\",\"value\":%s}".formatted(field, op, value);
        assertDraft(FULL, definition, "", matches);
    }

    @Test
    void missingFactsAndNesting() throws Exception {
        assertDraft(SPARSE, TX, "", false);
        assertDraft(SPARSE, TX.replace("EQ", "NEQ"), "", true);
        assertDraft(SPARSE, "{\"field\":\"openTasks\",\"op\":\"IS_EMPTY\"}", "", true);
        assertDraft(FULL, "{\"field\":\"openTasks\",\"op\":\"IS_EMPTY\"}", "", false);
        assertDraft(FULL, "{\"all\":[%s,{\"any\":[%s]}]}".formatted(TX, TX), "", true);
    }

    @Test
    void effectiveDates() throws Exception {
        String past = "\"2020-01-01T00:00:00Z\"";
        String future = "\"2999-01-01T00:00:00Z\"";
        assertDraft(FULL, TX, "\"effectiveStartAt\":%s,\"effectiveEndAt\":%s,".formatted(past, future), true);
        assertDraft(FULL, TX, "\"effectiveStartAt\":%s,".formatted(future), false);
        assertDraft(FULL, TX, "\"effectiveEndAt\":%s,".formatted(past), false);
        assertThat(simulate(FULL, rule("Draft", 25, TX,
                "\"effectiveStartAt\":%s,\"effectiveEndAt\":%s,".formatted(future, past))).getStatus()).isEqualTo(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "[]",
        "{}",
        "{\"all\":[]}",
        "{\"any\":\"x\"}",
        "{\"field\":\"dealer\",\"op\":\"EQ\",\"value\":\"x\"}",
        "{\"field\":1,\"op\":\"EQ\",\"value\":\"x\"}",
        "{\"field\":\"state\",\"op\":\"LIKE\",\"value\":\"TX\"}",
        "{\"field\":\"state\",\"op\":\"GT\",\"value\":\"TX\"}",
        "{\"field\":\"state\",\"op\":\"EQ\"}",
        "{\"field\":\"state\",\"op\":\"IN\",\"value\":\"TX\"}",
        "{\"field\":\"state\",\"op\":\"IN\",\"value\":[]}",
        "{\"field\":\"loanAmount\",\"op\":\"GT\",\"value\":\"5\"}",
    })
    void invalidDefinitionsAreRejected(String definition) throws Exception {
        assertThat(simulate(FULL, rule("Draft", 25, definition, "")).getStatus()).isEqualTo(400);
    }

    @Test
    void incompleteRulesAreRejected() throws Exception {
        String valid = rule("Draft", 25, TX, "");
        for (String invalid : new String[] {
            rule(" ", 25, TX, ""),
            rule("x".repeat(201), 25, TX, ""),
            valid.replace("\"evaluationOrder\":25,", ""),
            valid.replace("\"queueId\":\"" + queueId + "\",", ""),
            valid.replace(queueId.toString(), UUID.randomUUID().toString()),
            valid.replace(",\"definition\":" + TX, ""),
        }) {
            assertThat(simulate(FULL, invalid).getStatus()).as(invalid).isEqualTo(400);
        }
    }

    private void assertDraft(String payload, String definition, String dates, boolean matches) throws Exception {
        MockHttpServletResponse response = simulate(payload, rule("Draft", 25, definition, dates));
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString().contains("\"matchedRule\":\"Draft\"")).isEqualTo(matches);
    }

    private MockHttpServletResponse simulate(String payload, String rule) throws Exception {
        return mvc.perform(post("/api/v1/rules/simulate").header("X-Role", "SUPERVISOR")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"payload\":%s,\"rule\":%s}".formatted(payload, rule)))
                .andReturn().getResponse();
    }

    private String rule(String name, int order, String definition, String dates) {
        return "{%s\"name\":\"%s\",\"evaluationOrder\":%d,\"queueId\":\"%s\",\"active\":true,\"definition\":%s}"
                .formatted(dates, name, order, queueId, definition);
    }
}
