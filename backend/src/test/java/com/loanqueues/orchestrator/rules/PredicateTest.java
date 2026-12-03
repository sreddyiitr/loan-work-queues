package com.loanqueues.orchestrator.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class PredicateTest {

    private static final ApplicationFacts FACTS =
            new ApplicationFacts("TX", "FUNDING", List.of("GAP_STIP"), new BigDecimal("25000.00"), "US");
    private static final ApplicationFacts UNKNOWN = new ApplicationFacts(null, null, List.of(), null, null);

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "state           | EQ       | \"TX\"        | true",
        "state           | EQ       | \"CA\"        | false",
        "appStatus       | NEQ      | \"FUNDED\"    | true",
        "appStatus       | NEQ      | \"FUNDING\"   | false",
        "customerCountry | IN       | [\"CA\",\"US\"] | true",
        "customerCountry | IN       | [\"CA\"]      | false",
        "loanAmount      | EQ       | 25000         | true",
        "loanAmount      | NEQ      | 25000         | false",
        "loanAmount      | GT       | 24999.99      | true",
        "loanAmount      | GT       | 25000         | false",
        "loanAmount      | GTE      | 25000         | true",
        "loanAmount      | GTE      | 25001         | false",
        "loanAmount      | LT       | 25001         | true",
        "loanAmount      | LT       | 25000         | false",
        "loanAmount      | LTE      | 25000         | true",
        "loanAmount      | LTE      | 24999         | false",
        "openTasks       | CONTAINS | \"GAP_STIP\"  | true",
        "openTasks       | CONTAINS | \"GAP\"       | false",
    })
    void evaluatesOperators(String field, String op, String value, boolean expected) {
        assertThat(parse(field, op, value).test(FACTS)).isEqualTo(expected);
    }

    @Test
    void isEmptyChecksOpenTasks() {
        Predicate p = PredicateParser.parse("{\"field\":\"openTasks\",\"op\":\"IS_EMPTY\"}");
        assertThat(p.test(FACTS)).isFalse();
        assertThat(p.test(UNKNOWN)).isTrue();
    }

    @Test
    void missingFactSatisfiesOnlyNeq() {
        assertThat(parse("state", "EQ", "\"TX\"").test(UNKNOWN)).isFalse();
        assertThat(parse("loanAmount", "LT", "1").test(UNKNOWN)).isFalse();
        assertThat(parse("state", "NEQ", "\"TX\"").test(UNKNOWN)).isTrue();
    }

    @Test
    void nestsAllAndAny() {
        Predicate p = PredicateParser.parse("""
                {"all":[{"field":"appStatus","op":"EQ","value":"FUNDING"},
                        {"any":[{"field":"state","op":"EQ","value":"CA"},{"field":"loanAmount","op":"GT","value":20000}]}]}""");
        assertThat(p.test(FACTS)).isTrue();
        assertThat(p.test(new ApplicationFacts("NY", "FUNDING", List.of(), BigDecimal.ONE, "US"))).isFalse();
    }

    @Test
    void unknownOpenTasksAreRejected() {
        assertThatThrownBy(() -> new ApplicationFacts("TX", "FUNDING", null, null, null))
                .isInstanceOf(NullPointerException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "not json",
        "[]",
        "{}",
        "{\"all\":[]}",
        "{\"any\":\"x\"}",
        "{\"all\":[1]}",
        "{\"all\":[{\"field\":\"openTasks\",\"op\":\"IS_EMPTY\"}],\"any\":[]}",
        "{\"field\":\"dealer\",\"op\":\"EQ\",\"value\":\"x\"}",
        "{\"field\":1,\"op\":\"EQ\",\"value\":\"x\"}",
        "{\"field\":\"state\",\"value\":\"TX\"}",
        "{\"field\":\"state\",\"op\":\"LIKE\",\"value\":\"TX\"}",
        "{\"field\":\"state\",\"op\":\"GT\",\"value\":\"TX\"}",
        "{\"field\":\"state\",\"op\":\"EQ\"}",
        "{\"field\":\"state\",\"op\":\"EQ\",\"value\":5}",
        "{\"field\":\"state\",\"op\":\"EQ\",\"value\":null}",
        "{\"field\":\"state\",\"op\":\"EQ\",\"value\":\"TX\",\"extra\":1}",
        "{\"field\":\"state\",\"op\":\"IN\",\"value\":\"TX\"}",
        "{\"field\":\"state\",\"op\":\"IN\",\"value\":[]}",
        "{\"field\":\"state\",\"op\":\"IN\",\"value\":[1]}",
        "{\"field\":\"loanAmount\",\"op\":\"GT\",\"value\":\"5\"}",
        "{\"field\":\"openTasks\",\"op\":\"IS_EMPTY\",\"value\":true}",
    })
    void rejectsInvalidRules(String json) {
        assertThatThrownBy(() -> PredicateParser.parse(json)).isInstanceOf(InvalidRuleException.class);
    }

    private static Predicate parse(String field, String op, String value) {
        return PredicateParser.parse("{\"field\":\"%s\",\"op\":\"%s\",\"value\":%s}".formatted(field, op, value));
    }
}
