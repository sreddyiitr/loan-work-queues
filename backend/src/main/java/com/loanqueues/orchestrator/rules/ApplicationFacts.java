package com.loanqueues.orchestrator.rules;

import java.math.BigDecimal;
import java.util.List;

/** Application data that rules can test. Only openTasks is mandatory: "unknown" must never look like "no open tasks". */
public record ApplicationFacts(
        String state, String appStatus, List<String> openTasks, BigDecimal loanAmount, String customerCountry) {

    public ApplicationFacts {
        openTasks = List.copyOf(openTasks);
    }
}
