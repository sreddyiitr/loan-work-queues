package com.loanqueues.orchestrator.rules;

import static com.loanqueues.orchestrator.rules.Operator.*;

import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/** Fields usable in rules, with the operators each one supports. */
public enum Field {
    STATE("state", Set.of(EQ, NEQ, IN), ApplicationFacts::state),
    APP_STATUS("appStatus", Set.of(EQ, NEQ, IN), ApplicationFacts::appStatus),
    CUSTOMER_COUNTRY("customerCountry", Set.of(EQ, NEQ, IN), ApplicationFacts::customerCountry),
    LOAN_AMOUNT("loanAmount", Set.of(EQ, NEQ, GT, GTE, LT, LTE), ApplicationFacts::loanAmount),
    OPEN_TASKS("openTasks", Set.of(CONTAINS, IS_EMPTY), ApplicationFacts::openTasks);

    private final String jsonName;
    private final Set<Operator> operators;
    private final Function<ApplicationFacts, Object> reader;

    Field(String jsonName, Set<Operator> operators, Function<ApplicationFacts, Object> reader) {
        this.jsonName = jsonName;
        this.operators = operators;
        this.reader = reader;
    }

    static Optional<Field> fromJson(String name) {
        return Arrays.stream(values()).filter(f -> f.jsonName.equals(name)).findFirst();
    }

    boolean supports(Operator operator) {
        return operators.contains(operator);
    }

    Object read(ApplicationFacts facts) {
        return reader.apply(facts);
    }
}
